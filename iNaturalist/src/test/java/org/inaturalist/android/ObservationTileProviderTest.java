package org.inaturalist.android;

import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ObservationTileProviderTest {
    private static final String HOST = INaturalistService.API_HOST;

    @Test public void tilesAreForTheChosenObservations() {
        assertEquals(HOST + "/grid/3/1/2.png?taxon_id=47170&verifiable=true",
                ObservationTileProvider.forTaxon(null, 512, 47170).getTileUrl(1, 2, 3).toString());
        assertEquals(HOST + "/grid/10/1/2.png?&place_id=14",
                ObservationTileProvider.grid(null, "&place_id=14").getTileUrl(1, 2, 10).toString());
        assertEquals(HOST + "/points/11/1/2.png?&place_id=14",
                ObservationTileProvider.points(null, "&place_id=14").getTileUrl(1, 2, 11).toString());
    }

    @Test public void onlyOneLayerIsShownAtAZoomLevel() {
        assertNull(ObservationTileProvider.grid(null, "").getTileUrl(1, 2, 11));
        assertNull(ObservationTileProvider.points(null, "").getTileUrl(1, 2, 10));
    }

    /** Google Maps keeps the provider, so everything it refers to stays in memory. */
    @Test public void nothingRefersToAScreen() {
        for (Class<?> type = ObservationTileProvider.class; type != Object.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) continue;
                Class<?> held = field.getType();
                assertTrue(field.toString(), held.isPrimitive() || held == String.class || held == INaturalistApp.class);
            }
        }
    }
}
