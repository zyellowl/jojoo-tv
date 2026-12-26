"""Decode synchronized marker IDs in AVD recordings. Positive offsets mean audio first."""

import argparse
import io
import pathlib
import subprocess as sp

import numpy as np


def analyze(path):
    def pts(kind, fields):
        rows = sp.check_output(
            [
                "ffprobe",
                "-v",
                "fatal",
                "-select_streams",
                kind,
                "-show_frames",
                "-show_entries",
                "frame=" + fields,
                "-of",
                "csv=p=0",
                path,
            ]
        )
        return np.loadtxt(io.BytesIO(rows), delimiter=",")

    def decode(*args):
        return sp.check_output(["ffmpeg", "-v", "fatal", "-i", path, *args, "-"])

    def rise(mask):
        return np.flatnonzero(np.diff(mask.astype("i1")) > 0) + 1

    v = pts("v", "pts_time")
    grey = np.frombuffer(
        decode(
            "-an",
            "-vf",
            "scale=16:9:flags=area,format=gray",
            "-fps_mode",
            "passthrough",
            "-f",
            "rawvideo",
        ),
        dtype="u1",
    ).reshape(-1, 9, 16)
    if len(grey) != len(v):
        raise ValueError("Finish the recording before analysis")
    edges = rise(grey[:, 4, 8] > 185)
    ids = (grey[edges, 0, :][:, [2, 6, 10]] > 120) @ np.array([1, 2, 4])
    a = pts("a", "pts_time,nb_samples")
    x = np.frombuffer(decode("-vn", "-ac", "1", "-f", "f32le"), dtype=np.float32)
    if len(x) != a[:, 1].sum():
        raise ValueError("Audio samples and timestamps differ")
    rate = int(
        sp.check_output(
            [
                "ffprobe",
                "-v",
                "fatal",
                "-select_streams",
                "a:0",
                "-show_entries",
                "stream=sample_rate",
                "-of",
                "csv=p=0",
                path,
            ]
        )
    )
    n = rate // 100
    rms = np.mean(x[: len(x) // n * n].reshape(-1, n) ** 2, axis=1) ** 0.5
    k = rise(rms > np.percentile(rms, 95) * 0.4)
    k = k[np.r_[True, np.diff(k) > 35]] * n if len(k) else k
    start = np.cumsum(a[:, 1]) - a[:, 1]
    fr = np.searchsorted(start, k, side="right") - 1
    tones = a[fr, 0] + (k - start[fr]) / rate

    def classify(i):
        sig = x[i + n : i + 10 * n]
        if len(sig) < n * 2:
            return -1
        freq = (
            np.abs(np.fft.rfft(sig * np.hanning(len(sig)))).argmax() * rate / len(sig)
        )
        tag = round((freq - 700) / 120)
        return tag if abs(freq - 700 - 120 * tag) < 35 and tag in range(8) else -1

    # Frequency encodes the same three bits as the top row of video.
    # Pair within half the eight-second cycle. Each tone is consumed at most once.
    labels = np.array([classify(i) for i in k])
    matched = []
    for j, marker in zip(edges, ids):
        idx = np.where((labels == marker) & (abs(tones - v[j]) < 3.9))[0]
        if not len(idx):
            continue
        nearest = idx[np.argmin(abs(tones[idx] - v[j]))]
        labels[nearest] = -1
        matched.append([float(v[j]), round((v[j] - tones[nearest]) * 1000, 1)])
    print(
        path.name,
        "duration",
        round(v[-1], 1),
        "flash, tone, paired",
        len(edges),
        len(tones),
        len(matched),
    )
    if not matched:
        raise ValueError("no pairs")
    vals = np.array(matched)[:, 1]
    print(
        "median, abs95, absmax, first15, last15",
        np.round(
            [
                np.median(vals),
                np.percentile(abs(vals), 95),
                max(abs(vals)),
                np.median(vals[:15]),
                np.median(vals[-15:]),
            ],
            1,
        ),
    )
    return {
        "seconds": float(v[-1]),
        "flash": len(edges),
        "tone": len(tones),
        "pairs": matched,
    }


def excursions(paired):
    """Report short runs of late audio/video that minute medians can hide."""
    runs = []
    current = []
    for t, delta in paired:
        if current and (
            t - current[-1][0] > 1.6 or delta * current[-1][1] <= 0 or abs(delta) < 120
        ):
            runs.append(current)
            current = []
        if abs(delta) >= 120:
            current.append((t, delta))
    if current:
        runs.append(current)
    return runs


def report(folder, spot, sampled=False):
    paired = []
    total = 0
    last = 0
    for path in sorted(folder.glob("*.webm")):
        stats = analyze(path)
        start = int(path.stem)
        if not spot and not sampled and start - last > 10:
            raise ValueError("Missing recording interval")
        last = start + stats["seconds"]
        total += stats["seconds"]
        paired.extend((start + t, delta) for t, delta in stats["pairs"])
    if not paired or len(paired) < total * 0.90:
        raise ValueError("Too few paired markers")
    times, delta = np.array(paired).T
    print(
        "Paired",
        len(delta),
        "seconds captured",
        round(total, 1),
        "median ms",
        round(np.median(delta), 1),
        "p95 absolute ms",
        round(np.percentile(abs(delta), 95), 1),
    )
    if spot:
        return
    runs = excursions(paired)
    print("Markers at or above 120 ms", sum(map(len, runs)))
    for run in runs:
        if len(run) >= 3:
            print(
                "Offset alert, seconds, markers, signed peak ms",
                round(run[0][0], 1),
                round(run[-1][0], 1),
                len(run),
                max((x for _, x in run), key=abs),
            )
    # Check each full minute, including the middle. A good endpoint alone
    # cannot rule out a large offset that was subsequently corrected.
    medians = []
    minutes = (
        [0, 1, 10, 11, 20, 21, *range(28, 34), *range(39, 42)]
        if sampled
        else range(int(last // 60))
    )
    for minute in minutes:
        part = delta[(times >= minute * 60) & (times < (minute + 1) * 60)]
        if len(part) < 48:
            raise ValueError(f"Insufficient markers in minute {minute + 1}")
        medians.append(np.median(part))
    print("Minute starts", list(minutes))
    print("One-minute medians, ms", np.round(medians, 1))
    baseline = np.median(delta[times < 60])
    end = np.median(delta[times > last - 60])
    print(
        "First/last 60s",
        round(baseline, 1),
        round(end, 1),
        "change (ms)",
        round(end - baseline, 1),
    )
    if (
        not medians
        or max(abs(np.array(medians) - baseline)) >= 60
        or max(abs(np.array(medians))) >= 120
    ):
        raise SystemExit("Sustained A/V offset or drift detected")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("folder", type=pathlib.Path)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--spot", action="store_true")
    mode.add_argument("--sampled", action="store_true")
    args = parser.parse_args()
    report(args.folder, args.spot, args.sampled)
