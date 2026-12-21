package org.inaturalist.android;

import java.util.ArrayList;
import java.util.List;

/** Main-thread fan-in. A canceled or timed-out supplier cannot publish late results. */
final class SuggestionBatch<T> {
    private final List<T> matches = new ArrayList<>();
    private int remaining;

    SuggestionBatch(int providers) {
        remaining = providers;
    }

    boolean accept(List<T> items) {
        if (done()) return false;
        remaining--;
        matches.addAll(items);
        return true;
    }

    void cancel() { remaining = 0; }
    boolean done() { return remaining == 0; }
    List<T> snapshot() { return new ArrayList<>(matches); }
}
