package org.inaturalist.android;

import java.net.MalformedURLException;
import java.net.URL;
import java.util.Locale;

/**
 * Observations drawn over a map. Google Maps keeps a tile provider after its map is gone, so this must not be
 * an inner class of a screen: that whole screen, with its photos, would stay in memory each time it is opened.
 */
final class ObservationTileProvider extends INatTileProvider {
    private final String mLayer;
    private final String mQuery;
    private final int mMinZoom;
    private final int mMaxZoom;

    private ObservationTileProvider(INaturalistApp app, int size, String layer, String query, int minZoom, int maxZoom) {
        super(app, size, size);
        mLayer = layer;
        mQuery = query;
        mMinZoom = minZoom;
        mMaxZoom = maxZoom;
    }

    static ObservationTileProvider forTaxon(INaturalistApp app, int size, int taxonId) {
        return new ObservationTileProvider(app, size, "grid", "taxon_id=" + taxonId + "&verifiable=true", 0, Integer.MAX_VALUE);
    }

    /** Squares with the number of results, for a map that is zoomed out. */
    static ObservationTileProvider grid(INaturalistApp app, String query) {
        return new ObservationTileProvider(app, 256, "grid", query, 0, 10);
    }

    /** Separate results, for a map that is zoomed in. */
    static ObservationTileProvider points(INaturalistApp app, String query) {
        return new ObservationTileProvider(app, 256, "points", query, 11, Integer.MAX_VALUE);
    }

    @Override
    public URL getTileUrl(int x, int y, int zoom) {
        if (zoom < mMinZoom || zoom > mMaxZoom) return null;
        try {
            return new URL(String.format(Locale.ENGLISH, INaturalistService.API_HOST + "/%s/%d/%d/%d.png?%s", mLayer, zoom, x, y, mQuery));
        } catch (MalformedURLException e) {
            throw new AssertionError(e);
        }
    }
}
