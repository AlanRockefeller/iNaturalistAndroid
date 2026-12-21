package org.inaturalist.android;

import org.junit.Test;
import static org.junit.Assert.*;

public class UploadBatchTest {
    @Test public void failureIsNotErasedByLaterSuccess() {
        UploadBatch batch = new UploadBatch();
        batch.failedItem();
        batch.uploadedItem();
        assertTrue(batch.failed());
        assertFalse(batch.completedUpload());
    }

    @Test public void skippedDraftCannotSignalAnotherUpload() {
        UploadBatch batch = new UploadBatch();
        assertFalse(batch.completedUpload());
        batch.uploadedItem();
        assertTrue(batch.completedUpload());
        batch.failedItem();
        assertFalse(batch.completedUpload());
    }

    @Test public void onlyResolvedFutureInstantsAreRejected() throws Exception {
        String wall = "2026-12-22T00:52:00";
        long now = java.time.Instant.parse("2026-12-21T19:07:00Z").toEpochMilli();
        CaptureTime peru = CaptureTime.resolve(wall, null, "America/Lima");
        CaptureTime nepal = CaptureTime.resolve(wall, null, "Asia/Kathmandu");
        assertTrue(UploadBatch.future(peru.stamp.getTime(), peru.zone, peru.text, now));
        assertFalse(UploadBatch.future(nepal.stamp.getTime(), nepal.zone, nepal.text, now));
        assertFalse(UploadBatch.future(null, "America/Lima", null, now));
        assertFalse(UploadBatch.future(now + 1, null, wall, now));
        assertTrue(UploadBatch.future(now + 1, null, wall + "-05:00", now));
    }
}
