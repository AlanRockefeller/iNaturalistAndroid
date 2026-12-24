package org.inaturalist.android;

import org.json.JSONObject;
import org.junit.Test;

import java.sql.Timestamp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** An edit that still has to be uploaded must survive a newer copy from the server. */
public class UnsyncedEditTest {
    private static Observation synced() {
        Observation o = new Observation();
        o.id = 7;
        o.description = "old notes";
        o.latitude = 1.1;
        o.longitude = 2.2;
        o.place_guess = "Old place";
        o.observed_on_string = "2026-12-01T10:00:00-08:00";
        o.time_observed_at = new Timestamp(1000);
        o.time_zone = "America/Los_Angeles";
        o.taxon_id = 10;
        o.species_guess = "Fungi";
        o.captive = false;
        o.updated_at = new Timestamp(1000);
        return o;
    }

    @Test public void someoneElsesIdentificationDoesNotUndoAnEdit() {
        Observation local = synced();
        JSONObject before = ObservationEdits.fields(local);
        local.description = "new notes";
        local.captive = true;

        Observation server = synced();
        server.taxon_id = 20;
        server.species_guess = "Amanita";
        server.identifications_count = 2;
        server.updated_at = new Timestamp(5000);
        local.mergeKeepingEdits(before, server);

        assertEquals("new notes", local.description);
        assertTrue(local.captive);
        // Not edited here. Uploading the old species would add an identification.
        assertEquals(Integer.valueOf(20), local.taxon_id);
        assertEquals("Amanita", local.species_guess);
        assertEquals(Integer.valueOf(2), local.identifications_count);
        assertEquals(new Timestamp(5000), local.updated_at);
    }

    @Test public void clearedFieldsStayClearedAndWebsiteEditsArrive() {
        Observation local = synced();
        JSONObject before = ObservationEdits.fields(local);
        local.latitude = null;
        local.longitude = null;
        local.place_guess = null;

        Observation server = synced();
        server.description = "website notes";
        local.mergeKeepingEdits(before, server);

        assertNull(local.latitude);
        assertNull(local.longitude);
        assertNull(local.place_guess);
        assertEquals("website notes", local.description);
    }

    @Test public void placeIsKeptOrReplacedAsAWhole() {
        Observation local = synced();
        JSONObject before = ObservationEdits.fields(local);
        local.latitude = 9.0;
        Observation server = synced();
        server.latitude = 5.0;
        server.longitude = 6.0;
        local.mergeKeepingEdits(before, server);
        assertEquals(Double.valueOf(9.0), local.latitude);
        assertEquals(Double.valueOf(2.2), local.longitude);
    }

    @Test public void aChosenSpeciesIsKept() {
        Observation local = synced();
        JSONObject before = ObservationEdits.fields(local);
        local.taxon_id = 30;
        local.species_guess = "Boletus";
        Observation server = synced();
        server.taxon_id = 20;
        local.mergeKeepingEdits(before, server);
        assertEquals(Integer.valueOf(30), local.taxon_id);
        assertEquals("Boletus", local.species_guess);
    }

    @Test public void editFromAnEarlierVersionKeepsAllButTheSpecies() {
        Observation local = synced();
        local.description = null;
        Observation server = synced();
        server.taxon_id = 20;
        local.mergeKeepingEdits(null, server);
        assertNull(local.description);
        assertEquals(Integer.valueOf(20), local.taxon_id);
    }

    @Test public void valuesThatMeanTheSameAreNotEdits() {
        Observation local = synced();
        JSONObject before = ObservationEdits.fields(local);
        local.captive = null;
        local.geoprivacy = "open";
        local.private_place_guess = "";
        assertFalse(ObservationEdits.differ(before, ObservationEdits.fields(local), Observation.CAPTIVE,
                Observation.GEOPRIVACY, Observation.PRIVATE_PLACE_GUESS));
    }

    @Test public void aKeptTimeZoneIsNotAnEdit() {
        Observation local = synced();
        JSONObject before = ObservationEdits.fields(local);
        local.description = "new notes";

        Observation server = synced();
        server.time_zone = null;
        before = local.mergeKeepingEdits(before, server);
        assertEquals("America/Los_Angeles", local.time_zone);

        // The time is corrected on the website
        server = synced();
        server.observed_on_string = "2026-12-02T10:00:00-08:00";
        server.time_observed_at = new Timestamp(9000);
        local.mergeKeepingEdits(before, server);
        assertEquals(new Timestamp(9000), local.time_observed_at);
        assertEquals("new notes", local.description);
    }

    @Test public void unsyncedEditsAreRecognized() {
        Observation o = synced();
        assertTrue(o.hasUnsyncedEdits());
        o._synced_at = o._updated_at = new Timestamp(1000);
        assertFalse(o.hasUnsyncedEdits());
        o._updated_at = new Timestamp(1001);
        assertTrue(o.hasUnsyncedEdits());
    }

    @Test public void fieldValueWithoutAServerTimeDoesNotReplaceAnEdit() {
        ProjectFieldValue local = new ProjectFieldValue();
        local._updated_at = new Timestamp(2000);
        ProjectFieldValue remote = new ProjectFieldValue();
        assertTrue(local.isNewerThan(remote));
        remote.updated_at = new Timestamp(1000);
        assertTrue(local.isNewerThan(remote));
        remote.updated_at = new Timestamp(3000);
        assertFalse(local.isNewerThan(remote));
    }
}
