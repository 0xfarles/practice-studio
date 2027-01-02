"""Audit internal consistency and PCM of reviewed --keep-audio CLI runs.

This does not authenticate files or prove that a claimed revision built the JVM classes.
"""
import argparse
import hashlib
import json
import math
import struct
import sys
from pathlib import Path
from uuid import UUID

ROOT = Path(__file__).resolve().parents[1]
WINDOWS = ("baseline", "attack", "held", "release", "tail", "recovered")
TAPS = ("model.left", "model.right", "monitor.left", "monitor.right")
RATE = 48000


def check(condition, message):
    if not condition:
        raise ValueError(message)


def sha(data):
    return hashlib.sha256(data).hexdigest()


def stereo(data):
    """Read interleaved little-endian float samples without using the Drive WAV reader."""
    tag, size, form = struct.unpack_from("<4sI4s", data)
    check((tag, size, form) == (b"RIFF", len(data) - 8, b"WAVE"), "RIFF header")
    chunks = {}
    offset = 12
    while offset < len(data):
        kind, length = struct.unpack_from("<4sI", data, offset)
        offset += 8
        check(kind not in chunks and offset + length <= len(data), "malformed WAV chunk")
        chunks[kind] = data[offset:offset + length]
        offset += length + length % 2
    check(struct.unpack_from("<HHIIHH", chunks[b"fmt "]) == (3, 2, RATE, RATE * 8, 8, 32), "WAV format")
    check(len(chunks[b"data"]) == RATE * 8 and struct.unpack("<I", chunks[b"fact"]) == (RATE,), "WAV duration")
    return [b"".join(channel) for channel in zip(*struct.iter_unpack("<4s4s", chunks[b"data"]))]


def check_dispatch(event):
    dispatch = event["stages"]["dispatched"]
    check(event["stages"]["accepted"] is True and type(dispatch.get("listeners")) is int
          and dispatch["listeners"] > 0, "missing listener dispatch")
    for key in ("option", "value"):
        if key in event["command"]:
            check(dispatch["value"] == event["command"][key], "control readback")


def check_assertion(event, manifest):
    cmd, detail = event["command"], event["detail"]
    check(event["stages"]["verified"] is event["ok"], "assertion result")
    captures = manifest["captures"]
    refs = {key: captures[cmd[key]]["id"] for key in ("capture", "from", "to") if key in cmd}
    check(event.get("captureIds", {}) == refs, "assertion capture identity")
    if cmd["op"] in ("assert.state", "assert.ui"):
        expected = cmd["equals"] if "equals" in cmd else {k: cmd[k] for k in ("value", "text") if k in cmd}
        check(detail.get("path") == cmd.get("path") and detail.get("target") == cmd.get("target")
              and detail["ok"] is True and detail["actual"] == detail["expected"] == expected,
              "assertion readback")
    if cmd["op"] == "assert.nonSilent":
        check(not detail["failingTaps"] and detail["rmsDb"] ==
              {k: captures[cmd["capture"]]["taps"][k]["rmsDb"] for k in cmd["taps"]}, "audibility levels")
    if cmd["op"] == "assert.changeDb":
        check(detail["tap"] == cmd["tap"] and detail["expectDb"] == cmd["expectDb"]
              and detail["toleranceDb"] == cmd["toleranceDb"]
              and abs(detail["measuredDb"] - cmd["expectDb"]) <= 0.00051, "measured depth claim")
    if cmd["op"] == "assert.gainRamp":
        start = captures[cmd["to"]]["startFrame"]
        check(detail["tap"] == cmd["tap"] and detail["rampFrames"] == cmd["rampFrames"]
              and detail["startDb"] == cmd["startDb"] and detail["endDb"] == cmd["endDb"]
              and detail["maxError"] == cmd["maxError"] and detail["audibleReference"] is True
              and type(detail["worstFrame"]) is int and start <= detail["worstFrame"] < start + RATE,
              "gain ramp metadata")
    if cmd["op"] == "assert.unchanged":
        failing = [] if event["ok"] else ["model.right"]
        check(detail["failingTaps"] == failing and set(detail["taps"]) == set(cmd["taps"]), "protected taps")
        for tap, data in detail["taps"].items():
            check(data["ok"] is data["bitExact"] is (tap not in failing)
                  and data["changeDb"] == (-12 if tap in failing else 0)
                  and data["residualDb"] == (-2.51 if tap in failing else -200.0), "tap verdict")
        if not event["ok"]:
            check(manifest["failure"]["failingTaps"] == failing
                  and event["error"]["failingTaps"] == failing
                  and "model.right" in manifest["failure"]["message"], "failure attribution")


