package org.inaturalist.android;

import android.content.Context;
import android.location.Address;
import android.location.Geocoder;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import okhttp3.Call;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/** One lifecycle-bound request stream. Only typed names go to iNaturalist. */
final class PlaceLookup {
    interface Result { void show(List<INatPlace> places, boolean done); }
    private static final ThreadPoolExecutor WORKERS = new ThreadPoolExecutor(4, 4, 30,
            TimeUnit.SECONDS, new ArrayBlockingQueue<>(8), new ThreadPoolExecutor.DiscardPolicy());
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .callTimeout(6, TimeUnit.SECONDS).followRedirects(false).build();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LruCache<String, List<INatPlace>> cache = new LruCache<>(16);
    private final List<Future<?>> jobs = new ArrayList<>();
    private Call call;
    private SuggestionBatch<INatPlace> active;

    void cancel() {
        if (active != null) active.cancel();
        main.removeCallbacksAndMessages(null);
        if (call != null) call.cancel();
        call = null;
        for (Future<?> job : jobs) job.cancel(true);
        jobs.clear();
        WORKERS.purge();
    }

    void search(Context context, String query, Result result) {
        cancel();
        main.postDelayed(() -> {
            if (isCoordinates(query)) {
                List<INatPlace> points = new ArrayList<>();
                String[] pair = query.split("\\s*,\\s*|\\s+", -1);
                if (pair.length == 2) {
                    try {
                        add(points, query, null, Double.parseDouble(pair[0]),
                                Double.parseDouble(pair[1]), 0);
                    } catch (NumberFormatException ignored) { }
                }
                result.show(points, true);
            } else if (query.length() >= 2) {
                start(context, query, null, null, result);
            } else {
                result.show(new ArrayList<>(), true);
            }
        }, 450);
    }

    void reverse(Context context, Double lat, Double lon, Result result) {
        cancel();
        if (lat == null || lon == null) {
            result.show(new ArrayList<>(), true);
            return;
        }
        start(context, null, lat, lon, result);
    }

    private void start(Context context, String query, Double lat, Double lon, Result result) {
        Locale locale = Locale.getDefault();
        String key = locale + (query == null ? ":r:" + lat + "," + lon : ":q:" + query);
        List<INatPlace> cached = cache.get(key);
        if (cached != null) {
            result.show(cached, true);
            return;
        }
        SuggestionBatch<INatPlace> batch = new SuggestionBatch<>(query == null ? 1 : 2);
        active = batch;
        main.postDelayed(() -> {
            cancel();
            result.show(batch.snapshot(), true);
        }, 7500);
        Result receive = (items, ok) -> main.post(() -> {
            if (!batch.accept(items, ok)) return;
            List<INatPlace> combined = batch.snapshot();
            if (batch.done()) {
                // Without the matches of a provider that failed, the next search should ask again
                if (batch.complete() && !combined.isEmpty()) cache.put(key, combined);
                cancel();
            }
            result.show(combined, batch.done());
        });
        jobs.add(WORKERS.submit(() -> {
            List<INatPlace> items = new ArrayList<>();
            boolean ok = false;
            try {
                if (Geocoder.isPresent()) {
                    Geocoder geo = new Geocoder(context, locale);
                    List<Address> addresses = query == null ? geo.getFromLocation(lat, lon, 8)
                            : geo.getFromLocationName(query, 6);
                    if (query == null) {
                        add(items, reverseLabel(addresses), null, lat, lon, 0);
                    } else if (addresses != null) {
                        for (Address address : addresses) {
                            if (!(address.hasLatitude() && address.hasLongitude())) continue;
                            String label = address.getAddressLine(0);
                            if (label == null) label = address.getLocality();
                            if (label == null) label = address.getFeatureName();
                            if (label == null) label = address.getAdminArea();
                            add(items, label, address.getCountryName(),
                                    address.getLatitude(), address.getLongitude(), 1000);
                        }
                    }
                }
                ok = true;
            } catch (Exception unavailable) { /* Device provider may be absent or offline. */ }
            receive.show(items, ok);
        }));
        if (query == null) return;
        HttpUrl url = new HttpUrl.Builder().scheme("https").host("api.inaturalist.org")
                .addPathSegments("v1/places/autocomplete").addQueryParameter("q", query)
                .addQueryParameter("per_page", "5").addQueryParameter("locale", locale.toString())
                .build();
        Call request = HTTP.newCall(new Request.Builder().url(url).build());
        call = request;
        jobs.add(WORKERS.submit(() -> {
            List<INatPlace> items = new ArrayList<>();
            boolean ok = false;
            try (Response response = request.execute()) {
                // Some iNaturalist areas have very complex polygons. Bound JSON allocation.
                if (response.isSuccessful() && !response.body().source().request(2 * 1024 * 1024)) {
                    JSONArray results = new JSONObject(response.body().string()).getJSONArray("results");
                    String subtitle = context.getString(R.string.area_center);
                    for (int i = 0; i < results.length(); i++) {
                        try {
                            addArea(items, results.getJSONObject(i), subtitle);
                        } catch (JSONException | NumberFormatException e) { /* Skip just this area. */ }
                    }
                }
                ok = response.isSuccessful();
            } catch (Exception unavailable) { /* Keep native matches. */ }
            receive.show(items, ok);
        }));
    }

