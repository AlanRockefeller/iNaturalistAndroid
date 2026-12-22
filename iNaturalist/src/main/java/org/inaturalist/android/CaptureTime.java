package org.inaturalist.android;

import java.sql.Timestamp;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/** An unzoned clock reading has no instant. UTC is only its reversible SQLite carrier. */
final class CaptureTime {
    static final String ISO = "yyyy-MM-dd'T'HH:mm:ss";
    final String text;
    final Timestamp stamp;
    final String zone;

    private CaptureTime(String text, Timestamp stamp, String zone) {
        this.text = text;
        this.stamp = stamp;
        this.zone = zone;
    }

    static CaptureTime atInstant(Timestamp instant, String id) {
        String zone = id == null ? "Etc/UTC" : id;
        SimpleDateFormat iso = new SimpleDateFormat(ISO, Locale.US);
        iso.setTimeZone(TimeZone.getTimeZone(zone));
        return new CaptureTime(iso.format(instant), instant, zone);
    }

    // Pickers expose only these fields. OK alone must preserve seconds, offsets and
    // the distinction between an automatic instant and an entered local reading.
    static boolean sameMinute(Calendar shown, int hour, int minute) {
        return shown.get(Calendar.HOUR_OF_DAY) == hour && shown.get(Calendar.MINUTE) == minute;
    }

    static boolean sameDay(Calendar shown, int year, int month, int day) {
        return shown.get(Calendar.YEAR) == year && shown.get(Calendar.MONTH) == month
                && shown.get(Calendar.DAY_OF_MONTH) == day;
    }

    boolean future(long now) {
        return UploadBatch.future(stamp.getTime(), zone, text, now);
    }

    static boolean futureDay(String day, String id, String explicit, long now) {
        SimpleDateFormat date = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        // If no zone is known, reject only dates that are tomorrow everywhere.
        date.setTimeZone(id == null && explicit == null ? TimeZone.getTimeZone("GMT+14:00")
                : clock(explicit, id));
        return day.compareTo(date.format(new java.util.Date(now))) > 0;
    }

    // Manual times normally follow the selected location. Don't reinterpret a
    // known past instant as a future one when crossing a date boundary.
    static CaptureTime relocateManual(String wall, String id, Timestamp previous,
                                      String previousZone, long now) throws ParseException {
        CaptureTime local = resolve(wall, null, id);
        if (local.future(now) && previousZone != null && previous.getTime() <= now) {
            return atInstant(previous, id);
        }
        return local;
    }

    static String offset(String value) {
        if (value == null || value.length() < 6) return null;
        String tail = value.substring(value.length() - 6);
        return tail.matches("[+-](?:0[0-9]|1[0-3]):[0-5][0-9]|[+-]14:00") ? tail : null;
    }

    static String iana(String name, Map<String, String> aliases) {
        if (name == null) return null;
        for (Map.Entry<String, String> entry : aliases.entrySet()) {
            if (name.equals(entry.getValue())) return entry.getKey();
        }
        return name;
    }

    static TimeZone clock(String text, String id) {
        String explicit = offset(text);
        if (explicit != null) return TimeZone.getTimeZone("GMT" + explicit);
        if (id != null) return TimeZone.getTimeZone(id);
        if (text != null && text.matches("....-..-..T..:..:..")) return TimeZone.getTimeZone("UTC");
        return TimeZone.getDefault(); // legacy display only
    }

    // As above, for a reading whose instant is known. Synced observations could lose their zone, but the
    // reading and the instant still give the offset. It is zero for unzoned readings, which are kept in UTC.
    static TimeZone clock(String text, String id, Timestamp instant) {
        if (id == null && instant != null && text != null && text.matches("....-..-..T..:..:..")) {
            try {
                SimpleDateFormat utc = new SimpleDateFormat(ISO, Locale.US);
                utc.setTimeZone(TimeZone.getTimeZone("UTC"));
                long minutes = Math.round((utc.parse(text).getTime() - instant.getTime()) / 60000.0);
                if (minutes != 0 && minutes % 15 == 0 && Math.abs(minutes) <= 14 * 60) {
                    return TimeZone.getTimeZone(String.format(Locale.US, "GMT%s%02d:%02d",
                            minutes < 0 ? "-" : "+", Math.abs(minutes) / 60, Math.abs(minutes) % 60));
                }
            } catch (ParseException ignored) { /* Use the general rule. */ }
        }
        return clock(text, id);
    }

    // Java silently replaces a name that this phone doesn't know with GMT.
    static boolean known(String id) {
        return id != null && ("GMT".equals(id) || !"GMT".equals(TimeZone.getTimeZone(id).getID()));
    }

    // The offset to keep when the user corrects a reading. A camera clock can disagree with the zone of
    // the place, and the corrected reading is still by that clock. If they agree, the zone decides, since
    // another date can have a different DST offset.
    static String keptOffset(String text, String id, Timestamp instant) {
        String explicit = offset(text);
        if (explicit == null || id == null) return explicit;
        if (instant == null) return null;
        int camera = TimeZone.getTimeZone("GMT" + explicit).getOffset(instant.getTime());
        return camera == TimeZone.getTimeZone(id).getOffset(instant.getTime()) ? null : explicit;
    }

    // The offset of a reading that lost its zone, or null if it has one or never had a zone.
    static String recoveredOffset(String text, Timestamp instant) {
        if (instant == null || offset(text) != null) return null;
        String id = clock(text, null, instant).getID();
        return id.startsWith("GMT") ? offset(id) : null;
    }

    static CaptureTime resolve(String wall, String explicit, String id) throws ParseException {
        if (!wall.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}"))
            throw new ParseException("Invalid capture date", 0);
        explicit = offset(explicit);
        TimeZone region = id == null ? null : TimeZone.getTimeZone(id);
        if (region != null && "GMT".equals(region.getID()) && !"GMT".equals(id)) {
            region = null;
            id = null;
        }
        SimpleDateFormat parser = new SimpleDateFormat(ISO, Locale.US);
        parser.setLenient(false);
        parser.setTimeZone(clock(wall + (explicit == null ? "" : explicit), id));
        Timestamp instant;
        try {
            instant = new Timestamp(parser.parse(wall).getTime());
        } catch (ParseException gap) {
            if (id == null || explicit != null) throw gap;
            return resolve(wall, null, null); // nonexistent local time
        }
        if (explicit != null && region != null
                && region.getOffset(instant.getTime()) != parser.getTimeZone().getOffset(instant.getTime())) {
            id = null;
        }
        return new CaptureTime(wall + (explicit == null ? "" : explicit), instant, id);
    }
}
