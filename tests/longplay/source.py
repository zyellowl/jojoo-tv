"""Generate a three-hour HLS VOD with paired markers and ten 128 ms gaps."""

import argparse
import pathlib
import subprocess as sp

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("folder", type=pathlib.Path)
folder = parser.parse_args().folder
folder.mkdir()


def run(*args):
    sp.run(
        ["ffmpeg", "-nostdin", "-loglevel", "error", "-y", *args],
        cwd=folder,
        check=True,
    )


video = "color=c=0x112d3a:s=640x360:r=25:d=32,drawbox=x=160:y=90:w=320:h=180:color=white:t=fill:enable='lt(mod(t,1),0.155)'"
for i in range(3):
    video += f",drawbox=x={i * 160}:y=0:w=160:h=60:color=white:t=fill:enable='gte(mod(t,{2 << i}),{1 << i})'"
audio = r"aevalsrc=0.045*sin(2*PI*(700+120*mod(floor(t)\,8))*mod(t\,1))*lt(mod(t\,1)\,0.155):s=48000:d=32"
run(
    "-f",
    "lavfi",
    "-i",
    video,
    "-f",
    "lavfi",
    "-i",
    audio,
    "-c:v",
    "libx264",
    "-preset",
    "veryfast",
    "-pix_fmt",
    "yuv420p",
    "-g",
    "50",
    "-keyint_min",
    "50",
    "-sc_threshold",
    "0",
    "-ac",
    "2",
    "-c:a",
    "aac",
    "-b:a",
    "96k",
    "-bsf:a",
    r"noise=drop=eq(n\,0)",
    "base.mp4",
)
# 32 seconds is exactly 800 pictures and 1500 AAC packets after priming.
# Stream-copy the small loop and retain original timestamps at the missing packets.
gaps = []
for t in [700, 1630, 1798, 1990, 2250, 3550, 5380, 7170, 8930, 10670]:
    start = round((t + 0.45) * 48000 / 1024)
    gaps.append(f"between(n\\,{start}\\,{start + 5})")
run(
    "-stream_loop",
    "-1",
    "-i",
    "base.mp4",
    "-t",
    "10800",
    "-c",
    "copy",
    "-bsf:a",
    "noise=drop=" + "+".join(gaps),
    "-hls_time",
    "6",
    "-hls_list_size",
    "0",
    "-hls_playlist_type",
    "vod",
    "movie.m3u8",
)
