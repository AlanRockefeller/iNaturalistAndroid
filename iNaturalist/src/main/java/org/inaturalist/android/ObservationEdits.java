package org.inaturalist.android;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.os.Bundle;

import org.json.JSONException;
import org.json.JSONObject;

import java.sql.Timestamp;
import java.util.Iterator;

/**
 * Remembers how an observation looked before it was edited here, until the edit is uploaded. By comparing with that,
 * a download can tell what the user changed (kept) from what is only outdated (taken from the server).
 */
final class ObservationEdits {
    static final String[] PLACE = {Observation.LATITUDE, Observation.LONGITUDE, Observation.PRIVATE_LATITUDE, Observation.PRIVATE_LONGITUDE,
            Observation.POSITIONAL_ACCURACY, Observation.PRIVATE_POSITIONAL_ACCURACY, Observation.PLACE_GUESS, Observation.PRIVATE_PLACE_GUESS};
    static final String[] TIME = {Observation.OBSERVED_ON, Observation.OBSERVED_ON_STRING, Observation.TIME_OBSERVED_AT, Observation.TIME_ZONE};
    static final String[] TAXON = {Observation.TAXON_ID, Observation.SPECIES_GUESS};

    private static final String TABLE_NAME = "observation_edits";

    private ObservationEdits() {}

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

    /* Stored in the database, so that an observation and its copy are saved together or not at all */

    /** @return whether it didn't exist yet */
    static boolean createTable(SQLiteDatabase db) {
        try (Cursor c = db.query("sqlite_master", new String[]{"name"}, "type = 'table' AND name = ?", new String[]{TABLE_NAME}, null, null, null)) {
            if (c.moveToFirst()) return false;
        }
        db.execSQL("CREATE TABLE " + TABLE_NAME + " (_id INTEGER PRIMARY KEY, fields TEXT)");
        return true;
    }

    static void save(SQLiteDatabase db, String id, String fields) {
        ContentValues cv = new ContentValues();
        cv.put("_id", id);
        cv.put("fields", fields);
        db.insertWithOnConflict(TABLE_NAME, null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }

    static String load(SQLiteDatabase db, String id) {
        try (Cursor c = db.query(TABLE_NAME, new String[]{"fields"}, "_id = ?", new String[]{id}, null, null, null)) {
            return c.moveToFirst() ? c.getString(0) : null;
        }
    }

    /** @return null for an edit made before the app kept track of this */
    static JSONObject load(Context context, int id) {
        Bundle result = context.getContentResolver().call(Observation.CONTENT_URI, ObservationProvider.GET_BEFORE_EDIT, String.valueOf(id), null);
        String fields = result == null ? null : result.getString(ObservationProvider.BEFORE_EDIT);
        try {
            return fields == null ? null : new JSONObject(fields);
        } catch (JSONException e) {
            return null;
        }
    }

    /** @return whether another species was chosen here, and is still to be uploaded */
    static boolean isTaxonEdited(Context context, Uri observation) {
        // A download must not change both in between
        synchronized (ObservationEdits.class) {
            try (Cursor c = context.getContentResolver().query(observation, Observation.PROJECTION, null, null, null)) {
                if (c == null || !c.moveToFirst()) return false;
                Observation saved = new Observation(c);
                JSONObject before = saved.hasUnsyncedEdits() ? load(context, saved._id) : null;
                return before != null && differ(before, fields(saved), TAXON);
            }
        }
    }

    static void clear(SQLiteDatabase db, String id) {
        db.delete(TABLE_NAME, "_id = ?", new String[]{id});
    }

    static void clearDeleted(SQLiteDatabase db) {
        db.delete(TABLE_NAME, "_id NOT IN (SELECT _id FROM " + Observation.TABLE_NAME + ")", null);
    }

    /** A species or license that came from the server was saved in a row that is waiting to upload. It is not an edit. */
    static void takeServerValues(SQLiteDatabase db, String id, ContentValues values) {
        boolean taxon = values.containsKey(Observation.TAXON_ID), license = values.containsKey(Observation.LICENSE);
        if (!taxon && !license) return;
        String saved = load(db, id);
        if (saved == null) return;
        try {
            JSONObject fields = new JSONObject(saved);
            if (taxon) {
                fields.put(Observation.TAXON_ID, text(values.get(Observation.TAXON_ID)));
                fields.put(Observation.SPECIES_GUESS, text(values.get(Observation.SPECIES_GUESS)));
            }
            if (license) fields.put(Observation.LICENSE, text(values.get(Observation.LICENSE)));
            save(db, id, fields.toString());
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }
}
