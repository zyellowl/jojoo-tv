import cc.jojoo.tv.PcmTimeline;
import dev.aquiles.airplayandroidtv.AvSync;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

// Offline checks on decoded frames of source.py. No Android clock or output hardware here.
public final class TraceCheck {
    private static final int RATE = 48_000;
    private static final long THREE_HOURS_US = 10_800_000_000L;

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    public static void main(String[] args) throws Exception {
        var input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        var timeline = new PcmTimeline();
        var drifting = new PcmTimeline();
        long maximumDrift = 0, lastRebase = 0;
        var mirror = AvSync.INSTANCE;
        mirror.reset();
        long firstVideo = -1, lastVideo = -1, origin = -1, firstAudio = -1;
        long frames = 0, total = 0, gap = -1, worstResponseUs = 0, worstProjectionNs = 0;
        int corrections = 0, video = 0, audio = 0;
        for (String line; (line = input.readLine()) != null; ) {
            if (!line.startsWith("audio,") && !line.startsWith("video,")) continue;
            String[] fields = line.split(",", 4);
            long pts = Math.round(Double.parseDouble(fields[1]) * 1_000_000);
            if (fields[0].equals("video")) {
                if (firstVideo < 0) firstVideo = pts;
                require(pts > lastVideo, "Non-increasing video timestamp");
                lastVideo = pts;
                // Simulated output feedback at each video timestamp. Sender runs 200 ppm fast.
                long elapsedNs = (pts - firstVideo) * 1000L;
                long now = 5_000_000_000L + elapsedNs;
                long remote = 900_000_000_000_000_000L + elapsedNs + elapsedNs / 5000;
                long output = now + 410_000_000L;
                mirror.audio(remote, output + (video % 5 - 2) * 1_000_000L, now);
                long error = mirror.mapToLocalPlaybackNs(remote, now) - output;
                worstProjectionNs = Math.max(worstProjectionNs, Math.abs(error));
                video++;
                continue;
            }
            if (origin < 0) firstAudio = origin = pts;
            int samples = Integer.parseInt(fields[2]);
            long delta = pts - origin - frames * 1_000_000L / RATE;
            if (Math.abs(delta) > 50) {
                require(Math.abs(delta - 128_000) <= 50, "Unexpected audio gap at " + pts);
                if (gap < 0) gap = pts;
                require(pts - gap <= 100_000L, "Late correction at " + pts);
            }
            if (timeline.submit(pts, samples, RATE)) {
                require(gap >= 0, "Spurious correction at " + pts);
                System.out.printf("gap at %d us, signal after %d us%n", gap - firstAudio, pts - gap);
                worstResponseUs = Math.max(worstResponseUs, pts - gap);
                origin = pts;
                frames = 0;
                gap = -1;
                corrections++;
            }
            // Independent PCM run with a continuous clock and no missing timestamps.
            long sampleTime = total * 1_000_000L / RATE;
            long drift = sampleTime / 5000;
            maximumDrift = Math.max(maximumDrift, drift - lastRebase);
            if (drifting.submit(sampleTime + drift, samples, RATE)) lastRebase = drift;
            frames += samples;
            total += samples;
            audio++;
        }
        require(firstAudio == firstVideo, "Different starting timestamps");
        require(lastVideo - firstVideo >= THREE_HOURS_US - 40_000 && video >= 270_000,
                "Truncated video");
        require(total == RATE * 10_800L - 10 * 6 * 1024, "Incomplete audio");
        require(corrections == 10 && gap < 0, "Not all gaps corrected");
        System.out.printf("video=%d audio=%d samples=%d signals=%d maxResponseUs=%d "
                        + "maxSimulatedClockErrorNs=%d%n",
                video, audio, total, corrections, worstResponseUs, worstProjectionNs);
        System.out.println("maxSimulatedPcmDriftUs=" + maximumDrift);
        require(worstProjectionNs < 5_000_000L, "Unstable synthetic mirror clock");
        require(maximumDrift < 46_000L, "Late PCM drift correction");
    }
}
