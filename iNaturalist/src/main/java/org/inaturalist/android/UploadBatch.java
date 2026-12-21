package org.inaturalist.android;

/** A failed item must not prevent later items from being processed or signal success. */
final class UploadBatch {
    private boolean failed;
    private boolean uploaded;

    void failedItem() { failed = true; }
    void uploadedItem() { uploaded = true; }
    boolean failed() { return failed; }
    boolean completedUpload() { return uploaded && !failed; }

    // Unzoned photo readings are stored as UTC calendar fields, not real instants.
    static boolean future(Long instant, String zone, String wall, long now) {
        return instant != null && instant > now
                && ((zone != null && !zone.isEmpty()) || CaptureTime.offset(wall) != null);
    }
}
