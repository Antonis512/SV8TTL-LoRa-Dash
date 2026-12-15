package org.overmesh.android;

import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * MeshCore Open point-of-interest marker carried in a text message:
 * {@code m:<lat>,<lon>|<title>|poi}. This app may add {@code |<symbol>|<text>}
 * after {@code poi}: MeshCore Open reads everything after the second bar as
 * flags, so it still shows the pin and title.
 */
final class MeshCoreMarker {
    private static final String NUMBER = "(-?[0-9]{1,3}(?:\\.[0-9]+)?)";
    private static final Pattern MARKER = Pattern.compile("m:" + NUMBER + "," + NUMBER
            + "\\|([^|\\p{Cntrl}]{1,100})\\|poi(?:\\|([a-z0-9]{0,8})\\|([^|\\p{Cntrl}]{0,200})(?:\\|([0-9a-z]{3})(?:\\|([0-9a-z]{1,7}))?)?)?");
    private static final Pattern DELETE = Pattern.compile("mx:([0-9a-z]{3})");
    /** Symbol codes on the wire and their names in map items. */
    static final String[] SYMBOLS = {"", "f", "h", "n", "u"};
    static final String[] SYMBOL_NAMES = {"mark", "friendly", "hostile", "neutral", "unknown"};
    /**
     * What a symbol stands for, after the affiliation: code {@code fmd} is
     * symbol {@code friendly-medical}. Same types as MARK_FUNCTIONS in map-marks.js (which has its own display order).
     * New types go at the end: CotMarker counts on these positions. From "fire" on, the
     * firefighting set (fire and incidents, water, vehicles, places).
     */
    static final String[] FUNCTIONS = {"in", "ar", "rc", "en", "md", "sp", "sg", "ve", "he", "ac", "uv", "bt", "lc", "fi", "wf", "sm",
            "hs", "fo", "wp", "hy", "wt", "tk", "fe", "fc", "sa", "ev", "cp", "am"};
    static final String[] FUNCTION_NAMES = {"infantry", "armour", "recon", "engineer", "medical", "supply", "signal", "vehicle", "helicopter", "aircraft", "drone", "boat", "police", "fire", "wildfire", "smoke",
            "hotspot", "origin", "waterpoint", "hydrant", "watertank", "tanker", "engine", "firecrew", "staging", "evacuation", "command", "ambulance"};
    static final String[] FUNCTION_LABELS = {"Infantry", "Armour", "Reconnaissance", "Engineer", "Medical", "Supply", "Signal", "Vehicle", "Helicopter", "Aircraft", "Drone", "Boat", "Police", "Fire", "Wildfire", "Smoke",
            "Hot spot", "Fire origin", "Water point", "Fire hydrant", "Water tank", "Water tanker", "Fire engine", "Fire crew", "Staging area", "Evacuation point", "Command post", "Ambulance"};
    private static final Pattern WAYPOINT_TAG = Pattern.compile("\\[([A-Za-z][A-Za-z ]{1,19})\\] ?(.*)", Pattern.DOTALL);
    final String sender, title, symbol, note, share;
    final double latitude, longitude;
    /** Expiry in milliseconds since 1970, or 0. */
    final long expires;

    private MeshCoreMarker(String sender, String title, double latitude, double longitude, String symbol, String note, String share, long expires) {
        this.share = share;
        this.expires = expires;
        this.sender = sender;
        this.title = title;
        this.latitude = latitude;
        this.longitude = longitude;
        this.symbol = symbol;
        this.note = note;
    }

    static MeshCoreMarker parse(String sender, String text, boolean channel) {
        // MeshCore includes the advertised sender name in the channel message body.
        if (channel && !MARKER.matcher(text).matches()) {
            int prefix = text.indexOf(": ");
            if (prefix <= 0) return null;
            sender = text.substring(0, prefix);
            text = text.substring(prefix + 2);
        }
        Matcher match = MARKER.matcher(text);
        if (!match.matches()) return null;
        double lat = Double.parseDouble(match.group(1)), lon = Double.parseDouble(match.group(2));
        String title = match.group(3).trim();
        if (title.isEmpty() || !MapData.valid(lat, lon)) return null;
        String code = match.group(4) == null ? "" : match.group(4);
        String note = match.group(5) == null ? "" : match.group(5).trim();
        String share = match.group(6) == null ? "" : match.group(6);
        long expires = match.group(7) == null ? 0 : Long.parseLong(match.group(7), 36) * 60000L;
        return new MeshCoreMarker(sender, title, lat, lon, symbolName(code), note, share, expires);
    }

