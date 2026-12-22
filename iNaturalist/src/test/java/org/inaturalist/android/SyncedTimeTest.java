package org.inaturalist.android;

import org.json.JSONObject;
import org.junit.Test;

import java.sql.Timestamp;
import java.text.SimpleDateFormat;
import java.time.Instant;
import java.util.TimeZone;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/** An observation must show the same time after a sync as before it. */
public class SyncedTimeTest {
    private static final String WALL = "2026-12-20T14:00:00";
    private static final Timestamp INSTANT = at("2026-12-20T22:00:00Z");

    private static Timestamp at(String utc) {
        return new Timestamp(Instant.parse(utc).toEpochMilli());
    }

    // The API writes offsets as -08:00. Android parses that, but the Java that runs these tests needs -0800.
    private static JSONObject reply() throws Exception {
        return new JSONObject()
                .put("id", 42)
                .put("observed_on_string", WALL)
                .put("time_observed_at", "2026-12-20T14:00:00-0800")
                .put("observed_time_zone", "America/Los_Angeles")
                .put("updated_at", "2026-12-21T10:00:00-0800");
    }

    private static Observation downloaded(JSONObject json) {
        return new Observation(new BetterJSONObject(json));
    }

    private static String shown(TimeZone zone, Timestamp instant) {
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm");
        format.setTimeZone(zone);
        return format.format(instant);
    }

    @Test public void downloadedObservationKeepsItsZone() throws Exception {
        Observation observation = downloaded(reply());
        assertEquals("America/Los_Angeles", observation.time_zone);
        assertEquals(INSTANT, observation.time_observed_at);
        assertEquals("2026-12-20 14:00", shown(observation.captureClock(), observation.time_observed_at));
    }

    @Test public void dateWithoutTimeHasNoZone() throws Exception {
        JSONObject json = reply().put("observed_on_string", "2026-12-20");
        json.remove("time_observed_at");
        assertNull(downloaded(json).time_zone);
    }

    @Test public void newerServerCopyDoesNotEraseTheZone() throws Exception {
        Observation local = downloaded(reply());
        local._updated_at = new Timestamp(0);
        JSONObject json = reply();
        json.remove("observed_time_zone");
        local.merge(downloaded(json));
        assertEquals("America/Los_Angeles", local.time_zone);

        // The time itself changed: the old zone no longer applies
        json.put("time_observed_at", "2026-12-20T14:00:00+0000");
        local.merge(downloaded(json));
        assertNull(local.time_zone);
        assertEquals("2026-12-20 14:00", shown(local.captureClock(), local.time_observed_at));
    }

    @Test public void serverZoneIsNotAppliedToALocallyEditedTime() throws Exception {
        Observation local = downloaded(reply());
        local._updated_at = at("2026-12-22T00:00:00Z");
        local.time_zone = null;
        local.observed_on_string = "2026-12-20T09:30:00";
        local.merge(downloaded(reply()));
        assertNull(local.time_zone);

        // Same reading as on the server: the lost zone is restored
        local.observed_on_string = WALL;
        local.merge(downloaded(reply()));
        assertEquals("America/Los_Angeles", local.time_zone);
    }

    @Test public void serverZoneIsNotAppliedToAReadingKeptInUtc() throws Exception {
        Observation local = downloaded(reply());
        local._updated_at = at("2026-12-22T00:00:00Z");
        local.time_zone = null;
        local.time_observed_at = at("2026-12-20T14:00:00Z");
        local.merge(downloaded(reply()));
        assertNull(local.time_zone);
    }

    @Test public void unknownServerZoneIsIgnored() throws Exception {
        assertNull(downloaded(reply().put("observed_time_zone", "America/Not_On_This_Phone")).time_zone);
        assertEquals("Etc/UTC", downloaded(reply().put("observed_time_zone", "Etc/UTC")).time_zone);
    }

    @Test public void correctingATimeKeepsACameraOffsetThatDiffersFromThePlace() throws Exception {
        // Camera left on standard time in Sydney's summer
        String text = "2026-12-12 21:10:03+10:00";
        Timestamp instant = at("2026-12-12T11:10:03Z");
        String kept = CaptureTime.keptOffset(text, "Australia/Sydney", instant);
        assertEquals("+10:00", kept);
        assertEquals(at("2026-12-12T11:15:03Z"), CaptureTime.resolve("2026-12-12T21:15:03", kept, "Australia/Sydney").stamp);

        // The camera agrees with the place, so a winter date gets the winter offset
        text = "2026-12-12 21:10:03+11:00";
        kept = CaptureTime.keptOffset(text, "Australia/Sydney", at("2026-12-12T10:10:03Z"));
        assertNull(kept);
        assertEquals(at("2026-07-12T11:10:03Z"), CaptureTime.resolve("2026-07-12T21:10:03", kept, "Australia/Sydney").stamp);
        assertEquals("+11:00", CaptureTime.keptOffset(text, null, instant));
    }

    @Test public void lostZoneIsRecoveredFromTheInstant() {
        assertEquals("2026-12-20 14:00", shown(CaptureTime.clock(WALL, null, INSTANT), INSTANT));
        Timestamp nepal = at("2026-12-20T08:15:00Z");
        assertEquals("2026-12-20 14:00", shown(CaptureTime.clock(WALL, null, nepal), nepal));
        // Correcting such a time keeps the offset
        assertEquals("-08:00", CaptureTime.recoveredOffset(WALL, INSTANT));
        assertEquals("+05:45", CaptureTime.recoveredOffset(WALL, nepal));
        // Readings without a known zone are kept in UTC
        Timestamp unzoned = at("2026-12-20T14:00:00Z");
        assertEquals("2026-12-20 14:00", shown(CaptureTime.clock(WALL, null, unzoned), unzoned));
        assertNull(CaptureTime.recoveredOffset(WALL, unzoned));
        assertNull(CaptureTime.recoveredOffset("2026-12-20 14:00:00", INSTANT));
    }
}
