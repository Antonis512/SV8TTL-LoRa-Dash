package org.overmesh.android;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Overlays and geofences sent as ordinary text messages, so both MeshCore and
 * Meshtastic carry them on channels and in direct messages:
 * {@code ov:<id>:<part>/<count>:<chunk>}. The chunks joined give
 * {@code <L|A|G>[,<option>...]|<name>|<points>}, points in the polyline
 * encoding at 1e-5 degrees (about 1 m). Areas and geofences leave out the
 * closing point. Options: {@code x<base-36 Unix minutes>} expiry,
 * {@code r<metres>} circle (the only point is the centre), {@code c<letter>}
 * colour, {@code s<d|t>} dashed or dotted line, {@code w<1|3>} thin or thick
 * line; unknown options are ignored. The id
 * is the item's share id: sending again updates the shape for receivers, and
 * {@code mx:<id>} deletes it.
 * map-shapes.js computes the same text to show the message count before sending.
 */
final class MapShapeShare {
    static final int MAX_MESSAGES = 5;
    static final int MAX_NAME = 60;
    static final long PART_TIMEOUT_MS = 30 * 60 * 1000L;
    private static final Pattern PART = Pattern.compile("ov:([0-9a-z]{3}):([1-9])/([1-9]):([^\\p{Cntrl}]+)");

    private MapShapeShare() {}

    static String kindCode(String kind, String geometryType) {
        if ("geofence".equals(kind)) return "G";
        return "Polygon".equals(geometryType) ? "A" : "L";
    }

    static String cleanName(String name) {
        String clean = name == null ? "" : name.replace('|', '/').replaceAll("\\p{Cntrl}", " ").trim();
        int[] points = clean.codePoints().limit(MAX_NAME).toArray();
        return new String(points, 0, points.length);
    }

    /** Shape points as [lon,lat] pairs, without the closing point of a ring. */
    static List<double[]> points(JSONObject geometry) throws JSONException {
        String type = geometry.getString("type");
        JSONArray coordinates = geometry.getJSONArray("coordinates");
        if ("Polygon".equals(type)) coordinates = coordinates.getJSONArray(0);
        List<double[]> points = new ArrayList<>();
        for (int i = 0; i < coordinates.length(); i++) {
            JSONArray p = coordinates.getJSONArray(i);
            points.add(new double[]{p.getDouble(0), p.getDouble(1)});
        }
        if ("Polygon".equals(type) && points.size() > 1) {
            double[] first = points.get(0), last = points.get(points.size() - 1);
            if (Math.round(first[0] * 1e5) == Math.round(last[0] * 1e5) && Math.round(first[1] * 1e5) == Math.round(last[1] * 1e5))
                points.remove(points.size() - 1);
        }
        return points;
    }

    static String data(String kind, String geometryType, String name, List<double[]> points) {
        return data(kind, geometryType, name, points, 0);
    }

    static String data(String kind, String geometryType, String name, List<double[]> points, long expires) {
        return data(kind, geometryType, name, points, expires, null, null);
    }

    /** style: {c,s,w} as kept in map item meta; circle: {lon,lat,r}, sent as its centre and radius. */
    static String data(String kind, String geometryType, String name, List<double[]> points, long expires, JSONObject style, JSONObject circle) {
        StringBuilder head = new StringBuilder(kindCode(kind, geometryType));
        if (circle != null) {
            head.append(",r").append(Math.round(circle.optDouble("r")));
            points = new ArrayList<>();
            points.add(new double[]{circle.optDouble("lon"), circle.optDouble("lat")});
        }
        if (style != null) {
            String c = style.optString("c", ""), line = style.optString("s", "");
            int w = style.optInt("w", 2);
            if (!c.isEmpty()) head.append(",c").append(c);
            if (line.equals("d") || line.equals("t")) head.append(",s").append(line);
            if (w == 1 || w == 3) head.append(",w").append(w);
        }
        if (expires > 0) head.append(",x").append(MeshCoreMarker.expiryCode(expires));
        return head + "|" + cleanName(name) + "|" + encodePoints(points);
    }

    /** A 48-sided polygon for a circle; map-shapes.js draws the same one. */
    static JSONArray circleRing(double lon, double lat, double radius) throws JSONException {
        JSONArray ring = new JSONArray();
        for (int i = 0; i < 48; i++) {
            double a = 2 * Math.PI * i / 48;
            ring.put(new JSONArray().put(lon + radius * Math.cos(a) / (111320 * Math.cos(Math.toRadians(lat)))).put(lat + radius * Math.sin(a) / 111320));
        }
        ring.put(new JSONArray(ring.getJSONArray(0).toString()));
        return ring;
    }

