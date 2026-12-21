package org.inaturalist.android;

import static java.util.Collections.*;
import static org.junit.Assert.*;
import org.junit.Test;

public class SuggestionBatchTest {
    @Test public void failedProviderAndLateSuccess() {
        SuggestionBatch<String> batch = new SuggestionBatch<>(2);
        assertTrue(batch.accept(emptyList()));
        assertFalse(batch.done());
        assertTrue(batch.accept(singletonList("Chocó")));
        assertTrue(batch.done());
        assertEquals(singletonList("Chocó"), batch.snapshot());
    }

    @Test public void obsoleteQueriesAndTimeout() {
        SuggestionBatch<String> old = new SuggestionBatch<>(2);
        old.cancel();
        SuggestionBatch<String> current = new SuggestionBatch<>(2);
        assertTrue(current.accept(singletonList("Oxapampa")));
        assertFalse(old.accept(singletonList("Oaxaca")));
        current.cancel();
        assertFalse(current.accept(singletonList("late reply")));
        assertEquals(singletonList("Oxapampa"), current.snapshot());
    }
}
