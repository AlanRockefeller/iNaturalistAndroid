package org.inaturalist.android;

/** Keeps the text of a comment or identification until the server has confirmed it. */
final class UnsentText {
    private UnsentText() {}

    static String newComment(int observationId) { return "comment_on_" + observationId; }
    static String editedComment(int commentId) { return "comment_" + commentId; }
    static String editedIdentification(int identificationId) { return "identification_" + identificationId; }

    private static String key(INaturalistApp app, String about) {
        return "unsent_" + app.currentUserLogin() + "_" + about;
    }

    static void keep(INaturalistApp app, String about, String text) {
        app.getPrefs().edit().putString(key(app, about), text).apply();
    }

    static String get(INaturalistApp app, String about) {
        return app.getPrefs().getString(key(app, about), null);
    }

    static void discard(INaturalistApp app, String about) {
        app.getPrefs().edit().remove(key(app, about)).apply();
    }

    /** Leaves text alone that was written after the confirmed one was sent */
    static void sent(INaturalistApp app, String about, String text) {
        if (text != null && text.equals(get(app, about))) discard(app, about);
    }
}
