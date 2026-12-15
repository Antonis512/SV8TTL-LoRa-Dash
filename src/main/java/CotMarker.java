package org.overmesh.android;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.zip.Deflater;

/**
 * A map mark as a Cursor-on-Target event, so ATAK users with the Meshtastic
 * ATAK plugin see it (compatible with ATAK). The plugin reads zlib-compressed
 * CoT XML on Meshtastic port 257 (ATAK_FORWARDER). One radio packet holds at
 * most {@link #MAX_BYTES}; longer marks are not sent this way.
 * Written from the public CoT event format; no plugin code is used.
 */
final class CotMarker {
    private CotMarker() {}

    static final int PORT = 257;
    static final int MAX_BYTES = 233;
    /**
     * Index of "fire" in MeshCoreMarker.FUNCTION_NAMES. ATAK has no CoT types for the firefighting
     * set (fire, hydrants, tankers...): from here on they go as a plain frame, type in the remarks.
     */
    private static final int FIRST_INCIDENT = 13;
    private static final long YEAR = 365L * 24 * 3600 * 1000;

    /** CoT type for a symbol name from MeshCoreMarker (friendly-medical -> a-f-G-U-S-M). */
    static String type(String symbol) {
        String affiliation = MeshCoreMarker.affiliation(symbol);
        int index = java.util.Arrays.asList(MeshCoreMarker.SYMBOL_NAMES).indexOf(affiliation);
        if (index <= 0) return "b-m-p-s-m";
        String a = MeshCoreMarker.SYMBOLS[index];
        String[] dimension = {"G-U-C-I", "G-U-C-A", "G-U-C-R", "G-U-C-E", "G-U-S-M", "G-U-S-S", "G-U-U-S", "G-E-V", "A-M-H", "A-M-F", "A-M-F-Q", "S", "G-U-U-L-C"};
        int function = MeshCoreMarker.function(symbol);
        return "a-" + a + "-" + (function < 0 || function >= dimension.length ? "G" : dimension[function]);
    }

    /** The CoT uid of a shared mark: the same for every update of it. */
    static String uid(String ownId, String share) {
        return "SV8-" + ownId.replace("!", "") + "-" + share;
    }

    static String event(String uid, String symbol, double lat, double lon, String title, String note, long now, long expires) {
        StringBuilder xml = new StringBuilder();
        head(xml, uid, type(symbol), now, expires > now ? expires : now + YEAR);
        xml.append(String.format(Locale.ROOT, "<point lat=\"%.6f\" lon=\"%.6f\" hae=\"9999999\" ce=\"9999999\" le=\"9999999\"/>", lat, lon));
        xml.append("<detail><contact callsign=\"").append(escape(title)).append("\"/>");
        // ATAK has no type for fire, smoke, hydrants and the rest: the remarks start with the type instead.
        int function = MeshCoreMarker.function(symbol);
        if (function >= FIRST_INCIDENT) note = ("[" + MeshCoreMarker.FUNCTION_LABELS[function] + "] " + (note == null ? "" : note)).trim();
        if (note != null && !note.trim().isEmpty()) xml.append("<remarks>").append(escape(note.trim())).append("</remarks>");
        return xml.append("</detail></event>").toString();
    }

    /** A plain map marker in a colour (ATAK spot marker), e.g. an MECP message by its priority. */
    static String colouredEvent(String uid, int argb, double lat, double lon, String title, String note, long now, long stale) {
        StringBuilder xml = new StringBuilder();
        head(xml, uid, "b-m-p-s-m", now, stale > now ? stale : now + YEAR);
        xml.append(String.format(Locale.ROOT, "<point lat=\"%.6f\" lon=\"%.6f\" hae=\"9999999\" ce=\"9999999\" le=\"9999999\"/>", lat, lon));
        xml.append("<detail><contact callsign=\"").append(escape(title)).append("\"/><color argb=\"").append(argb).append("\"/>");
        if (note != null && !note.trim().isEmpty()) xml.append("<remarks>").append(escape(note.trim())).append("</remarks>");
        return xml.append("</detail></event>").toString();
    }

    /** Removes the mark with this uid on ATAK. */
    static String delete(String uid, long now) {
        StringBuilder xml = new StringBuilder();
        head(xml, uid + "-x", "t-x-d-d", now, now + 60000);
        xml.append("<point lat=\"0\" lon=\"0\" hae=\"9999999\" ce=\"9999999\" le=\"9999999\"/>");
        return xml.append("<detail><link uid=\"").append(escape(uid)).append("\" relation=\"none\" type=\"none\"/><__forcedelete/></detail></event>").toString();
    }

    private static void head(StringBuilder xml, String uid, String type, long now, long stale) {
        xml.append("<event version=\"2.0\" uid=\"").append(escape(uid)).append("\" type=\"").append(type)
                .append("\" how=\"h-g-i-g-o\" time=\"").append(time(now)).append("\" start=\"").append(time(now))
                .append("\" stale=\"").append(time(stale)).append("\">");
    }

    static String time(long millis) {
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return format.format(new Date(millis));
    }

