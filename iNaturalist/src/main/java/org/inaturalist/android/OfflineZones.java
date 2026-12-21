package org.inaturalist.android;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;

final class OfflineZones {
    private static ZoneIndex index;

    static synchronized String lookup(Context context, Double latitude, Double longitude) {
        if (latitude == null || longitude == null) return null;
        try {
            if (index == null) {
                try (AssetFileDescriptor asset = context.getAssets().openFd("zones.tzb");
                     FileInputStream stream = asset.createInputStream()) {
                    index = new ZoneIndex(stream.getChannel().map(FileChannel.MapMode.READ_ONLY,
                            asset.getStartOffset(), asset.getLength()));
                }
            }
            return index.lookup(latitude, longitude);
        } catch (IOException | RuntimeException unavailable) {
            return null;
        }
    }
}
