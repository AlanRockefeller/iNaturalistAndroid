package org.inaturalist.android;

import static org.junit.Assert.*;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Calendar;
import java.util.TimeZone;
import org.junit.Test;

public class TravelClockTest {
    private static final String NEPAL = "Asia/Kathmandu";
    private static final String PERU = "America/Lima";
    private final Timestamp capture = new Timestamp(Instant.parse("2026-12-21T19:07:37.123Z").toEpochMilli());

    @Test public void unchangedPickerPreservesInstantAcrossMidnight() {
        CaptureTime nepal = CaptureTime.atInstant(capture, NEPAL);
        Calendar shown = Calendar.getInstance(TimeZone.getTimeZone(nepal.zone));
        shown.setTime(nepal.stamp);
        assertEquals("2026-12-22T00:52:37", nepal.text);
        assertTrue(CaptureTime.sameMinute(shown, 0, 52));
        assertTrue(CaptureTime.sameDay(shown, 2026, Calendar.DECEMBER, 22));
        assertFalse(CaptureTime.sameMinute(shown, 0, 51));
        assertFalse(CaptureTime.sameDay(shown, 2026, Calendar.DECEMBER, 21));
        CaptureTime peru = CaptureTime.atInstant(nepal.stamp, PERU);
        assertEquals("2026-12-21T14:07:37", peru.text);
        assertEquals(capture.getTime(), peru.stamp.getTime());
    }

    @Test public void manualTimeOnlyMovesWhenItWouldBeInTheFuture() throws Exception {
        for (String date : new String[]{"2026-12-20", "2026-12-22"}) {
            String wall = date + "T00:51:00";
            CaptureTime previous = CaptureTime.resolve(wall, null, NEPAL);
            CaptureTime result = CaptureTime.relocateManual(wall, PERU, previous.stamp,
                    previous.zone, capture.getTime());
            assertEquals(PERU, result.zone);
            assertFalse(result.future(capture.getTime()));
            if (date.endsWith("22")) {
                assertEquals(previous.stamp, result.stamp);
                assertEquals("2026-12-21T14:06:00", result.text);
            } else {
                assertEquals(wall, result.text);
            }
        }
    }

    @Test public void validateAgainstObservationZoneAndPreserveExif() throws Exception {
        long now = capture.getTime();
        String day = "2026-12-22";
        assertTrue(CaptureTime.futureDay(day, PERU, null, now));
        assertFalse(CaptureTime.futureDay(day, NEPAL, null, now));
        assertFalse(CaptureTime.futureDay(day, null, "+05:45", now));
        assertTrue(CaptureTime.futureDay("2026-12-23", null, null, now));
        assertTrue(CaptureTime.resolve("2026-12-21T14:08:00", null, PERU).future(now));
        CaptureTime photo = CaptureTime.resolve(day + "T00:52:37", "+05:45", PERU);
        assertEquals("2026-12-22T00:52:37+05:45", photo.text);
        assertFalse(photo.future(now));
    }
}
