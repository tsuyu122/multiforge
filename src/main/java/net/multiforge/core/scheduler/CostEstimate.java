package net.multiforge.core.scheduler;

/**
 * Running estimate of what one object costs to tick, so that threads are only woken when the
 * work would take long enough to repay waking them.
 */
public final class CostEstimate {

    private double nanosPerItem = -1.0;

    public synchronized void record(long items, long nanos) {
        if (items <= 0L) {
            return;
        }
        double sample = (double) nanos / (double) items;
        nanosPerItem = nanosPerItem < 0.0 ? sample : nanosPerItem * 0.9 + sample * 0.1;
    }

    /** False until something has been measured: the first tick runs on the server thread. */
    public synchronized boolean worthSplitting(long items, double minMillis) {
        return nanosPerItem >= 0.0 && items * nanosPerItem >= minMillis * 1_000_000.0;
    }
}
