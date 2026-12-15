package org.overmesh.android;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Iterator;
import java.util.Locale;

/**
 * Newer MECP code texts, straight from the MECP repository's releases
 * (https://github.com/mecp-org/MECP): the latest release tag, its
 * freetext/manifest.json, then every languages/<code>.json it lists from the same tag,
 * each checked against the manifest's SHA-256. Only a release with the same
 * major protocol version as mecp.js is taken. The packs are CC BY 4.0 (MECP
 * contributors); the app keeps only the fields it shows.
 */
final class MecpPacks {
    static final String LATEST_PAGE = "https://github.com/mecp-org/MECP/releases/latest";
    static final String LATEST = "https://api.github.com/repos/mecp-org/MECP/releases/latest";
    static final String RAW = "https://raw.githubusercontent.com/mecp-org/MECP/";
    /** At most this many language packs are taken from one release. */
    static final int MAX_LANGUAGES = 60;
    /** The protocol major version that mecp.js decodes. */
    static final int MAJOR = 1;
    /** The version of the packs built into the app (mecp-codes.js). */
    static final String BUNDLED = "1.5.0";
    static final long CHECK_EVERY_MS = 7L * 24 * 3600 * 1000;
    private static final int MAX_JSON = 256 * 1024;

    private MecpPacks() {}

    /** "1.5.0" from a release tag such as "v1.5.0"; null when the tag is not a version. */
    static String version(String tag) {
        return tag != null && tag.matches("v[0-9]{1,3}\\.[0-9]{1,3}\\.[0-9]{1,3}") ? tag.substring(1) : null;
    }