def check_stream(manifest, operations, source, negative):
    """Compare this CLI trace with the reviewed files. No actions are executed."""
    params = manifest["params"]
    check(source["name"] == manifest["scenario"]["name"] and manifest["actor"] == "scenario", "scenario")
    counts = dict.fromkeys(("ui", "domain", "audio", "wait", "assert"), 0)
    if manifest["result"] == "error":
        msg = manifest["failure"].get("message", "")
        check(source.get("params") and manifest["failedStep"] == "(parameters)" and not params
              and not manifest["fixtures"] and not manifest["captures"] and manifest["counts"] == counts
              and manifest["clock"]["endFrame"] == 0 and manifest["failure"]["parameter"] == "depthDb"
              and isinstance(msg, str) and msg.startswith("Parameter 'depthDb' must be "),
              "invalid parameter provenance")
        return
    check(set(params) == set(source.get("params", {})), "resolved parameters")
    if params:
        depth = params["depthDb"]
        check(-24 <= depth <= -3 and (depth * 10) == round(depth * 10), "depth grid")

    expected = []
    for block, field in (("SETUP", "setup"), ("STEPS", "steps"), ("CLEANUP", "finally")):
        for i, raw in enumerate(source[field], 1):
            cmd = {k: params[v["$param"]] if isinstance(v, dict) and "$param" in v else v
                   for k, v in raw.items()}
            cmd.setdefault("id", f"{block.lower()}-{i}")
            expected.append((block, cmd))
            if negative and cmd["id"] == "rest-intact":
                break
    check(len(operations) == len(expected), "missing or extra commands")
    fixture = ROOT / "drive/fixtures/mixer.separated-stems.json"
    frame, previous_end = 0, None
    for event, (block, cmd) in zip(operations.values(), expected):
        op = cmd["op"]
        prefix = op.partition(".")[0]
        kind = {"setup": "domain", "measure": "audio"}.get(prefix, prefix)
        ok = not (negative and cmd["id"] == "rest-intact")
        check(event["version"] == 1 and event["actor"] == "scenario" and event["block"] == block
              and event.get("phase") == ("cleanup" if block == "CLEANUP" else None), "event origin")
        check(event["command"] == cmd and event["op"] == op and event["step"] == cmd["id"]
              and event["path"] == kind and event.get("target") == cmd.get("target"), "command " + cmd["id"])
        check(event["ok"] is ok and (("error" not in event) if ok else event["error"] == manifest["failure"]),
              "operation result")
        check(previous_end is None or previous_end <= event["startNanos"], "event order")
        previous_end = event["endNanos"]
        check(event["startFrame"] == frame and event["fixtureGeneration"] == 1, "start frame or generation")
        if block != "CLEANUP":
            counts[kind] += 1
        if kind == "domain":
            d = event["detail"]
            count = len(json.loads(fixture.read_bytes())["ops"])
            check(d["fixture"] == cmd["name"] and d["ops"] == count and d["generation"] == 1
                  and d["sha256"] == sha(fixture.read_bytes()), "fixture provenance")
            counts[kind] += count - 1
        if kind == "audio":
            check(event["detail"]["frames"] == cmd["frames"] and event["detail"]["startFrame"] == frame,
                  "render range")
            frame += cmd["frames"]
        if kind == "assert":
            check_assertion(event, manifest)
        if kind == "ui" and op != "ui.releaseOwnedHolds":
            check_dispatch(event)
        check(event["endFrame"] == frame == event["frame"], "end frame")
    check(frame == manifest["clock"]["endFrame"], "duration")
    check(manifest["counts"] == counts, "operation counts")
    check(negative or ("failure" not in manifest and "failedStep" not in manifest), "contradictory verdict")