    /** The share id in a delete message ({@code mx:<id>}), after any channel name prefix; null otherwise. */
    static String deleted(String text, boolean channel) {
        if (text == null) return null;
        Matcher match = DELETE.matcher(text);
        if (!match.matches() && channel) {
            int prefix = text.indexOf(": ");
            if (prefix > 0) match = DELETE.matcher(text.substring(prefix + 2));
        }
        return match.matches() ? match.group(1) : null;
    }

    static String deleteText(String share) {
        return "mx:" + share;
    }

    static String expiryCode(long expires) {
        return Long.toString((expires + 59999) / 60000L, 36);
    }

    static String symbolName(String code) {
        for (int i = 0; i < SYMBOLS.length; i++) if (SYMBOLS[i].equals(code)) return SYMBOL_NAMES[i];
        if (code != null && code.length() == 3) {
            String affiliation = symbolName(code.substring(0, 1));
            int function = indexOf(FUNCTIONS, code.substring(1));
            if (!affiliation.equals("mark") && function >= 0) return affiliation + "-" + FUNCTION_NAMES[function];
        }
        return "mark";
    }

    static String symbolCode(String name) {
        for (int i = 0; i < SYMBOL_NAMES.length; i++) if (SYMBOL_NAMES[i].equals(name)) return SYMBOLS[i];
        int function = function(name);
        return function < 0 ? "" : symbolCode(affiliation(name)) + FUNCTIONS[function];
    }

    /** friendly for friendly-medical. */
    static String affiliation(String symbol) {
        if (symbol == null) return "mark";
        int dash = symbol.indexOf('-');
        return dash > 0 ? symbol.substring(0, dash) : symbol;
    }

    /** Index in FUNCTIONS of a symbol's type, or -1. */
    static int function(String symbol) {
        if (symbol == null) return -1;
        int dash = symbol.indexOf('-');
        if (dash <= 0 || indexOf(SYMBOL_NAMES, symbol.substring(0, dash)) <= 0) return -1;
        return indexOf(FUNCTION_NAMES, symbol.substring(dash + 1));
    }

    /** Meshtastic waypoints carry the affiliation as an icon; the type goes first in the description. */
    static String waypointDescription(String symbol, String note) {
        int function = function(symbol);
        String text = note == null ? "" : note;
        return function < 0 ? text : ("[" + FUNCTION_LABELS[function] + "] " + text).trim();
    }

    /** {symbol, note} from a waypoint's icon symbol and description (see waypointDescription). */
    static String[] fromWaypoint(String affiliation, String description) {
        String text = description == null ? "" : description;
        Matcher tag = WAYPOINT_TAG.matcher(text);
        if (indexOf(SYMBOL_NAMES, affiliation) > 0 && tag.matches()) {
            for (int i = 0; i < FUNCTION_LABELS.length; i++)
                if (FUNCTION_LABELS[i].equalsIgnoreCase(tag.group(1).trim())) return new String[]{affiliation + "-" + FUNCTION_NAMES[i], tag.group(2).trim()};
        }
        return new String[]{affiliation, text};
    }

    private static int indexOf(String[] values, String value) {
        for (int i = 0; i < values.length; i++) if (values[i].equals(value)) return i;
        return -1;
    }

    private static String clean(String value) {
        return value == null ? "" : value.replace('|', '/').replaceAll("\\p{Cntrl}", " ").trim();
    }

    /** The text message for a mark; the plain MeshCore Open form when there is no symbol or text. */
    static String encode(double lat, double lon, String title, String symbol, String note) {
        return encode(lat, lon, title, symbol, note, "", 0);
    }

    static String encode(double lat, double lon, String title, String symbol, String note, String share, long expires) {
        String label = clean(title), code = symbolCode(symbol), text = clean(note);
        String marker = String.format(java.util.Locale.ROOT, "m:%.6f,%.6f|%s|poi", lat, lon, label);
        if (code.isEmpty() && text.isEmpty() && share.isEmpty()) return marker;
        marker += "|" + code + "|" + text;
        if (share.isEmpty()) return marker;
        marker += "|" + share;
        return expires > 0 ? marker + "|" + expiryCode(expires) : marker;
    }

    /** Whether the title and note stay within what a receiver accepts (100 and 200 characters). */
    static boolean fitsParts(String title, String note) {
        String t = clean(title), n = clean(note);
        return !t.isEmpty() && t.codePointCount(0, t.length()) <= 100 && n.codePointCount(0, n.length()) <= 200;
    }

    static int bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8).length;
    }
}
