package org.inaturalist.android;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.Set;

/**
 * Remembers how an observation looked before it was edited here, until the edit is uploaded. By comparing with that,
 * a download can tell what the user changed (kept) from what is only outdated (taken from the server).
 */
final class ObservationEdits {
    static final String[] PLACE = {Observation.LATITUDE, Observation.LONGITUDE, Observation.PRIVATE_LATITUDE, Observation.PRIVATE_LONGITUDE,
            Observation.POSITIONAL_ACCURACY, Observation.PRIVATE_POSITIONAL_ACCURACY, Observation.PLACE_GUESS, Observation.PRIVATE_PLACE_GUESS};
    static final String[] TIME = {Observation.OBSERVED_ON, Observation.OBSERVED_ON_STRING, Observation.TIME_OBSERVED_AT, Observation.TIME_ZONE};
    static final String[] TAXON = {Observation.TAXON_ID, Observation.SPECIES_GUESS};

    private static final String NEXT = "next", NEXT_VERSION = "next_version";

    private ObservationEdits() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("observations_before_edit", Context.MODE_PRIVATE);
    }

    /** Everything the user can edit. Values that mean the same are stored the same way. */
    static JSONObject fields(Observation o) {
        JSONObject fields = new JSONObject();
        try {
            fields.put(Observation.DESCRIPTION, text(o.description));
            fields.put(Observation.GEOPRIVACY, "open".equals(o.geoprivacy) ? "" : text(o.geoprivacy));
            fields.put(Observation.ID_PLEASE, text(o.id_please));
            fields.put(Observation.CAPTIVE, text(o.captive));
            fields.put(Observation.LICENSE, text(o.license));
            fields.put(Observation.LATITUDE, text(o.latitude));
            fields.put(Observation.LONGITUDE, text(o.longitude));
            fields.put(Observation.PRIVATE_LATITUDE, text(o.private_latitude));
            fields.put(Observation.PRIVATE_LONGITUDE, text(o.private_longitude));
            fields.put(Observation.POSITIONAL_ACCURACY, text(o.positional_accuracy));
            fields.put(Observation.PRIVATE_POSITIONAL_ACCURACY, text(o.private_positional_accuracy));
            fields.put(Observation.PLACE_GUESS, text(o.place_guess));
            fields.put(Observation.PRIVATE_PLACE_GUESS, text(o.private_place_guess));
            fields.put(Observation.OBSERVED_ON, text(o.observed_on));
            fields.put(Observation.OBSERVED_ON_STRING, text(o.observed_on_string));
            fields.put(Observation.TIME_OBSERVED_AT, text(o.time_observed_at));
            fields.put(Observation.TIME_ZONE, text(o.time_zone));
            fields.put(Observation.TAXON_ID, text(o.taxon_id));
            fields.put(Observation.SPECIES_GUESS, text(o.species_guess));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        return fields;
    }

    private static String text(Object value) {
        if (value == null || Boolean.FALSE.equals(value)) return "";
        if (value instanceof Timestamp) return String.valueOf(((Timestamp) value).getTime());
        return String.valueOf(value);
    }

    static boolean differ(JSONObject before, JSONObject now, String... names) {
        for (String name : names) {
            if (!before.optString(name, "").equals(now.optString(name, ""))) return true;
        }
        return false;
    }

    /** @return what was uploaded, but with the values that were only downloaded since then, so that they don't count as edits */
    static JSONObject withDownloaded(JSONObject uploaded, JSONObject downloaded, JSONObject now) {
        JSONObject result = new JSONObject();
        for (Iterator<String> names = uploaded.keys(); names.hasNext(); ) {
            String name = names.next();
            copy(differ(downloaded, now, name) ? uploaded : now, result, name);
        }
        return result;
    }

    static void copy(JSONObject from, JSONObject to, String name) {
        try {
            to.put(name, from.optString(name, ""));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    static void save(Context context, int id, JSONObject fields) {
        // Before the edit itself is saved, so that they can't get out of step
        prefs(context).edit().putString(String.valueOf(id), fields.toString()).commit();
    }

    private static JSONObject read(Context context, int id) {
        try {
            return new JSONObject(prefs(context).getString(String.valueOf(id), "{}"));
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    /**
     * The observation is about to be saved with the values from this server version. As that is another file, the app can
     * be stopped in between: then the version of the saved observation tells which of the two is right.
     */
    static void saveNext(Context context, int id, JSONObject fields, Timestamp version) {
        JSONObject saved = read(context, id);
        try {
            saved.put(NEXT, fields);
            saved.put(NEXT_VERSION, version == null ? 0 : version.getTime());
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        save(context, id, saved);
    }

    static void finishNext(Context context, int id, boolean observationSaved) {
        JSONObject saved = read(context, id);
        JSONObject next = saved.optJSONObject(NEXT);
        saved.remove(NEXT);
        saved.remove(NEXT_VERSION);
        if (observationSaved && next != null) saved = next;
        if (saved.length() == 0) clear(context, String.valueOf(id)); else save(context, id, saved);
    }

    /**
     * @param version when the saved observation was last changed on the server
     * @return null for an edit made before the app kept track of this
     */
    static JSONObject load(Context context, int id, Timestamp version) {
        JSONObject saved = read(context, id);
        JSONObject next = saved.optJSONObject(NEXT);
        if (next != null && version != null && saved.optLong(NEXT_VERSION) == version.getTime()) return next;
        return saved.has(Observation.DESCRIPTION) ? saved : null;
    }

    static void clear(Context context, String id) {
        if (prefs(context).contains(id)) prefs(context).edit().remove(id).commit();
    }

    static void clearExcept(Context context, Set<String> ids) {
        for (String id : new ArrayList<>(prefs(context).getAll().keySet())) {
            if (!ids.contains(id)) clear(context, id);
        }
    }

    static void clearAll(Context context) {
        prefs(context).edit().clear().commit();
    }

    /** A species or license that came from the server was saved in a row that is waiting to upload. It is not an edit. */
    static void takeServerValues(Context context, int id, ContentValues values) {
        boolean taxon = values.containsKey(Observation.TAXON_ID), license = values.containsKey(Observation.LICENSE);
        if (!taxon && !license) return;
        JSONObject saved = read(context, id);
        if (saved.length() == 0) return;
        try {
            // Either one may be used after an interrupted save
            for (JSONObject fields : new JSONObject[]{saved, saved.optJSONObject(NEXT)}) {
                if (fields == null || !fields.has(Observation.DESCRIPTION)) continue;
                if (taxon) {
                    fields.put(Observation.TAXON_ID, text(values.get(Observation.TAXON_ID)));
                    fields.put(Observation.SPECIES_GUESS, text(values.get(Observation.SPECIES_GUESS)));
                }
                if (license) fields.put(Observation.LICENSE, text(values.get(Observation.LICENSE)));
            }
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        save(context, id, saved);
    }
}