    /** Google polyline algorithm: latitude then longitude, rounded to 1e-5 degrees. */
    static String encodePoints(List<double[]> points) {
        StringBuilder out = new StringBuilder();
        long lastLat = 0, lastLon = 0;
        for (double[] p : points) {
            long lat = Math.round(p[1] * 1e5), lon = Math.round(p[0] * 1e5);
            encodeValue(lat - lastLat, out);
            encodeValue(lon - lastLon, out);
            lastLat = lat;
            lastLon = lon;
        }
        return out.toString();
    }

    private static void encodeValue(long value, StringBuilder out) {
        long v = value < 0 ? ~(value << 1) : value << 1;
        while (v >= 0x20) {
            out.append((char) ((0x20 | (v & 0x1f)) + 63));
            v >>= 5;
        }
        out.append((char) (v + 63));
    }

    static List<double[]> decodePoints(String text) {
        List<double[]> points = new ArrayList<>();
        int index = 0;
        long lat = 0, lon = 0;
        while (index < text.length()) {
            long[] value = new long[2];
            for (int axis = 0; axis < 2; axis++) {
                long result = 0;
                int shift = 0, b;
                do {
                    if (index >= text.length()) throw new IllegalArgumentException("Truncated points");
                    b = text.charAt(index++) - 63;
                    if (b < 0 || b > 63) throw new IllegalArgumentException("Invalid point data");
                    result |= (long) (b & 0x1f) << shift;
                    shift += 5;
                    if (shift > 35) throw new IllegalArgumentException("Invalid point data");
                } while (b >= 0x20);
                value[axis] = (result & 1) != 0 ? ~(result >> 1) : result >> 1;
            }
            lat += value[0];
            lon += value[1];
            points.add(new double[]{lon / 1e5, lat / 1e5});
        }
        return points;
    }

