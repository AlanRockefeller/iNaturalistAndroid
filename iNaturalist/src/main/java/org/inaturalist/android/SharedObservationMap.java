package org.inaturalist.android;

import android.content.Context;
import android.view.ViewGroup;

import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailability;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.GoogleMapOptions;
import com.google.android.gms.maps.MapView;
import com.google.android.gms.maps.OnMapReadyCallback;

/**
 * The one small map that the observation pages share: it moves to the page that is on the screen.
 * Google's map library leaves threads behind for every map it creates, so with a map for each
 * page they pile up when adding identifications to hundreds of observations.
 *
 * Only call this from the main thread.
 */
class SharedObservationMap {
    // Uses the application context, so it doesn't keep a closed screen in memory
    private static MapView sMapView;
    private static GoogleMap sMap;
    private static ViewGroup sContainer;

    /** Moves the map to this container. Ready isn't called if another page takes the map first. */
    static void show(ViewGroup container, OnMapReadyCallback ready) {
        if (sMapView == null) {
            Context context = container.getContext().getApplicationContext();
            if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) != ConnectionResult.SUCCESS) return;
            sMapView = new MapView(context, new GoogleMapOptions().mapToolbarEnabled(false));
            sMapView.onCreate(null);
        }

        if (sContainer != container) {
            hide(sContainer);
            sContainer = container;
            container.addView(sMapView, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            sMapView.onStart();
            sMapView.onResume();
        }

        if (sMap != null) {
            ready.onMapReady(sMap);
            return;
        }
        sMapView.getMapAsync(map -> {
            sMap = map;
            if (sContainer == container) ready.onMapReady(map);
        });
    }

    /** Takes the map out of this container, if it's there. */
    static void hide(ViewGroup container) {
        if (container == null || sContainer != container) return;

        if (sMap != null) {
            // These refer to the page
            sMap.setOnMapClickListener(null);
            sMap.setOnMapLoadedCallback(null);
            sMap.clear();
        }
        sMapView.onPause();
        sMapView.onStop();
        container.removeView(sMapView);
        sContainer = null;
    }
}
