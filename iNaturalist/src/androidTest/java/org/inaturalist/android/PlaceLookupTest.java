package org.inaturalist.android;

import android.location.Address;
import android.location.Geocoder;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

public class PlaceLookupTest {
    @Test public void streetResultProvidesTownAndRegionWithoutStreetDetails() {
        Address street = new Address(Locale.US);
        street.setAddressLine(0, "123 Example Street, El Cerrito, CA 94530");
        street.setFeatureName("123");
        street.setThoroughfare("Example Street");
        street.setLocality("El Cerrito");
        street.setAdminArea("California");
        street.setCountryName("United States");
        assertEquals("El Cerrito, California, United States",
                PlaceLookup.reverseLabel(Collections.singletonList(street)));
    }

    @Test public void preferCompleteTownAndSkipRepeatedNames() {
        Address first = new Address(Locale.US);
        first.setLocality("Bogotá");
        Address second = new Address(Locale.US);
        second.setLocality(" Bogotá ");
        second.setAdminArea("BOGOTÁ");
        second.setCountryName("Colombia");
        assertEquals("Bogotá, Colombia", PlaceLookup.reverseLabel(Arrays.asList(first, second)));
    }

    @Test public void ruralFeatureAndCountyFallback() {
        Address rural = new Address(Locale.US);
        rural.setFeatureName("Parque Nacional Yanachaga-Chemillén");
        rural.setSubAdminArea("Oxapampa");
        rural.setAdminArea("Pasco");
        rural.setCountryCode("PE");
        assertEquals("Parque Nacional Yanachaga-Chemillén, Pasco, PE",
                PlaceLookup.reverseLabel(Collections.singletonList(rural)));
        rural.setFeatureName(null);
        assertEquals("Oxapampa, Pasco, PE", PlaceLookup.reverseLabel(Collections.singletonList(rural)));
    }

    @Test public void missingDetailsDoNotProduceAnAddressOrEmptyLabel() {
        Address street = new Address(Locale.US);
        street.setThoroughfare("Example Street");
        street.setFeatureName("123 Example Street");
        assertNull(PlaceLookup.reverseLabel(Collections.singletonList(street)));
        assertNull(PlaceLookup.reverseLabel(null));
    }

    // Optional provider smoke test. No device location permission or observation is used.
    @Test public void publicElCerritoPoint() throws Exception {
        assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("liveGeocoder")));
        Geocoder geocoder = new Geocoder(
                InstrumentationRegistry.getInstrumentation().getTargetContext(), Locale.US);
        String label = PlaceLookup.reverseLabel(geocoder.getFromLocation(37.916, -122.31, 8));
        assertNotNull(label);
        assertTrue(label, label.contains("El Cerrito"));
        assertTrue(label, label.contains("California") || label.contains(", CA"));
        assertTrue(label, label.contains("United States") || label.contains(", US"));
    }
}