    /** Negative, zero or positive as version a is older than, equal to or newer than b. */
    static int compare(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < 3; i++) {
            int d = Integer.parseInt(x[i]) - Integer.parseInt(y[i]);
            if (d != 0) return d;
        }
        return 0;
    }

    static boolean sameMajor(String version) {
        return version != null && Integer.parseInt(version.split("\\.")[0]) == MAJOR;
    }

    /**
     * The latest release tag: from where github.com/.../releases/latest redirects
     * (no API rate limit), else from the GitHub API.
     */
    static String latestTag() throws Exception {
        try {
            HttpURLConnection connection = (HttpURLConnection) new URL(LATEST_PAGE).openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(20000);
            connection.setRequestProperty("User-Agent", "SV8TTL-LoRa-Dash-Android");
            try {
                String tag = tagFromLocation(connection.getHeaderField("Location"));
                if (tag != null) return tag;
            } finally {
                connection.disconnect();
            }
        } catch (Exception ignored) {
            // Fall back to the API below.
        }
        return new JSONObject(text(LATEST, 64 * 1024)).getString("tag_name");
    }

    /** "v1.5.0" from ".../releases/tag/v1.5.0"; null otherwise. */
    static String tagFromLocation(String location) {
        if (location == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("/mecp-org/MECP/releases/tag/(v[0-9]{1,3}\\.[0-9]{1,3}\\.[0-9]{1,3})$").matcher(location);
        return m.find() ? m.group(1) : null;
    }

    /** The packs of one release: {version, tag, packs:{en:{...}, el:{...}}}. */
    static JSONObject download(String tag) throws Exception {
        String version = version(tag);
        if (version == null) throw new IllegalStateException("Not a release tag: " + tag);
        JSONObject manifest = new JSONObject(text(RAW + tag + "/freetext/manifest.json", MAX_JSON));
        if (!version.equals(manifest.optString("protocolVersion")))
            throw new IllegalStateException("Manifest version does not match the release");
        JSONObject hashes = manifest.getJSONObject("languagePacks"), packs = new JSONObject();
        int count = 0;
        for (Iterator<String> it = hashes.keys(); it.hasNext(); ) {
            String name = it.next();
            if (!name.matches("[a-z]{2,3}(-[a-z0-9]{2,4})?\\.json")) continue;
            if (++count > MAX_LANGUAGES) throw new IllegalStateException("Too many MECP languages");
            String language = name.substring(0, name.length() - 5);
            byte[] raw = bytes(RAW + tag + "/languages/" + language + ".json", MAX_JSON);
            String hash = sha256(raw);
            if (!hash.equals(hashes.optString(language + ".json")))
                throw new IllegalStateException(language + ".json does not match the manifest");
            packs.put(language, slim(new JSONObject(new String(raw, StandardCharsets.UTF_8)), hash));
        }
        if (packs.optJSONObject("en") == null) throw new IllegalStateException("The MECP release has no English codes");
        return new JSONObject().put("version", version).put("tag", tag).put("packs", packs);
    }

    /** Keeps the fields the app shows, and refuses a pack that does not look like one. */
    static JSONObject slim(JSONObject pack, String hash) throws JSONException {
        JSONObject severities = pack.getJSONObject("severities"), categories = pack.getJSONObject("categories"), codes = pack.getJSONObject("codes");
        JSONObject outSeverities = new JSONObject(), outCategories = new JSONObject(), outCodes = new JSONObject();
        for (int level = 0; level <= 3; level++) {
            JSONObject s = severities.getJSONObject(String.valueOf(level));
            outSeverities.put(String.valueOf(level), new JSONObject().put("local", clean(s.getString("local"), 40)).put("label", clean(s.getString("label"), 80)));
        }
        for (Iterator<String> it = categories.keys(); it.hasNext(); ) {
            String letter = it.next();
            if (!letter.matches("[A-Z]")) throw new IllegalStateException("Invalid MECP category " + letter);
            JSONObject c = categories.getJSONObject(letter);
            outCategories.put(letter, new JSONObject().put("name", clean(c.getString("name"), 80)));
        }
        for (Iterator<String> it = codes.keys(); it.hasNext(); ) {
            String code = it.next();
            if (!code.matches("[A-Z][0-9]{2}") || !categories.has(code.substring(0, 1))) throw new IllegalStateException("Invalid MECP code " + code);
            outCodes.put(code, clean(codes.getString(code), 120));
        }
        if (outCodes.length() < 1 || outCodes.length() > 1300) throw new IllegalStateException("Invalid MECP code list");
        JSONObject ui = pack.optJSONObject("ui");
        String name = pack.optString("language_name", "").trim(), nameEn = pack.optString("language_name_en", "").trim();
        String language = clean(pack.getString("language"), 16);
        return new JSONObject().put("language", language)
                .put("name", name.isEmpty() ? language : clean(name, 40)).put("nameEn", nameEn.isEmpty() ? language : clean(nameEn, 40))
                .put("direction", "rtl".equals(pack.optString("text_direction")) ? "rtl" : "ltr").put("severities", outSeverities)
                .put("categories", outCategories).put("codes", outCodes)
                .put("ui", new JSONObject().put("unknown_code", clean(ui == null ? "Unknown code" : ui.optString("unknown_code", "Unknown code"), 60)))
                .put("sha256", hash);
    }

    /** A stored download is used only if it is whole and of this app's major version. */
    static boolean usable(JSONObject stored) {
        if (stored == null) return false;
        String version = stored.optString("version", "");
        JSONObject packs = stored.optJSONObject("packs");
        return version.matches("[0-9]{1,3}\\.[0-9]{1,3}\\.[0-9]{1,3}") && sameMajor(version) && packs != null
                && packs.optJSONObject("en") != null;
    }

    private static String clean(String value, int max) {
        String text = value.replaceAll("\\p{Cntrl}", " ").trim();
        if (text.isEmpty()) throw new IllegalStateException("Empty MECP text");
        int[] points = text.codePoints().limit(max).toArray();
        return new String(points, 0, points.length);
    }

    static String sha256(byte[] data) throws Exception {
        StringBuilder out = new StringBuilder(64);
        for (byte b : MessageDigest.getInstance("SHA-256").digest(data)) out.append(String.format(Locale.ROOT, "%02x", b & 255));
        return out.toString();
    }

    private static String text(String address, int max) throws Exception {
        return new String(bytes(address, max), StandardCharsets.UTF_8);
    }

    private static byte[] bytes(String address, int max) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(20000);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("User-Agent", "SV8TTL-LoRa-Dash-Android");
        try {
            if (connection.getResponseCode() != 200) throw new IllegalStateException("GitHub returned " + connection.getResponseCode());
            try (InputStream input = connection.getInputStream()) {
                ByteArrayOutputStream data = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (data.size() + count > max) throw new IllegalStateException("MECP file is too large");
                    data.write(buffer, 0, count);
                }
                return data.toByteArray();
            }
        } finally {
            connection.disconnect();
        }
    }
}
