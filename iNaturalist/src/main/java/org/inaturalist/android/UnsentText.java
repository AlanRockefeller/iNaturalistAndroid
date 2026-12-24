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

    static synchronized void keep(Context context, String about, String text) {
        prefs(context).edit().putString(about, text).apply();
    }

    static String get(Context context, String about) {
        return prefs(context).getString(about, null);
    }

    static synchronized void discard(Context context, String about) {
        prefs(context).edit().remove(about).apply();
    }

    /** Leaves text alone that was written after the confirmed one was sent */
    static synchronized void sent(Context context, String about, String text) {
        if (text != null && text.equals(get(context, about))) discard(context, about);
    }

    static synchronized void discardAll(Context context) {
        prefs(context).edit().clear().commit();
    }
}
