package org.inaturalist.android;

import java.util.ArrayList;
import java.util.List;

/** Main-thread fan-in. A canceled or timed-out supplier cannot publish late results. */
final class SuggestionBatch<T> {
    private final List<T> matches = new ArrayList<>();
    private int remaining;
    private boolean failed;

    SuggestionBatch(int providers) {
        remaining = providers;
    }

    /** Not ok means that the provider couldn't be reached or answered with an error. */
    boolean accept(List<T> items, boolean ok) {
        if (done()) return false;
        remaining--;
        failed |= !ok;
        matches.addAll(items);
        return true;
    }

    void cancel() { remaining = 0; }
    boolean done() { return remaining == 0; }
    /** Every provider answered, so asking again would give the same matches. */
    boolean complete() { return done() && !failed; }
    List<T> snapshot() { return new ArrayList<>(matches); }
}