def audit(directory, surface, expected_revision=None, identities=None):
    manifest = json.loads((directory / "manifest.json").read_bytes())
    run_id = manifest["runId"]
    if expected_revision is not None:
        check(manifest["build"]["gitCommit"] == expected_revision, "unexpected build revision")
    check(manifest["drive"] == 1 and manifest["startFrame"] == manifest["startingFixtureGeneration"] == 0,
          "fresh CLI origin")
    name = manifest["scenario"]["name"]
    check(manifest["mode"] == "sim" and manifest["surface"] == surface
          and ("app" in manifest) is (surface == "window")
          and manifest["hardware"] == "none" and manifest["audio"] == "simulated", "evidence class")
    check(manifest["clock"]["mode"] == "drive" and manifest["clock"]["sampleRate"] == RATE, "clock")
    check(name in {"mixer.give-me-space.drums-only", "mixer.give-me-space.depth",
                   "mixer.give-me-space.all-backing-negative"}, "unexpected scenario")
    negative = name.endswith(".all-backing-negative")
    scenario = ROOT / "drive/scenarios" / ("negative/mixer-give-me-space-all-backing.json" if negative
                                           else name.replace(".", "-") + ".json")
    check(manifest["scenario"]["sha256"] == sha(scenario.read_bytes()), "scenario hash")
    files = {str(p.relative_to(directory)) for p in directory.rglob("*") if p.is_file()}
    check(manifest["screenshotPolicy"] == "omitted" and not any(f.endswith(".png") for f in files),
          "screenshot policy")
    listed = {"manifest.json"}
    operations = {}
    for line in (directory / "steps.jsonl").read_text().splitlines():
        event = json.loads(line)
        check(all(event[k] == manifest[k] for k in ("instanceId", "runId", "clientId")), "event identity")
        check(event["operationId"] not in operations and event["startNanos"] <= event["endNanos"], "event correlation")
        operations[event["operationId"]] = event

    if identities is None:
        identities = set()
    check(run_id.startswith(name + "-"), "run identity")
    for identifier in [manifest["clientId"], manifest["instanceId"], run_id[len(name) + 1:],
                       *(c["id"] for c in manifest["captures"].values()), *operations]:
        check(isinstance(identifier, str) and str(UUID(identifier)) == identifier
              and identifier not in identities, "invalid or reused identity")
        identities.add(identifier)
    check_stream(manifest, operations, json.loads(scenario.read_bytes()), negative)
    check(len({item["id"] for item in manifest["artifacts"]}) == len(manifest["artifacts"]), "artifact identity")
    raw = {}
    hashes = {}
    for item in manifest["artifacts"]:
        path = item["path"]
        check(path in files and path not in listed, "duplicate or missing artifact " + path)
        listed.add(path)
        data = (directory / path).read_bytes()
        check(len(data) == item["bytes"] and sha(data) == item["sha256"], "artifact " + path)
        if not path.endswith(".wav"):
            continue
        hashes[path] = sha(data)
        window = item["capture"]
        cap = manifest["captures"][window]
        event = operations[cap["operationId"]]
        check(path == f"audio/{window}.{item['tap']}.wav" and item["tap"] in ("model", "monitor"),
              "capture path")
        check(event["op"] == "measure.capture" and event["detail"]["capture"] == window
              and cap["sampleRate"] == RATE and set(cap["taps"]) == set(TAPS)
              and event["detail"]["taps"] == cap["taps"], "capture producer or levels")
        check(item["captureId"] == cap["id"] == event["detail"]["captureId"], "capture ID")
        check(item["operationId"] == cap["operationId"] and item["step"] == event["step"] == cap["step"], "producer")
        check(item["fixtureGeneration"] == cap["fixtureGeneration"] == event["fixtureGeneration"], "generation")
        check(item["frames"] == cap["frames"] == RATE and item["startFrame"] == cap["startFrame"]
              == event["startFrame"] == (WINDOWS.index(window) + 1) * RATE, "alignment")
        check(event["endFrame"] == cap["startFrame"] + RATE and event["command"]["as"] == window, "capture bounds")
        for side, samples in zip(("left", "right"), stereo(data)):
            tap = item["tap"] + "." + side
            check(sha(samples) == cap["taps"][tap]["pcmSha256"], window + " " + tap)
            values = struct.unpack("<48000f", samples)
            check(all(map(math.isfinite, values)), "invalid samples")
            peak = max(map(abs, values))
            check(peak > 0 and abs(20 * math.log10(peak) - cap["taps"][tap]["peakDb"]) <= 0.00051
                  and abs(10 * math.log10(math.fsum(x*x for x in values) / RATE)
                          - cap["taps"][tap]["rmsDb"]) <= 0.00051, "PCM levels")
            raw[window, tap] = samples
    check(files == listed, "unlisted artifacts")
    if manifest["result"] == "error":
        check(manifest["failure"]["code"] == "invalid_parameter" and not operations and not raw, "invalid input")
        print(run_id, "invalid parameter, zero operations")
        return manifest, hashes

    fixture = ROOT / "drive/fixtures/mixer.separated-stems.json"
    check(manifest["fixtures"] == {"mixer.separated-stems": sha(fixture.read_bytes())}, "fixture hash")
    expected_windows = ("baseline", "held") if negative else WINDOWS
    check(set(manifest["captures"]) == set(expected_windows) and len(hashes) == 2 * len(expected_windows),
          "capture inventory")
    check(len({c["id"] for c in manifest["captures"].values()}) == len(expected_windows), "capture identity")
    expected_depth = manifest["params"].get("depthDb", -12)
    states = {}
    for when in (("before", "at-failure", "after") if negative else ("before", "after")):
        state = json.loads((directory / f"state-{when}.json").read_bytes())
        check(state["mixer.output.armed"] is False and state["mixer.monitor.armed"] is False, "armed output")
        states[when] = state
    before_state = states["before"]
    check(before_state["mixer.clock.frames"] == 0 and before_state["mixer.space.held"] is False
          and before_state["mixer.space.currentOffsetDb"] == 0, "baseline telemetry")
    state = states["after"]
    check(state["mixer.clock.frames"] == manifest["clock"]["endFrame"]
          and state["mixer.space.held"] is negative
          and state["mixer.space.depthDb"] == expected_depth
          and state["mixer.space.currentOffsetDb"] == (-12 if negative else 0), "last rendered telemetry")
    tree = json.loads((directory / "tree-after.json").read_bytes())
    check(any(n["id"] == "mixer.space.hold" and n["visible"] for n in tree), "hidden hold surface")
    presses = [e for e in operations.values() if e["op"] == "ui.press"]
    check(len(presses) == 1 and presses[0]["target"] == "mixer.space.hold"
          and presses[0]["stages"]["dispatched"]["listeners"] > 0, "hold dispatch")
    releases = [e for e in operations.values() if e["op"] == "ui.release"]
    for event in operations.values():
        if event["op"] == "ui.releaseOwnedHolds":
            nested = event["detail"]["released"]
            check(event["stages"]["dispatched"]["releases"] == len(nested) == int(negative), "cleanup count")
            for release in nested:
                check(release["operationId"] == event["operationId"] and release["op"] == "ui.release"
                      and release["block"] == "CLEANUP" and "error" not in release
                      and release["event"] == "cleanup_complete" and release["reason"] == "release_owned"
                      and release["dispatched"]["listeners"] > 0 and release["actor"] == "scenario"
                      and event["startNanos"] <= release["startNanos"] <= release["endNanos"] <= event["endNanos"]
                      and all(release[k] == manifest[k] for k in ("instanceId", "runId", "clientId")),
                      "nested release")
            releases.extend(nested)
    check(len(releases) == 1 and releases[0]["ok"] and releases[0]["cleanup"] == "released"
          and releases[0]["pressOperationId"] == presses[0]["operationId"], "unconfirmed release")
    hold = presses[0]["hold"]
    check(hold["state"] == "HELD" and hold["owner"] == manifest["clientId"]
          and hold["target"] == releases[0]["target"] == presses[0]["target"]
          and releases[0]["hold"] == hold["id"], "hold ownership")
    baseline = {}
    expected_tones = {
        "model.left": (330.0, -12.0),
        "model.right": (550.0, -12.0),
        "monitor.left": (330.0, -18.0),
        "monitor.right": (550.0, -18.0),
    }
    for tap in TAPS:
        samples = struct.unpack("<48000f", raw["baseline", tap])
        check(all(map(math.isfinite, samples)), "invalid baseline " + tap)
        check(math.sqrt(sum(x*x for x in samples) / RATE) > 0.01, "silent baseline " + tap)
        freq, db = expected_tones[tap]
        amp = 10.0 ** (db / 20.0)
        tone_err = max(abs(s - math.sin(2.0 * math.pi * freq * i / RATE) * amp)
                       for i, s in enumerate(samples))
        check(tone_err <= 1e-6, "baseline fixture waveform " + tap)
        baseline[tap] = samples
    if negative:
        changed = [tap for tap in TAPS[1:] if raw["baseline", tap] != raw["held", tap]]
        check(manifest["result"] == "failed" and manifest["failure"]["code"] == "assertion_failed"
              and manifest["failedStep"] == "rest-intact" and changed == ["model.right"], "wrong bus")
        check([e["step"] for e in operations.values() if not e["ok"]] == ["rest-intact"], "unexpected failure")
        for tap in TAPS[:2]:
            held = struct.unpack("<48000f", raw["held", tap])
            check(all(abs(y - x * 10 ** (-12 / 20)) <= 1e-7 for x, y in zip(baseline[tap], held)),
                  "wrong-bus gain " + tap)
        print(run_id, "wrong bus confirmed", changed)
        return manifest, hashes

    check(all(e["ok"] for e in operations.values()), "failed step in a passing report")
    check(manifest["result"] == "passed" and manifest["clock"]["endFrame"] == 7 * RATE, "verdict or duration")
    check(len(hashes) == 12 and set(manifest["captures"]) == set(WINDOWS), "missing retained WAVs")
    for window in WINDOWS[1:]:
        for tap in TAPS[1:] if window in ("attack", "held", "release") else TAPS:
            check(raw[window, tap] == raw["baseline", tap], "unexpected change " + window + " " + tap)

    depth = manifest["params"].get("depthDb", -12)
    ref = baseline["model.left"]
    errors = []
    for window in ("attack", "held", "release"):
        values = struct.unpack("<48000f", raw[window, "model.left"])
        check(all(math.isfinite(v) for v in values), "invalid sample")
        if window == "held":
            measured = 10 * math.log10(sum(x*x for x in values) / sum(x*x for x in ref))
            check(abs(measured - depth) < 0.0001, "measured depth")
        def expected(i):
            fraction = {"attack": min(i / 24000, 1), "held": 1, "release": (RATE - i) / RATE}[window]
            return ref[i-1] * math.exp(math.log(10) * depth * fraction / 20)
        errors.append(max(abs(v - expected(i)) for i, v in enumerate(values, 1)))
    ramps = [e["detail"] for e in operations.values() if e["op"] == "assert.gainRamp"]
    check(len(ramps) == 3 and all(abs(ramp["maxAbsoluteError"] - error) <= 1e-12
                                  for ramp, error in zip(ramps, errors)), "reported trajectory errors")
    check(max(errors) <= 1e-7, "envelope " + str(errors))
    print(run_id, f"{measured:.5f} dB, max errors", *[f"{e:.3g}" for e in errors])
    return manifest, hashes


