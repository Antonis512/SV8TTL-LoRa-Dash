package org.overmesh.android;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The parts of an MECP message (https://github.com/mecp-org/MECP, SPEC.md §6.1)
 * that the app needs outside the web page: priority, codes and the first valid
 * GPS position, so a message with a position becomes a map mark. The page
 * (mecp.js) decodes everything else.
 */
final class Mecp {
    /** Spaces a decoder accepts, any number of them, between codes and before the short text (§6.6, MECP 1.6.0). */
    private static final String S = "[\\t \\u00A0\\u1680\\u2000-\\u200A\\u202F\\u205F\\u3000]";
    private static final Pattern MESSAGE = Pattern.compile(
            "MECP/([0-3])/([A-Z][0-9]{2}(?:" + S + "++[A-Z][0-9]{2}(?=" + S + "|$))*+)(?:" + S + "++([^\\n\\f\\r\\u0085\\u2028\\u2029]+))?");
    private static final Pattern SPACES = Pattern.compile(S + "+"), TRAILING_SPACES = Pattern.compile(S + "++$");
    /** Boundaries of §6.1 rule 4 (ASCII part plus the common Unicode spaces and quotes). */
    private static final String B = "\\t\\n\\f\\r ,.;:!?'\"()\\[\\]{}\\u00A0\\u1680\\u2000-\\u200A\\u202F\\u205F\\u3000\\u00AB\\u00BB\\u2013\\u2014\\u2018-\\u201D\\u2026";
    private static final Pattern GPS = Pattern.compile("(?<=^|[" + B + "])([+-]?[0-9]+\\.[0-9]+), ?([+-]?[0-9]+\\.[0-9]+)(?=[" + B + "]|$)");
    private static final Pattern NAMED = Pattern.compile("[^:\\n]{1,40}: (MECP/.*)", Pattern.DOTALL);

    final int severity;
    final String[] codes;
    /** The message with one space between its codes and before the short text, as mecp.js reads it. */
    final String text;
    final double latitude, longitude;
    final boolean hasPosition;

    private Mecp(int severity, String[] codes, String text, double latitude, double longitude, boolean hasPosition) {
        this.severity = severity; this.codes = codes; this.text = text;
        this.latitude = latitude; this.longitude = longitude; this.hasPosition = hasPosition;
    }

    /** The MECP message in a chat text, after a "Name: " prefix (MeshCore channels, ATAK chat); null otherwise. */
    static String messageText(String body) {
        if (body == null) return null;
        if (body.startsWith("MECP/")) return body;
        Matcher named = NAMED.matcher(body);
        return named.matches() ? named.group(1) : null;
    }

    static Mecp parse(String input) {
        if (input == null) return null;
        String text = input.endsWith("\r\n") ? input.substring(0, input.length() - 2)
                : input.endsWith("\n") || input.endsWith("\r") ? input.substring(0, input.length() - 1) : input;
        Matcher m = MESSAGE.matcher(TRAILING_SPACES.matcher(text).replaceFirst(""));
        if (!m.matches()) return null;
        String free = m.group(3) == null ? "" : m.group(3);
        String[] codes = SPACES.split(m.group(2));
        text = "MECP/" + m.group(1) + "/" + String.join(" ", codes) + (free.isEmpty() ? "" : " " + free);
        Matcher gps = GPS.matcher(free);
        double lat = 0, lon = 0;
        boolean found = false;
        int from = 0;
        while (from <= free.length() && gps.find(from)) {
            double a = Double.parseDouble(gps.group(1)), b = Double.parseDouble(gps.group(2));
            if (a >= -90 && a <= 90 && b >= -180 && b <= 180 && MapData.valid(a, b)) {lat = a; lon = b; found = true; break;}
            from = Math.max(gps.end(), from + 1);
        }
        return new Mecp(Integer.parseInt(m.group(1)), codes, text, lat, lon, found);
    }
}
