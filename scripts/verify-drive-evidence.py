"""Independent offline audit of Give Me Space CLI runs made with --keep-audio."""
import argparse
import hashlib
import json
import math
import struct
import sys
from pathlib import Path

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


def audit(directory, surface):
    manifest = json.loads((directory / "manifest.json").read_bytes())
    run_id = manifest["runId"]
    name = manifest["scenario"]["name"]
    check(manifest["mode"] == "sim" and manifest["surface"] == surface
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
        check(item["captureId"] == cap["id"] == event["detail"]["captureId"], "capture ID")
        check(item["operationId"] == cap["operationId"] and item["step"] == event["step"] == cap["step"], "producer")
        check(item["fixtureGeneration"] == cap["fixtureGeneration"] == event["fixtureGeneration"], "generation")
        check(item["frames"] == cap["frames"] == RATE and item["startFrame"] == cap["startFrame"]
              == event["startFrame"] == (WINDOWS.index(window) + 1) * RATE, "alignment")
        check(event["endFrame"] == cap["startFrame"] + RATE and event["command"]["as"] == window, "capture bounds")
        for side, samples in zip(("left", "right"), stereo(data)):
            tap = item["tap"] + "." + side
            check(sha(samples) == cap["taps"][tap]["pcmSha256"], window + " " + tap)
            raw[window, tap] = samples
    check(files == listed, "unlisted artifacts")
    if manifest["result"] == "error":
        check(manifest["failure"]["code"] == "invalid_parameter" and not operations and not raw, "invalid input")
        print(run_id, "invalid parameter, zero operations")
        return manifest, hashes

    fixture = ROOT / "drive/fixtures/mixer.separated-stems.json"
    check(manifest["fixtures"] == {"mixer.separated-stems": sha(fixture.read_bytes())}, "fixture hash")
    for when in ("before", "after"):
        state = json.loads((directory / f"state-{when}.json").read_bytes())
        check(state["mixer.output.armed"] is False and state["mixer.monitor.armed"] is False, "armed output")
    tree = json.loads((directory / "tree-after.json").read_bytes())
    check(any(n["id"] == "mixer.space.hold" and n["visible"] for n in tree), "hidden hold surface")
    presses = [e for e in operations.values() if e["op"] == "ui.press"]
    check(len(presses) == 1 and presses[0]["target"] == "mixer.space.hold"
          and presses[0]["stages"]["dispatched"]["listeners"] > 0, "hold dispatch")
    releases = [e for e in operations.values() if e["op"] == "ui.release"]
    for event in operations.values():
        if event["op"] == "ui.releaseOwnedHolds":
            releases.extend(event["detail"]["released"])
    check(len(releases) == 1 and releases[0]["ok"] and releases[0]["cleanup"] == "released"
          and releases[0]["pressOperationId"] == presses[0]["operationId"], "unconfirmed release")
    baseline = {}
    for tap in TAPS:
        samples = struct.unpack("<48000f", raw["baseline", tap])
        check(all(map(math.isfinite, samples)), "invalid baseline " + tap)
        check(math.sqrt(sum(x*x for x in samples) / RATE) > 0.01, "silent baseline " + tap)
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
    check(max(errors) <= 1e-7, "envelope " + str(errors))
    print(run_id, f"{measured:.5f} dB, max errors", *[f"{e:.3g}" for e in errors])
    return manifest, hashes


def main(argv):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--surface", choices=("offscreen", "window"), default="offscreen")
    parser.add_argument("--compare-offscreen", type=Path,
                        help="also audit same-named directories here and require identical WAV bytes")
    parser.add_argument("paths", type=Path, nargs="+")
    args = parser.parse_args(argv)
    if args.compare_offscreen and args.surface != "window":
        parser.error("--compare-offscreen requires --surface window")
    ids = set()
    repeats = {}

    def verify(path, surface):
        manifest, hashes = audit(path, surface)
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
