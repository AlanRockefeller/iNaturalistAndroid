package org.inaturalist.android;

import android.database.Cursor;

/** Keep a future-dated draft local until the user corrects its observation time. */
final class DraftUpload {
    private static String key(String uuid) {
        return "future_draft_" + uuid;
    }

    static boolean held(INaturalistApp app, Cursor row) {
        if (!row.isNull(row.getColumnIndexOrThrow(Observation.ID))) return false;
        int time = row.getColumnIndexOrThrow(Observation.TIME_OBSERVED_AT);
        if (row.isNull(time)) return false;
        long instant = row.getLong(time);
        String uuid = row.getString(row.getColumnIndexOrThrow(Observation.UUID));
        if (uuid != null && app.getPrefs().getLong(key(uuid), Long.MIN_VALUE) == instant) {
            return true;
        }
        boolean future = UploadBatch.future(instant,
                row.getString(row.getColumnIndexOrThrow(Observation.TIME_ZONE)),
                row.getString(row.getColumnIndexOrThrow(Observation.OBSERVED_ON_STRING)),
                System.currentTimeMillis());
        if (future && uuid != null) app.getPrefs().edit().putLong(key(uuid), instant).apply();
        return future;
    }

    static void clear(INaturalistApp app, String uuid) {
        if (uuid != null) app.getPrefs().edit().remove(key(uuid)).apply();
    }
}
