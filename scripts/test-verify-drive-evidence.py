"""Generate real offscreen reports, then challenge the verifier with rehashed copies."""
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("verify", ROOT / "scripts/verify-drive-evidence.py")
verify = importlib.util.module_from_spec(spec)
spec.loader.exec_module(verify)


class EvidenceTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        scratch = tempfile.TemporaryDirectory()
        cls.addClassCleanup(scratch.cleanup)
        cls.home = Path(scratch.name).resolve()
        for name, scenario, code in (("pass", "mixer-give-me-space-drums-only", 0),
                                     ("fail", "negative/mixer-give-me-space-all-backing", 1)):
            path = cls.home / name
            run = subprocess.run([ROOT / "scripts/drive-run.sh", f"drive/scenarios/{scenario}.json",
                                  "--drive-home", cls.home, "--keep-audio", "--evidence", path],
                                 cwd=ROOT, env=dict(os.environ, JAVA_TOOL_OPTIONS=
                                 f"-Duser.home={cls.home} -Djava.io.tmpdir={cls.home} -Dfm9.log.disableFile=true"))
            if run.returncode != code:
                raise RuntimeError(f"unexpected simulator exit {run.returncode}")
            verify.audit(path, "offscreen")

    def challenge(self, change, name="pass", reason=None):
        with tempfile.TemporaryDirectory(dir=self.home) as tmp:
            path = Path(tmp) / "copy"
            shutil.copytree(self.home / name, path)
            manifest = json.loads((path / "manifest.json").read_bytes())
            steps = path / "steps.jsonl"
            events = {e["step"]: e for e in map(json.loads, steps.read_text().splitlines())}
            revision = manifest["build"]["gitCommit"]
            change(manifest, events)
            steps.write_text("".join(json.dumps(e) + "\n" for e in events.values()))
            record = next(i for i in manifest["artifacts"] if i["path"] == steps.name)
            record.update(sha256=hashlib.sha256(steps.read_bytes()).hexdigest(), bytes=steps.stat().st_size)
            (path / "manifest.json").write_text(json.dumps(manifest))
            with self.assertRaisesRegex(ValueError, reason or "."):
                verify.audit(path, "offscreen", revision)

    def test_levels(self):
        for field in ("rmsDb", "peakDb"):
            def contradict(manifest, events):
                for summary in (manifest["captures"]["held"], events["held"]["detail"]):
                    summary["taps"]["model.left"][field] = 99
            with self.subTest(field=field):
                self.challenge(contradict, reason="PCM levels")
        self.challenge(lambda m, e: e["drums-ducked"]["detail"].update(measuredDb=0))

    def test_build(self):
        self.challenge(lambda m, e: m["build"].update(gitCommit="unrelated"), reason="revision")

    def test_assertions(self):
        self.challenge(lambda m, e: m["counts"].update({"assert": 0}), reason="operation counts")
        self.challenge(lambda m, e: e.pop("engine-held"), reason="missing or extra")
        self.challenge(lambda m, e: e["engine-held"]["stages"].update(verified=False))

    def test_producer_and_release(self):
        for step, field, value in (("held", "op", "ui.click"), ("release", "target", "other.control")):
            def replace(manifest, events):
                events[step][field] = events[step]["command"][field] = value
            with self.subTest(step=step):
                self.challenge(replace, reason="command")
        self.challenge(lambda m, e: e["release"]["stages"]["dispatched"].update(listeners=0))
        self.challenge(lambda m, e: e["press"]["stages"]["dispatched"].clear())
        self.challenge(lambda m, e: e["release"].update(pressOperationId=e["held"]["operationId"]))
        self.challenge(lambda m, e: e["cleanup-1"]["detail"]["released"][0].update(target="other"), "fail")
        self.challenge(lambda m, e: e["cleanup-1"]["detail"]["released"][0].update(operationId="other"), "fail")

    def test_command_stream_and_identities(self):
        self.challenge(lambda m, e: e["target-all"]["command"].update(option="PAD_ONLY"))
        self.challenge(lambda m, e: e["held"].update(operationId=e["press"]["operationId"]))
        self.challenge(lambda m, e: e["held"].update(clientId="foreign"))
        self.challenge(lambda m, e: e["engine-held"].update(startFrame=1))
        self.challenge(lambda m, e: e["drums-ducked"]["captureIds"].update(to=m["captures"]["baseline"]["id"]))

    def test_metadata_and_state_consistency(self):
        self.challenge(lambda m, e: e["attack-gain"]["detail"].update(
            tap="monitor.right", rampFrames=1, audibleReference=False, worstFrame=9_999_999),
            reason="gain ramp metadata")
        self.challenge(lambda m, e: e["rest-intact"]["detail"]["taps"]["monitor.left"].update(residualDb=99),
                       reason="tap verdict")
        self.challenge(lambda m, e: e["engine-held"]["detail"].update(path="mixer.output.armed"),
                       reason="assertion readback")
        self.challenge(lambda m, e: m.update(app={"displayName": "MRT3 Jam Cockpit"}),
                       reason="evidence class")
        self.challenge(lambda m, e: e["cleanup-1"]["detail"]["released"][0].update(block="INTERACTIVE"),
                       "fail", reason="nested release")
        self.challenge(lambda m, e: e["cleanup-1"]["detail"]["released"][0].update(
            error={"code": "not_permitted"}), "fail", reason="nested release")
        self.challenge(lambda m, e: (
            m["failure"].update(failingTaps=["monitor.left"], message="monitor changed"),
            e["rest-intact"]["error"].update(failingTaps=["monitor.left"], message="monitor changed")
        ), "fail", reason="failure attribution")

        for filename, patch, reason in (
            ("state-before.json", {"mixer.clock.frames": 999}, "baseline telemetry"),
            ("state-after.json", {"mixer.space.depthDb": -3, "mixer.space.currentOffsetDb": -12},
             "last rendered telemetry"),
        ):
            with self.subTest(filename=filename), tempfile.TemporaryDirectory(dir=self.home) as tmp:
                path = Path(tmp) / "copy"
                shutil.copytree(self.home / "pass", path)
                manifest = json.loads((path / "manifest.json").read_bytes())
                state_file = path / filename
                state = json.loads(state_file.read_bytes())
                state.update(patch)
                state_file.write_text(json.dumps(state))
                record = next(i for i in manifest["artifacts"] if i["path"] == filename)
                record.update(sha256=hashlib.sha256(state_file.read_bytes()).hexdigest(),
                              bytes=state_file.stat().st_size)
                (path / "manifest.json").write_text(json.dumps(manifest))
                with self.assertRaisesRegex(ValueError, reason):
                    verify.audit(path, "offscreen", manifest["build"]["gitCommit"])


if __name__ == "__main__":
    unittest.main()
