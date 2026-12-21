package org.inaturalist.android;

import static org.junit.Assert.*;
import java.io.FileInputStream;
import java.nio.channels.FileChannel;
import java.time.Instant;
import java.util.TimeZone;
import org.junit.Test;

public class CaptureTest {
    @Test public void geography() throws Exception {
        long start = System.nanoTime();
        try (FileChannel file = new FileInputStream("src/main/assets/zones.tzb").getChannel()) {
            ZoneIndex zones = new ZoneIndex(file.map(FileChannel.MapMode.READ_ONLY, 0, file.size()));
            assertEquals("America/Los_Angeles", zones.lookup(37.916, -122.31));
            long first = System.nanoTime();
            assertEquals("America/Los_Angeles", zones.lookup(47.606, -122.332));
            assertEquals("America/Phoenix", zones.lookup(33.448, -112.074));
            assertEquals("America/Mexico_City", zones.lookup(19.43, -99.13));
            assertEquals("America/Tijuana", zones.lookup(32.51, -117.03));
            assertEquals("America/Mexico_City", zones.lookup(17.06, -96.72));
            assertEquals("America/Lima", zones.lookup(-10.577, -75.404));
            assertEquals("America/Guayaquil", zones.lookup(-0.18, -78.47));
            assertEquals("Pacific/Galapagos", zones.lookup(-0.74, -90.31));
            assertEquals("America/Bogota", zones.lookup(4.71, -74.07));
            assertEquals("America/Costa_Rica", zones.lookup(9.93, -84.09));
            assertEquals("Pacific/Honolulu", zones.lookup(21.31, -157.86));
            assertEquals("America/St_Johns", zones.lookup(47.56, -52.71));
            assertEquals("Asia/Kathmandu", zones.lookup(27.71, 85.32));
            assertEquals("America/Phoenix", zones.lookup(35.14, -114.56));
            assertEquals("America/Los_Angeles", zones.lookup(35.14, -114.64));
            assertNull(zones.lookup(0, -140));
            assertNull(zones.lookup(Double.NaN, 10));
            assertNull(zones.lookup(91, 10));
            long warm = System.nanoTime();
            for (int i = 0; i < 10000; i++)
                assertNotNull(zones.lookup(-10.58 + i * 0.00001, -75.40));
            System.out.println("Map + first lookup ns " + (first - start)
                    + ", warm mean ns " + (System.nanoTime() - warm)/10000);
        }
    }

    @Test public void capture() throws Exception {
        TimeZone saved = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"));
            check("2021-07-01", "America/Mexico_City", "17:00");
            check("2021-01-01", "America/Mexico_City", "18:00");
            check("2023-07-01", "America/Mexico_City", "18:00");
            check("2023-07-01", "America/Tijuana", "19:00");
            check("2023-01-01", "America/Tijuana", "20:00");
            check("2023-07-01", "America/Lima", "17:00");
            check("2023-01-01", "Asia/Kathmandu", "06:15");
            check("2023-01-01", "America/St_Johns", "15:30");
            check("2023-07-01", "America/St_Johns", "14:30");
            String wall = "2024-01-02T00:15:00";
            CaptureTime t = CaptureTime.resolve(wall, "+05:45", "America/Lima");
            assertEquals(Instant.parse("2024-01-01T18:30:00Z"), t.stamp.toInstant());
            assertNull(t.zone);
            assertEquals(wall + "+05:45", t.text);
            assertEquals(wall, CaptureTime.resolve(wall, null, null).text);
            assertNull(CaptureTime.resolve(wall, null, null).zone);
            assertNull(CaptureTime.resolve("2024-03-10T02:20:00", null, "America/Los_Angeles").zone);
        } finally {
            TimeZone.setDefault(saved);
        }
    }

    private void check(String day, String zone, String utc) throws Exception {
        CaptureTime t = CaptureTime.resolve(day + "T12:00:00", null, zone);
        assertEquals(Instant.parse(day + "T" + utc + ":00Z"), t.stamp.toInstant());
    }
}
