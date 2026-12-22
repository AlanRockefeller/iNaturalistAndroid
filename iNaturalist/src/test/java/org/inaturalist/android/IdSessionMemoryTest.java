package org.inaturalist.android;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class IdSessionMemoryTest {
    private static JSONObject popularObservation() throws Exception {
        JSONArray identifications = new JSONArray();
        for (int i = 0; i < 2000; i++) {
            identifications.put(new JSONObject().put("id", i).put("body", "An identification remark that takes up some space " + i));
        }
        return new JSONObject()
                .put("id", 42)
                .put("latitude", "37.5")
                .put("longitude", "-122.1")
                .put("observed_on", "2026-12-01")
                .put("public_positional_accuracy", 25)
                .put("taxon", new JSONObject().put("id", 47170).put("rank_level", 70))
                .put("user", new JSONObject().put("login", "observer"))
                .put("observation_photos", new JSONArray().put(new JSONObject().put("photo", new JSONObject().put("id", 7))))
                .put("non_traditional_projects", new JSONArray().put(new JSONObject()
                        .put("project_id", 9)
                        .put("project", new JSONObject().put("description", "long text"))))
                .put("identifications", identifications)
                .put("comments", new JSONArray().put(new JSONObject().put("body", "hello")))
                .put("faves", new JSONArray().put(new JSONObject().put("id", 1)));
    }

    @Test public void observationForIntentDropsTheListsThatGrow() throws Exception {
        String full = popularObservation().toString();
        JSONObject passed = new JSONObject(ObservationUtils.getObservationForIntent(full));

        assertTrue(full.length() > 100_000);
        assertTrue(passed.toString().length() < 1_000);
        assertFalse(passed.has("identifications"));
        assertFalse(passed.has("comments"));
        assertFalse(passed.has("faves"));
    }

    @Test public void observationForIntentKeepsWhatTheNextScreenReads() throws Exception {
        JSONObject passed = ObservationUtils.getObservationForIntent(popularObservation());

        assertEquals(42, passed.getInt("id"));
        assertEquals("37.5", passed.getString("latitude"));
        assertEquals("2026-12-01", passed.getString("observed_on"));
        assertEquals(25, passed.getInt("public_positional_accuracy"));
        assertEquals(47170, passed.getJSONObject("taxon").getInt("id"));
        assertEquals(7, passed.getJSONArray("observation_photos").getJSONObject(0).getJSONObject("photo").getInt("id"));
        JSONObject project = passed.getJSONArray("non_traditional_projects").getJSONObject(0);
        assertEquals(9, project.getInt("project_id"));
        assertFalse(project.has("project"));
    }

    @Test public void observationForIntentCanBeOpenedByTheNextScreen() throws Exception {
        JSONObject full = popularObservation()
                .put("project_observations", new JSONArray().put(new JSONObject().put("project_id", 5)));
        Observation opened = new Observation(new BetterJSONObject(ObservationUtils.getObservationForIntent(full)));
        assertEquals(42, opened.id.intValue());
        assertEquals(1, opened.photos.size());
        assertEquals(2, opened.projects.getJSONArray().length());

        // In a collection project only
        opened = new Observation(new BetterJSONObject(ObservationUtils.getObservationForIntent(popularObservation())));
        assertEquals(1, opened.projects.getJSONArray().length());
    }

    @Test public void observationForIntentAcceptsNothing() {
        assertNull(ObservationUtils.getObservationForIntent((String) null));
        assertNull(ObservationUtils.getObservationForIntent((JSONObject) null));
        assertNull(ObservationUtils.getObservationForIntent("not json"));
    }

    @Test public void savedStateIsOnlyDroppedForScreensThatCannotComeBack() {
        // Finished screen, swiped-away viewer page
        assertTrue(SavedStateCleaner.canDiscard(true, false, false));
        assertTrue(SavedStateCleaner.canDiscard(false, true, false));
        // Rotation, or Android destroying a background screen
        assertFalse(SavedStateCleaner.canDiscard(false, false, false));
        // Swiped-away editor page: its unsaved edits are restored when swiping back
        assertFalse(SavedStateCleaner.canDiscard(false, true, true));
        assertTrue(SavedStateCleaner.canDiscard(true, true, true));
    }
}
