package org.overmesh.android;

import java.util.Locale;

/** Turns a MeshCore companion status push (0x87) into readable "Label: value" lines. */
final class MeshCoreStatus {
    private MeshCoreStatus() {}

    static final String TITLE = "Repeater status";
    static final String ROOM_TITLE = "Room server status";

    /**
     * Frame: [0]=0x87, [1]=reserved, [2..8]=sender public key prefix, then the
     * repeater's RepeaterStats struct (little-endian). Older firmware may send fewer
     * fields, so every field is read only when it is present.
     */
    static String describe(byte[] packet) { return describe(packet, false); }

    /**
     * A room server sends the same first 48 bytes; after them come two 16-bit counters
     * (posts received, posts delivered to members) in place of the repeater's airtime and errors.
     */
    static String describe(byte[] packet, boolean room) {
        StringBuilder text = new StringBuilder(room ? ROOM_TITLE : TITLE).append(": ").append(hex(packet, 2, 6));
        int s = 8;
        if (has(packet, s, 2)) {
            int mv = u16(packet, s);
            if (mv > 0) line(text, "Battery", String.format(Locale.ROOT, "%.2f V", mv / 1000f));
        }
        if (has(packet, s + 20, 4)) line(text, "Uptime", duration(u32(packet, s + 20)));
        if (has(packet, s + 4, 2)) line(text, "Noise floor", s16(packet, s + 4) + " dBm");
        if (has(packet, s + 6, 2)) line(text, "Last RSSI", s16(packet, s + 6) + " dBm");
        if (has(packet, s + 42, 2)) line(text, "Last SNR", String.format(Locale.ROOT, "%.2f dB", s16(packet, s + 42) / 4f));
        if (has(packet, s + 8, 4)) line(text, "Packets received", Long.toString(u32(packet, s + 8)));
        if (has(packet, s + 12, 4)) line(text, "Packets sent", Long.toString(u32(packet, s + 12)));
        if (has(packet, s + 32, 8)) line(text, "Received flood · direct", u32(packet, s + 32) + " · " + u32(packet, s + 36));
        if (has(packet, s + 24, 8)) line(text, "Sent flood · direct", u32(packet, s + 24) + " · " + u32(packet, s + 28));
        if (has(packet, s + 44, 4)) line(text, "Duplicates flood · direct", u16(packet, s + 46) + " · " + u16(packet, s + 44));
        if (has(packet, s + 16, 4)) line(text, "TX airtime", duration(u32(packet, s + 16)));
        if (room) {
            if (has(packet, s + 48, 2)) line(text, "Posts received", Integer.toString(u16(packet, s + 48)));
            if (has(packet, s + 50, 2)) line(text, "Posts delivered", Integer.toString(u16(packet, s + 50)));
        } else if (has(packet, s + 48, 4)) line(text, "RX airtime", duration(u32(packet, s + 48)));
        if (has(packet, s + 2, 2)) line(text, "Transmit queue", Integer.toString(u16(packet, s + 2)));
        if (!room && has(packet, s + 52, 4)) line(text, "Receive errors", Long.toString(u32(packet, s + 52)));
        if (has(packet, s + 40, 2)) line(text, "Error events", Integer.toString(u16(packet, s + 40)));
        return text.toString();
    }

    static String duration(long seconds) {
        long days = seconds / 86400, h = seconds % 86400 / 3600, m = seconds % 3600 / 60, sec = seconds % 60;
        String clock = String.format(Locale.ROOT, "%02d:%02d:%02d", h, m, sec);
        return days > 0 ? days + "d " + clock : clock;
    }

    private static void line(StringBuilder text, String label, String value) {
        text.append('\n').append(label).append(": ").append(value);
    }
    private static boolean has(byte[] p, int offset, int length) { return p.length >= offset + length; }
    private static int u16(byte[] p, int o) { return (p[o] & 255) | (p[o + 1] & 255) << 8; }
    private static int s16(byte[] p, int o) { return (short) u16(p, o); }
    private static long u32(byte[] p, int o) { return (u16(p, o) | (long) u16(p, o + 2) << 16) & 0xffffffffL; }
    private static String hex(byte[] p, int o, int n) {
        StringBuilder b = new StringBuilder();
        for (int i = o; i < o + n && i < p.length; i++) b.append(String.format(Locale.ROOT, "%02x", p[i] & 255));
        return b.toString();
    }
}