    static int bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8).length;
    }

    /** Messages for one shape; each fits {@code limit} UTF-8 bytes including its header. */
    static List<String> messages(String id, String data, int limit) {
        int room = limit - bytes("ov:" + id + ":1/1:");
        if (room < 8) throw new IllegalArgumentException("Wait for the radio's message limit");
        // Radios and apps may trim message text, so a part never starts or ends with a space.
        int[] cps = data.codePoints().toArray();
        List<String> chunks = new ArrayList<>();
        int start = 0;
        while (start < cps.length) {
            int end = start, used = 0;
            while (end < cps.length) {
                int size = bytes(new String(cps, end, 1));
                if (used + size > room) break;
                used += size;
                end++;
            }
            if (end < cps.length) {
                int cut = end;
                while (cut > start + 1 && (cps[cut - 1] == ' ' || cps[cut] == ' ')) cut--;
                if (cps[cut - 1] != ' ' && cps[cut] != ' ') end = cut;
            }
            chunks.add(new String(cps, start, end - start));
            start = end;
        }
        List<String> out = new ArrayList<>();
        for (int i = 0; i < chunks.size(); i++) out.add("ov:" + id + ":" + (i + 1) + "/" + chunks.size() + ":" + chunks.get(i));
        return out;
    }

    static String newId() {
        String alphabet = "0123456789abcdefghijklmnopqrstuvwxyz";
        java.security.SecureRandom random = new java.security.SecureRandom();
        StringBuilder id = new StringBuilder();
        for (int i = 0; i < 3; i++) id.append(alphabet.charAt(random.nextInt(alphabet.length())));
        return id.toString();
    }

    /** A received part; null when the text is not a shape message. */
    static final class Part {
        final String id, chunk;
        final int index, count;
        Part(String id, int index, int count, String chunk) {this.id = id; this.index = index; this.count = count; this.chunk = chunk;}
    }

    static Part parse(String text) {
        Matcher m = PART.matcher(text == null ? "" : text);
        if (!m.matches()) return null;
        int index = Integer.parseInt(m.group(2)), count = Integer.parseInt(m.group(3));
        if (index > count || count > 9) return null;
        return new Part(m.group(1), index, count, m.group(4));
    }

    /** A completed shape. */
    static final class Shape {
        final String kind, geometryType, name, data;
        final JSONObject geometry;
        final long expires;
        /** null when not set */
        final JSONObject style, circle;
        Shape(String kind, String geometryType, String name, JSONObject geometry, String data, long expires, JSONObject style, JSONObject circle) {
            this.kind = kind; this.geometryType = geometryType; this.name = name; this.geometry = geometry; this.data = data; this.expires = expires;
            this.style = style; this.circle = circle;
        }
    }

    static Shape decode(String data) throws JSONException {
        int first = data.indexOf('|'), second = first < 0 ? -1 : data.indexOf('|', first + 1);
        if (first < 1 || second < 0) throw new IllegalArgumentException("Invalid shape");
        String[] head = data.substring(0, first).split(",");
        if (head[0].length() != 1) throw new IllegalArgumentException("Invalid shape");
        char code = head[0].charAt(0);
        long expires = 0, radius = 0;
        JSONObject style = new JSONObject();
        for (int i = 1; i < head.length; i++) {
            String o = head[i];
            if (o.matches("x[0-9a-z]{1,7}")) expires = Long.parseLong(o.substring(1), 36) * 60000L;
            else if (o.matches("r[0-9]{1,6}")) radius = Long.parseLong(o.substring(1));
            else if (o.matches("c[roygcbpwk]")) style.put("c", o.substring(1));
            else if (o.matches("s[dt]")) style.put("s", o.substring(1));
            else if (o.matches("w[13]")) style.put("w", Integer.parseInt(o.substring(1)));
        }
        String name = data.substring(first + 1, second).trim();
        if (name.isEmpty()) throw new IllegalArgumentException("Shape needs a name");
        List<double[]> points = decodePoints(data.substring(second + 1));
        for (double[] p : points) if (!MapData.valid(p[1], p[0])) throw new IllegalArgumentException("Invalid coordinates");
        String kind = code == 'G' ? "geofence" : code == 'A' || code == 'L' ? "overlay" : null;
        if (kind == null) throw new IllegalArgumentException("Unknown shape kind");
        boolean polygon = code != 'L';
        if (radius > 0) {
            if (!polygon || points.size() != 1 || radius > 100000) throw new IllegalArgumentException("Invalid circle");
            double[] c = points.get(0);
            JSONObject circle = new JSONObject().put("lon", c[0]).put("lat", c[1]).put("r", radius);
            JSONObject geometry = new JSONObject().put("type", "Polygon").put("coordinates", new JSONArray().put(circleRing(c[0], c[1], radius)));
            return new Shape(kind, "Polygon", name, geometry, data, expires, style.length() > 0 ? style : null, circle);
        }
        if (points.size() < (polygon ? 3 : 2) || points.size() > 1000) throw new IllegalArgumentException("Invalid number of points");
        JSONArray line = new JSONArray();
        for (double[] p : points) line.put(new JSONArray().put(p[0]).put(p[1]));
        if (polygon) line.put(new JSONArray().put(points.get(0)[0]).put(points.get(0)[1]));
        JSONObject geometry = new JSONObject().put("type", polygon ? "Polygon" : "LineString")
                .put("coordinates", polygon ? new JSONArray().put(line) : line);
        return new Shape(kind, polygon ? "Polygon" : "LineString", name, geometry, data, expires, style.length() > 0 ? style : null, null);
    }

    /** Collects parts per sender until a shape is complete; parts older than 30 minutes are dropped. */
    static final class Assembler {
        private static final class Pending {final String[] chunks; long updated; Pending(int count) {chunks = new String[count];}}
        private final Map<String, Pending> pending = new HashMap<>();

        /** Returns the joined data when this part completes its shape. */
        String accept(String senderKey, Part part, long now) {
            for (Iterator<Pending> it = pending.values().iterator(); it.hasNext(); )
                if (now - it.next().updated > PART_TIMEOUT_MS) it.remove();
            String key = senderKey + "\n" + part.id + "\n" + part.count;
            Pending p = pending.get(key);
            if (p == null) {
                if (pending.size() >= 50) return null;
                p = new Pending(part.count);
                pending.put(key, p);
            }
            p.chunks[part.index - 1] = part.chunk;
            p.updated = now;
            StringBuilder data = new StringBuilder();
            for (String chunk : p.chunks) {
                if (chunk == null) return null;
                data.append(chunk);
            }
            pending.remove(key);
            return data.toString();
        }
    }
}
