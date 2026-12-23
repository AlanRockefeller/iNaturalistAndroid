package org.inaturalist.android;

import static java.util.Collections.*;
import static org.junit.Assert.*;
import org.junit.Test;

public class SuggestionBatchTest {
    @Test public void failedProviderAndLateSuccess() {
        SuggestionBatch<String> batch = new SuggestionBatch<>(2);
        assertTrue(batch.accept(emptyList(), false));
        assertFalse(batch.done());
        assertTrue(batch.accept(singletonList("Chocó"), true));
        assertTrue(batch.done());
        assertEquals(singletonList("Chocó"), batch.snapshot());
    }

    @Test public void onlyAnswersOfAllProvidersAreRemembered() {
        SuggestionBatch<String> partial = new SuggestionBatch<>(2);
        partial.accept(singletonList("Lima"), true);
        assertFalse(partial.complete());
        partial.accept(emptyList(), false);
        assertTrue(partial.done());
        assertFalse(partial.complete());

        SuggestionBatch<String> full = new SuggestionBatch<>(2);
        full.accept(singletonList("Lima"), true);
        full.accept(emptyList(), true);
        assertTrue(full.complete());
    }

    @Test public void postalCodesAreNotCoordinates() {
        for (String code : new String[]{"10001", "101", "94110-1234", "94110 1234", "110 00", "Lima"}) assertFalse(code, PlaceLookup.isCoordinates(code));
        for (String point : new String[]{"40.7, -74", "40 -74", "-12.05 -77.04", "40.7"}) assertTrue(point, PlaceLookup.isCoordinates(point));
    }

    @Test public void obsoleteQueriesAndTimeout() {
        SuggestionBatch<String> old = new SuggestionBatch<>(2);
        old.cancel();
        SuggestionBatch<String> current = new SuggestionBatch<>(2);
        assertTrue(current.accept(singletonList("Oxapampa"), true));
        assertFalse(old.accept(singletonList("Oaxaca"), true));
        current.cancel();
        assertFalse(current.accept(singletonList("late reply"), true));
        assertEquals(singletonList("Oxapampa"), current.snapshot());
    }
}
