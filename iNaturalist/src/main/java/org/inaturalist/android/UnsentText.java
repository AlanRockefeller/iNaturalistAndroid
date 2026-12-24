package org.inaturalist.android;

import android.content.Context;
import android.content.SharedPreferences;

/** Keeps the text of a comment or identification until the server has confirmed it, or the user signs out. */
final class UnsentText {
    private UnsentText() {}

    static String newComment(int observationId) { return "comment_on_" + observationId; }
    static String editedComment(int commentId) { return "comment_" + commentId; }
    static String editedIdentification(int identificationId) { return "identification_" + identificationId; }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("unsent_text", Context.MODE_PRIVATE);
    }

    /** Another account must not see it. Not every change of account signs out first. */
    private static String key(Context context, String about) {
        return ((INaturalistApp) context.getApplicationContext()).currentUserLogin() + "_" + about;
    }

    static synchronized void keep(Context context, String about, String text) {
        prefs(context).edit().putString(key(context, about), text).apply();
    }

    static String get(Context context, String about) {
        return prefs(context).getString(key(context, about), null);
    }

    static synchronized void discard(Context context, String about) {
        prefs(context).edit().remove(key(context, about)).apply();
    }

    /** Leaves text alone that was written after the confirmed one was sent */
    static synchronized void sent(Context context, String about, String text) {
        String key = key(context, about);
        if (text != null && text.equals(prefs(context).getString(key, null))) prefs(context).edit().remove(key).apply();
    }

    static synchronized void discardAll(Context context) {
        prefs(context).edit().clear().commit();
    }
}
