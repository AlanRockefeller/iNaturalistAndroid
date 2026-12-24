package org.inaturalist.android;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Keeps the text of a comment or identification until the server has confirmed it, or the user signs out. */
final class UnsentText {
    /** Text of new comments that wait for a reply, by token. Unlike an edit, a second one doesn't replace the first. */
    private static final Map<String, String> sSending = new HashMap<>();

    /** Token of the last edit that was sent, for each key */
    private static final Map<String, String> sEdits = new HashMap<>();

    /** Observation IDs, once for each comment whose reply the screen waits for */
    private static final List<Integer> sToAnswer = new ArrayList<>();

    private UnsentText() {}

    private static String newComments(int observationId) { return "comments_on_" + observationId; }
    static String editedComment(int commentId) { return "comment_" + commentId; }
    static String editedIdentification(int identificationId) { return "identification_" + identificationId; }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("unsent_text", Context.MODE_PRIVATE);
    }

    /** Another account must not see it. Not every change of account signs out first. */
    private static String key(Context context, String about) {
        return ((INaturalistApp) context.getApplicationContext()).currentUserLogin() + "_" + about;
    }

    private static String newToken(String key) {
        return key + "\n" + UUID.randomUUID();
    }

    private static String key(String token) {
        return token.substring(0, token.lastIndexOf('\n'));
    }

    /** @return token for sent */
    static synchronized String keep(Context context, String about, String text) {
        String key = key(context, about), token = newToken(key);
        prefs(context).edit().putString(key, text).apply();
        sEdits.put(key, token);
        return token;
    }

    static String get(Context context, String about) {
        return prefs(context).getString(key(context, about), null);
    }

    static synchronized void discard(Context context, String about) {
        prefs(context).edit().remove(key(context, about)).apply();
    }

    /** Leaves text alone that was sent after the confirmed one */
    static synchronized void sent(Context context, String token) {
        if (token == null) return;
        String key = key(token);
        if (!token.equals(sEdits.get(key))) return;
        sEdits.remove(key);
        prefs(context).edit().remove(key).apply();
    }

    private static List<String> comments(Context context, String key) {
        List<String> comments = new ArrayList<>();
        try {
            JSONArray saved = new JSONArray(prefs(context).getString(key, "[]"));
            for (int i = 0; i < saved.length(); i++) comments.add(saved.getString(i));
        } catch (JSONException e) {
            comments.clear();
        }
        return comments;
    }

    private static void saveComments(Context context, String key, List<String> comments) {
        if (comments.isEmpty()) prefs(context).edit().remove(key).apply();
        else prefs(context).edit().putString(key, new JSONArray(comments).toString()).apply();
    }

    private static List<String> notSending(String key, List<String> comments) {
        List<String> sending = new ArrayList<>(), rest = new ArrayList<>();
        for (Map.Entry<String, String> comment : sSending.entrySet()) {
            if (key(comment.getKey()).equals(key)) sending.add(comment.getValue());
        }
        for (String comment : comments) {
            if (!sending.remove(comment)) rest.add(comment);
        }
        return rest;
    }

    /** @return a comment that may not have been sent, or null */
    static synchronized String unsentComment(Context context, int observationId) {
        String key = key(context, newComments(observationId));
        List<String> unsent = notSending(key, comments(context, key));
        return unsent.isEmpty() ? null : unsent.get(0);
    }

    /**
     * @param unsent what unsentComment returned when the user started to write
     * @return token for commentDone. Another account may be signed in by then.
     */
    static synchronized String sendComment(Context context, int observationId, String unsent, String text) {
        discardComment(context, observationId, unsent);
        String key = key(context, newComments(observationId));
        List<String> comments = comments(context, key);
        comments.add(text);
        String token = newToken(key);
        sSending.put(token, text);
        sToAnswer.add(observationId);
        saveComments(context, key, comments);
        return token;
    }

    static synchronized void discardComment(Context context, int observationId, String unsent) {
        String key = key(context, newComments(observationId));
        List<String> comments = comments(context, key);
        if (unsent == null || !notSending(key, comments).contains(unsent)) return;
        comments.remove(unsent);
        saveComments(context, key, comments);
    }

    static synchronized void commentDone(Context context, String token, boolean sent) {
        String text = sSending.remove(token);
        // Signed out since then, or not sent from the screen
        if (text == null || !sent) return;
        String key = key(token);
        List<String> comments = comments(context, key);
        if (comments.remove(text)) saveComments(context, key, comments);
    }

    static synchronized void commentAnswered(int observationId) {
        sToAnswer.remove(Integer.valueOf(observationId));
    }

    static synchronized int commentsToAnswer(int observationId) {
        return Collections.frequency(sToAnswer, observationId);
    }

    static synchronized void discardAll(Context context) {
        prefs(context).edit().clear().commit();
        sSending.clear();
        sEdits.clear();
    }
}
