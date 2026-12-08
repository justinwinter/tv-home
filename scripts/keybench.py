#!/usr/bin/env python3
"""Key-to-first-frame bench for dev.jw.tvhome that keeps every key (slow ones too).

The launcher's LatencyProbe logs, for each D-pad press, the time from the key's own eventTime to the
first frame that finished after it (tag tvhome-latency). This script turns the probe on, presses a fixed
key sequence on Home through adb, reads those lines and writes keybench.json.
Run by hand:  TV=<TV_IP>:5555 scripts/keybench.py --out bench/05-name [--keys 36 --series 3]
It changes one thing on the TV, the log tag property, and sets it back at the end.
"""
import argparse, json, os, re, statistics, subprocess, sys, time

SEQ = [22, 22, 22, 21, 21, 21, 20, 22, 22, 21, 21, 19]  # same order as cleanyourtv's bench.py
LINE = re.compile(r"key=(\d+) event=(\d+) dispatch=(-?\d+) frame=(\w+) frames=(\d+) slowest=(\d+)")


def adb(tv, *args, check=True):
    return subprocess.run(["adb", "-s", tv, *args], capture_output=True, text=True, check=check).stdout


def pct(values, q):
    if not values:
        return None
    values = sorted(values)
    return values[min(len(values) - 1, int(round(q * (len(values) - 1))))]


def summary(values):
    return {"p50": pct(values, 0.5), "p95": pct(values, 0.95), "max": max(values) if values else None,
            "mean": round(statistics.mean(values), 1) if values else None, "n": len(values)}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", required=True)
    ap.add_argument("--keys", type=int, default=36)
    ap.add_argument("--series", type=int, default=3)
    ap.add_argument("--gap", type=float, default=0.8, help="seconds between keys")
    a = ap.parse_args()
    tv = os.environ.get("TV") or sys.exit("set TV=<TV_IP>:5555")
    os.makedirs(a.out, exist_ok=True)
    adb(tv, "shell", "setprop", "log.tag.tvhome-latency", "DEBUG")
    try:
        rows = []
        for s in range(a.series):
            adb(tv, "shell", "input", "keyevent", "3")  # Home: probe re-reads the tag on resume
            time.sleep(3)
            adb(tv, "shell", "input", "keyevent", "20")  # wake: apps showing, first tile focused
            time.sleep(2)
            adb(tv, "logcat", "-c")
            for i in range(a.keys):
                adb(tv, "shell", "input", "keyevent", str(SEQ[i % len(SEQ)]))
                time.sleep(a.gap)
            time.sleep(1.2)
            log = adb(tv, "logcat", "-d", "-s", "tvhome-latency")
            if s == 0 and "probe on" not in log and not LINE.search(log):
                sys.exit("the probe is off: no 'probe on' line after Home (is this build installed?)")
            for line in log.splitlines():
                m = LINE.search(line)
                if m:
                    k, ev, disp, frame, frames, slowest = m.groups()
                    rows.append({"series": s + 1, "key": int(k), "dispatch_ms": int(disp),
                                 "frame_ms": None if frame == "none" else int(frame),
                                 "frames": int(frames), "slowest_frame_ms": int(slowest)})
    finally:
        adb(tv, "shell", "setprop", "log.tag.tvhome-latency", "''", check=False)
    if len(rows) < a.keys * a.series:
        sys.exit(f"only {len(rows)} of {a.keys * a.series} keys were logged; not writing a result")
    drawn = [r for r in rows if r["frame_ms"] is not None]
    result = {
        "pressed": a.keys * a.series, "logged": len(rows), "no_frame": len(rows) - len(drawn),
        "key_to_first_frame_ms": summary([r["frame_ms"] for r in drawn]),
        "key_to_dispatch_ms": summary([r["dispatch_ms"] for r in rows]),
        "dispatch_to_first_frame_ms": summary([r["frame_ms"] - r["dispatch_ms"] for r in drawn]),
        "slowest_frame_ms": summary([r["slowest_frame_ms"] for r in drawn]),
        "over_100_ms": sum(1 for r in drawn if r["frame_ms"] > 100),
        "samples": rows,
    }
    with open(os.path.join(a.out, "keybench.json"), "w") as f:
        json.dump(result, f, indent=1)
    print(json.dumps({k: v for k, v in result.items() if k != "samples"}, indent=1))


if __name__ == "__main__":
    main()
