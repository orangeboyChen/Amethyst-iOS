package com.nowcent.homelab.minecraftclient.performance;

import java.util.Arrays;

// Render-thread diagnostics only. A frame interval starts at the previous
// completed frame. Menu/loading transitions must discard that baseline.
public final class FrameWindow {
    private final long[] intervals = new long[1024];
    private long start, last, tickStart, tickNanos;
    private int count, ticks, currentTicks, peak, late;
    private boolean started;

    public void reset() {
        started = false;
        count = ticks = currentTicks = peak = late = 0;
        tickNanos = 0;
    }

    public void restart(long now) {
        reset();
        started = true;
        start = last = now;
    }

    public void beforeTick(long now) { tickStart = now; }

    public void afterTick(long now) {
        tickNanos += now - tickStart;
        ticks++;
        currentTicks++;
    }

    public boolean frame(long now) {
        if (!started) {
            restart(now);
            return false;
        }
        long delta = now - last;
        last = now;
        intervals[count++] = delta;
        if (delta > 1_000_000_000L / 60) late++;
        peak = Math.max(peak, currentTicks);
        currentTicks = 0;
        return now - start >= 5_000_000_000L || count == intervals.length;
    }

    public int frames() { return count; }
    public double averageMillis() { return (last-start)/1e6/count; }

    public String report() {
        Arrays.sort(intervals, 0, count);
        return "frames=" + count + " p95Ms=" + intervals[(95*count-1)/100]/1e6
            + " over60HzBudget=" + late + " ticks=" + ticks + " maxTicksPerFrame=" + peak
            + " tickMsPerFrame=" + tickNanos/1e6/count + " otherMsPerFrame=" + (last-start-tickNanos)/1e6/count;
    }
}
