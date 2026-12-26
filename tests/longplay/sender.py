"""Build a doubletake test sender with the same marker IDs as source.py.
Uses a temporary copy of the pinned upstream revision. Only the synthetic
pattern generator and the synthetic PCM test tone change.
"""

import argparse
import io
import pathlib
import subprocess
import tarfile
import tempfile

REVISION = "456ae033578bd012f51470a697bf281e023e516e"


def replace_pattern(root):
    v = root / "capture_nogst_darwin.m"
    a = root / "audio_native.go"
    text = v.read_text().replace(
        "#include <math.h>", "#include <math.h>\n#include <time.h>"
    )
    start = text.index(
        "        for (int y = 0;",
        text.index(
            "size_t stride = CVPixelBufferGetBytesPerRowOfPlane(image, 0);",
            text.index("- (void)startPattern {"),
        ),
    )
    end = text.index(
        "        memset(CVPixelBufferGetBaseAddressOfPlane(image, 1)", start
    )
    text = (
        text[:start]
        + """        struct timespec stamp;
            clock_gettime(CLOCK_REALTIME, &stamp);
            int phase = stamp.tv_sec % 8;
            for (int y = 0; y < self.height; ++y) {
                memset(luma + y*stride, 42, self.width);
                if (y > self.height/4 && y < self.height*3/4 && stamp.tv_nsec < 155000000)
                    memset(luma + y*stride+self.width/4, 235, self.width/2);
                if (y < self.height/6) {
                    for (int i=0; i<3; ++i)
                        memset(luma+y*stride+i*self.width/4, (phase&(1<<i)) ? 230 : 20, self.width/4);
                }
                if (y > self.height*9/10) memset(luma+y*stride, 140, (frame%self->_fps)*self.width/self->_fps);
            }
"""
        + text[end:]
    )
    v.write_text(text)
    text = a.read_text()
    start = text.index("position := float64(t.sample % audioSampleRate)")
    end = text.index("binary.LittleEndian.PutUint16", start)
    text = (
        text[:start]
        + """instant := t.origin.Add(audioSamplesDuration(t.sample))
            phase := float64(instant.Unix()%8)
            elapsed := float64(instant.Nanosecond())/1e9
            sample := uint16(int16(32767 * 0.002 * math.Sin(2*math.Pi*300*elapsed)))
            if elapsed < 0.155 {
                sample = uint16(int16(32767 * 0.045 * math.Sin(2*math.Pi*(700+120*phase)*elapsed)))
            }
        """
        + text[end:]
    )
    a.write_text(text)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("checkout", type=pathlib.Path)
    parser.add_argument("output", type=pathlib.Path)
    args = parser.parse_args()
    if args.output.exists():
        raise FileExistsError(args.output)
    archive = subprocess.check_output(["git", "archive", REVISION], cwd=args.checkout)
    with tempfile.TemporaryDirectory() as tmp:
        with tarfile.open(fileobj=io.BytesIO(archive)) as files:
            files.extractall(tmp, filter="data")
        replace_pattern(pathlib.Path(tmp) / "internal" / "airplay")
        subprocess.run(
            [
                "go",
                "build",
                "-trimpath",
                "-tags",
                "no_gstreamer fdk_aac",
                "-o",
                str(args.output.resolve()),
                "./cmd/doubletake",
            ],
            cwd=tmp,
            check=True,
        )


if __name__ == "__main__":
    main()