    /** A postal code can also be two numbers, e.g. 94110-1234, but a latitude never has three digits. */
    static boolean isCoordinates(String query) {
        return query.matches("[+\\-.,0-9\\s]+") && !query.trim().matches("[0-9]{3,10}([\\s-][0-9]{2,5})?");
    }

    private static void addArea(List<INatPlace> items, JSONObject area, String subtitle) throws JSONException {
        String[] center = area.optString("location").split(",");
        if (center.length != 2) return;
        double y = Double.parseDouble(center[0]), x = Double.parseDouble(center[1]);
        JSONArray ring = area.getJSONObject("bounding_box_geojson").getJSONArray("coordinates").getJSONArray(0);
        double radius = 0;
        for (int j = 0; j < ring.length(); j++) {
            JSONArray corner = ring.getJSONArray(j);
            radius = Math.max(radius, 111700 * Math.hypot(y - corner.getDouble(1), x - corner.getDouble(0)));
        }
        add(items, area.optString("display_name"), subtitle, y, x, radius);
    }

    // A street result can still have the best town and region. Never copy its
    // house number or street line into an automatically generated observation.
    static String reverseLabel(List<Address> addresses) {
        if (addresses == null) return null;
        String best = null;
        int bestScore = 0;
        for (Address address : addresses) {
            String town = clean(address.getLocality());
            String region = clean(address.getAdminArea());
            String country = clean(address.getCountryName());
            if (country == null) country = clean(address.getCountryCode());
            String place = town;
            if (place == null) place = clean(address.getSubLocality());
            if (place == null && address.getThoroughfare() == null
                    && address.getSubThoroughfare() == null) {
                place = clean(address.getFeatureName());
                if (place != null && (place.matches("[0-9]+") || place.equals(address.getPostalCode()))) {
                    place = null;
                }
            }
            if (place == null) place = clean(address.getSubAdminArea());
            // Prefer a town over broader results. Break ties by completeness,
            // retaining provider order and keeping each result's hierarchy intact.
            int score = (town != null ? 8 : place != null ? 4 : 0)
                    + (region != null ? 2 : 0) + (country != null ? 1 : 0);
            if (score <= bestScore) continue;
            List<String> parts = new ArrayList<>(3);
            for (String part : new String[]{place, region, country}) {
                if (part == null) continue;
                boolean duplicate = false;
                for (String existing : parts) {
                    if (part.equalsIgnoreCase(existing)) duplicate = true;
                }
                if (!duplicate) parts.add(part);
            }
            best = android.text.TextUtils.join(", ", parts);
            bestScore = score;
        }
        return best;
    }

    private static String clean(String value) {
        return value == null || value.trim().isEmpty() ? null : value.trim();
    }

    private static void add(List<INatPlace> items, String title, String subtitle,
                            double lat, double lon, double radius) {
        if (title == null || title.isEmpty() || !(Math.abs(lat) <= 90 && Math.abs(lon) <= 180)) return;
        INatPlace place = new INatPlace();
        place.title = title;
        place.subtitle = subtitle;
        place.latitude = lat;
        place.longitude = lon;
        place.accuracy = radius;
        items.add(place);
    }
}
