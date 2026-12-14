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
        return "mark";
    }

    static String symbolCode(String name) {
        for (int i = 0; i < SYMBOL_NAMES.length; i++) if (SYMBOL_NAMES[i].equals(name)) return SYMBOLS[i];
        return "";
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

    static int bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8).length;
    }
}