def main(argv):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--expected-revision", help="exact gitCommit value expected from the launcher")
    parser.add_argument("--surface", choices=("offscreen", "window"), default="offscreen")
    parser.add_argument("--compare-offscreen", type=Path,
                        help="also audit same-named directories here and require identical WAV bytes")
    parser.add_argument("paths", type=Path, nargs="+")
    args = parser.parse_args(argv)
    if args.compare_offscreen and args.surface != "window":
        parser.error("--compare-offscreen requires --surface window")
    ids = set()
    repeats = {}
    identities = set()

    def verify(path, surface):
        manifest, hashes = audit(path, surface, args.expected_revision, identities)
        check(manifest["runId"] not in ids, "reused run ID")
        ids.add(manifest["runId"])
        key = (manifest["scenario"]["name"], json.dumps(manifest["params"], sort_keys=True))
        check(repeats.setdefault(key, hashes) == hashes, "different WAV bytes for repeated scenario")
        return key, manifest["result"], hashes

    for path in args.paths:
        result = verify(path, args.surface)
        if args.compare_offscreen:
            reference = verify(args.compare_offscreen / path.name, "offscreen")
            check(result == reference, f"surface mismatch for {path.name}")
    print(f"Verified {len(ids)} distinct runs across {len(repeats)} scenario and parameter combinations")


if __name__ == "__main__":
    main(sys.argv[1:])
