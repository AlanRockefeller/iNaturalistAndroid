package org.inaturalist.android;

import android.database.Cursor;

import org.junit.Test;

import java.lang.reflect.Proxy;
import java.sql.Timestamp;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** What is saved on the phone must be matched to the right observation and photo. */
public class SavedObservationTest {
    private static ObservationPhoto photo(Integer id, String uuid) {
        ObservationPhoto photo = new ObservationPhoto();
        photo.id = id;
        photo.uuid = uuid;
        return photo;
    }

    /** One column of row values. Null is an empty field. */
    private static Cursor column(Long... rows) {
        int[] position = {-1};
        return (Cursor) Proxy.newProxyInstance(Cursor.class.getClassLoader(), new Class[]{Cursor.class}, (proxy, method, args) -> {
            switch (method.getName()) {
                case "getColumnIndexOrThrow": return 0;
                case "moveToFirst": position[0] = 0; return rows.length > 0;
                case "moveToNext": return ++position[0] < rows.length;
                case "isNull": return rows[position[0]] == null;
                case "getLong": return rows[position[0]] == null ? 0L : rows[position[0]];
                case "getPosition": return position[0];
                default: throw new UnsupportedOperationException(method.getName());
            }
        });
    }

    @Test public void missingObservationIsNotReplacedByTheLastOne() {
        assertEquals(1, ObservationUtils.findRow(column(7L, 8L, 9L), "_id", 8));
        assertEquals(-1, ObservationUtils.findRow(column(7L, 8L, 9L), "_id", 400_802_948));
        assertEquals(-1, ObservationUtils.findRow(column(), "_id", 8));
        // Not uploaded yet, so it has no server ID
        assertEquals(1, ObservationUtils.findRow(column(null, 0L), "id", 0));
    }

    @Test public void photoWithALostUploadReplyIsRecognized() {
        ObservationPhoto unsent = photo(null, "AB-1");
        assertTrue(unsent.isSameAs(photo(50, "ab-1")));
        assertFalse(unsent.isSameAs(photo(51, "ab-2")));
        assertFalse(photo(null, null).isSameAs(photo(50, null)));
        // Both known: the ID decides
        assertFalse(photo(49, "ab-1").isSameAs(photo(50, "ab-1")));
        assertTrue(photo(50, null).isSameAs(photo(50, "ab-1")));
    }

    @Test public void onlyCopiesOfTheSamePhotoAreFound() {
        ObservationPhoto downloaded = photo(50, "ab-1");
        ObservationPhoto original = photo(50, "ab-1");
        original.photo_filename = "/photos/1.jpg";
        ObservationPhoto other = photo(51, "ab-2");
        List<ObservationPhoto> rows = Arrays.asList(downloaded, other, original);

        List<ObservationPhoto> copies = ObservationPhoto.findCopies(rows, photo(50, "ab-1"));
        assertEquals(2, copies.size());
        assertSame(original, copies.get(0));
        assertSame(downloaded, copies.get(1));
        assertEquals(Collections.emptyList(), ObservationPhoto.findCopies(rows, photo(52, "ab-3")));
    }

    @Test public void positionChosenAfterALostReplyIsStillUploaded() {
        ObservationPhoto remote = photo(50, "ab-1");
        remote.position = 1;

        ObservationPhoto moved = photo(null, "ab-1");
        moved.position = 0;
        assertTrue(moved.mergeFromServer(remote));
        assertEquals(Integer.valueOf(50), moved.id);
        assertEquals(Integer.valueOf(0), moved.position);

        ObservationPhoto unmoved = photo(null, "ab-1");
        unmoved.position = 1;
        assertFalse(unmoved.mergeFromServer(remote));

        // Already known by its ID: the server's position counts, as before
        ObservationPhoto known = photo(50, "ab-1");
        known.position = 0;
        assertFalse(known.mergeFromServer(remote));
        assertEquals(Integer.valueOf(1), known.position);
    }

    private static ObservationPhoto waiting(int position, String license) {
        ObservationPhoto photo = photo(50, "ab-1");
        photo.position = position;
        photo.license = license;
        photo._synced_at = new Timestamp(1000);
        photo._updated_at = new Timestamp(1001);
        return photo;
    }

    @Test public void changesStillToBeUploadedSurviveAnotherDownload() {
        ObservationPhoto remote = photo(50, "ab-1");
        remote.position = 1;
        remote.license = "cc-by";

        ObservationPhoto changed = waiting(0, "cc0");
        assertTrue(changed.mergeFromServer(remote));
        assertEquals(Integer.valueOf(0), changed.position);
        assertEquals("cc0", changed.license);

        ObservationPhoto uploaded = waiting(0, "cc0");
        uploaded._updated_at = uploaded._synced_at;
        assertFalse(uploaded.mergeFromServer(remote));
        assertEquals(Integer.valueOf(1), uploaded.position);
        assertEquals("cc-by", uploaded.license);
    }

    @Test public void theCopyThatStaysTakesOverAWaitingChange() {
        ObservationPhoto remote = photo(50, "ab-1");
        remote.position = 1;
        ObservationPhoto kept = photo(50, "ab-1");
        kept.position = 1;

        assertTrue(ObservationPhoto.mergeCopiesFromServer(Arrays.asList(kept, waiting(0, "cc0")), remote));
        assertEquals(Integer.valueOf(0), kept.position);
        assertEquals("cc0", kept.license);

        ObservationPhoto deleted = waiting(0, "cc0");
        deleted.is_deleted = true;
        kept.position = 1;
        assertFalse(ObservationPhoto.mergeCopiesFromServer(Arrays.asList(kept, deleted), remote));
        assertEquals(Integer.valueOf(1), kept.position);
    }

    @Test public void aCopyTheUserDeletedIsNotTheOneToKeep() {
        ObservationPhoto deleted = photo(50, "ab-1");
        deleted.photo_filename = "/photos/1.jpg";
        deleted.is_deleted = true;
        ObservationPhoto visible = photo(50, "ab-1");
        assertSame(visible, ObservationPhoto.findCopies(Arrays.asList(deleted, visible), photo(50, "ab-1")).get(0));
    }
}