    static byte[] compress(String xml) {
        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
        deflater.setInput(xml.getBytes(StandardCharsets.UTF_8));
        deflater.finish();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[512];
        while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer));
        deflater.end();
        return out.toByteArray();
    }

    private static String escape(String value) {
        return value == null ? "" : value.replaceAll("\\p{Cntrl}", " ").replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;");
    }

    /** A CoT event read from port 257: a mark, or a delete of one (deleteUid set). */
    static final class Event {
        String uid = "", type = "", title = "", note = "", deleteUid = "";
        double latitude, longitude;
        long stale;
    }

    private static final java.util.regex.Pattern EVENT = java.util.regex.Pattern.compile("<event\\b([^>]*)>(.*)</event>", java.util.regex.Pattern.DOTALL);

    /**
     * Reads zlib-compressed or plain CoT XML. Returns null for anything else
     * (multi-part transfers, encrypted or voice payloads). No XML parser is
     * used, so no external entities are ever resolved.
     */
    static Event parse(byte[] payload) {
        String xml = inflate(payload);
        if (xml == null) {
            String text = new String(payload, StandardCharsets.UTF_8).trim();
            if (!text.startsWith("<")) return null;
            xml = text;
        }
        if (xml.length() > 20000) return null;
        java.util.regex.Matcher match = EVENT.matcher(xml);
        if (!match.find()) return null;
        String head = match.group(1), body = match.group(2);
        Event event = new Event();
        event.uid = attribute(head, "uid");
        event.type = attribute(head, "type");
        try {
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT);
            format.setTimeZone(TimeZone.getTimeZone("UTC"));
            String stale = attribute(head, "stale");
            if (stale.length() >= 19) event.stale = format.parse(stale.substring(0, 19)).getTime();
        } catch (Exception ignored) {
        }
        if (event.uid.isEmpty() || event.type.isEmpty()) return null;
        if (event.type.equals("t-x-d-d")) {
            event.deleteUid = attribute(element(body, "link"), "uid");
            return event.deleteUid.isEmpty() ? null : event;
        }
        String point = element(body, "point");
        try {
            event.latitude = Double.parseDouble(attribute(point, "lat"));
            event.longitude = Double.parseDouble(attribute(point, "lon"));
        } catch (NumberFormatException error) {
            return null;
        }
        if (!MapData.valid(event.latitude, event.longitude)) return null;
        event.title = attribute(element(body, "contact"), "callsign");
        java.util.regex.Matcher remarks = java.util.regex.Pattern.compile("<remarks\\b[^>]*>(.*?)</remarks>", java.util.regex.Pattern.DOTALL).matcher(body);
        if (remarks.find()) event.note = unescape(remarks.group(1)).trim();
        if (event.title.isEmpty()) event.title = event.uid;
        return event;
    }

    /** Symbol and note of a received CoT mark: a plain frame whose remarks start with a firefighting type ([Fire], [Water tanker]...) gets that type back. */
    static String[] symbol(String type, String note) {
        String symbol = symbol(type);
        if (symbol == null || symbol.contains("-") || "mark".equals(symbol) || !type.matches("a-.-G")) return new String[]{symbol, note};
        String[] typed = MeshCoreMarker.fromWaypoint(symbol, note);
        return MeshCoreMarker.function(typed[0]) >= FIRST_INCIDENT ? typed : new String[]{symbol, note};
    }

    /** This app's symbol for a CoT type, or null when the type is not a map mark. */
    static String symbol(String type) {
        if (type.startsWith("b-m-p")) return "mark";
        if (!type.startsWith("a-") || type.length() < 5) return null;
        String affiliation;
        switch (type.charAt(2)) {
            case 'f': case 'a': affiliation = "friendly"; break;
            case 'h': case 's': case 'j': case 'k': affiliation = "hostile"; break;
            case 'n': affiliation = "neutral"; break;
            default: affiliation = "unknown";
        }
        String rest = type.substring(4);
        String[] dimension = {"G-U-C-I", "G-U-C-A", "G-U-C-R", "G-U-C-E", "G-U-S-M", "G-U-S-S", "G-U-U-S", "G-E-V", "A-M-H", "A-M-F-Q", "A-M-F", "S", "G-U-U-L-C"};
        int[] function = {0, 1, 2, 3, 4, 5, 6, 7, 8, 10, 9, 11, 12};
        for (int i = 0; i < dimension.length; i++)
            if (rest.equals(dimension[i]) || rest.startsWith(dimension[i] + "-"))
                return affiliation + "-" + MeshCoreMarker.FUNCTION_NAMES[function[i]];
        return affiliation;
    }

    private static String inflate(byte[] payload) {
        java.util.zip.Inflater inflater = new java.util.zip.Inflater();
        try {
            inflater.setInput(payload);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[1024];
            while (!inflater.finished()) {
                int n = inflater.inflate(buffer);
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) return null;
                out.write(buffer, 0, n);
                if (out.size() > 20000) return null;
            }
            return out.toString("UTF-8");
        } catch (Exception error) {
            return null;
        } finally {
            inflater.end();
        }
    }

    private static String element(String xml, String name) {
        java.util.regex.Matcher match = java.util.regex.Pattern.compile("<" + name + "\\b([^>]*)/?>").matcher(xml);
        return match.find() ? match.group(1) : "";
    }

    private static String attribute(String attributes, String name) {
        java.util.regex.Matcher match = java.util.regex.Pattern.compile("(?:^|\\s)" + name + "\\s*=\\s*(\"([^\"]*)\"|'([^']*)')").matcher(attributes);
        if (!match.find()) return "";
        return unescape(match.group(2) != null ? match.group(2) : match.group(3)).replaceAll("\\p{Cntrl}", " ").trim();
    }

    private static String unescape(String value) {
        return value.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&");
    }
}
