package org.inaturalist.android;

import java.sql.Timestamp;
import java.text.ParseException;
import java.text.SimpleDateFormat;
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
