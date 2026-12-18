package org.overmesh.android;

import java.nio.charset.StandardCharsets;

/**
 * Reads Meshtastic Store &amp; Forward replies (port 65, StoreAndForward protobuf).
 * A server answers a request with a ROUTER_HISTORY summary and then replays each saved
 * message as ROUTER_TEXT_DIRECT or ROUTER_TEXT_BROADCAST; other replies are status lines.
 * The summary wording follows the official Meshtastic app.
 */
final class StoreForward {
    private StoreForward() {}

    static final int PORT = 65;
    static final int ROUTER_ERROR = 1, ROUTER_HEARTBEAT = 2, ROUTER_PONG = 4, ROUTER_BUSY = 5,
            ROUTER_HISTORY = 6, ROUTER_STATS = 7, ROUTER_TEXT_DIRECT = 8, ROUTER_TEXT_BROADCAST = 9;

    static final class Reply {
        int rr;
        /** A replayed message's text, or null. */
        byte[] text;
        /** The replayed message's own packet id, 0 when the server left it out. */
        long originalId;
        boolean broadcast;
        /** A readable line for summaries and status replies, or null when nothing is worth showing. */
        String summary;
    }

    static Reply read(byte[] body) {
        Reply reply = new Reply();
        byte[] stats = null, history = null, text = null;
        ProtoWire.Reader r = new ProtoWire.Reader(body);
        while (r.next()) {
            if (r.field == 1) reply.rr = (int) r.number();
            else if (r.field == 2) stats = r.bytes();
            else if (r.field == 3) history = r.bytes();
            else if (r.field == 5) text = r.bytes();
            else if (r.field == 6) reply.originalId = r.number() & 0xffffffffL;
            else r.skip();
        }
        if (text != null && (reply.rr == ROUTER_TEXT_DIRECT || reply.rr == ROUTER_TEXT_BROADCAST || reply.rr == 0)) {
            reply.text = text;
            reply.broadcast = reply.rr == ROUTER_TEXT_BROADCAST;
            if (reply.rr == 0) reply.originalId = 0;
        } else if (stats != null) {
            reply.summary = stats(stats);
        } else if (history != null || reply.rr == ROUTER_HISTORY) {
            reply.summary = history(history == null ? new byte[0] : history);
        } else if (reply.rr == ROUTER_BUSY) {
            reply.summary = "Store & Forward: busy. Try again shortly.";
        } else if (reply.rr == ROUTER_ERROR) {
            reply.summary = "Store & Forward: the server reported an error.";
        } else if (reply.rr == ROUTER_PONG) {
            reply.summary = "Store & Forward: server is reachable.";
        }
        return reply;
    }

    private static String history(byte[] body) {
        long messages = 0, window = 0, last = 0;
        ProtoWire.Reader r = new ProtoWire.Reader(body);
        while (r.next()) {
            if (r.field == 1) messages = r.number() & 0xffffffffL;
            else if (r.field == 2) window = r.number() & 0xffffffffL;
            else if (r.field == 3) last = r.number() & 0xffffffffL;
            else r.skip();
        }
        return "Store & Forward\nTotal messages: " + messages
                + "\nHistory window: " + (window / 60000) + " min"
                + "\nLast request: " + last;
    }

    private static String stats(byte[] body) {
        long[] v = new long[10];
        ProtoWire.Reader r = new ProtoWire.Reader(body);
        while (r.next()) {
            if (r.field >= 1 && r.field <= 9) v[r.field] = r.number() & 0xffffffffL;
            else r.skip();
        }
        return "Store & Forward statistics"
                + "\nMessages saved: " + v[2] + " of " + v[3]
                + "\nMessages total: " + v[1]
                + "\nUptime: " + MeshCoreStatus.duration(v[4])
                + "\nRequests: " + v[5]
                + "\nHistory requests: " + v[6]
                + "\nHeartbeat: " + (v[7] != 0 ? "on" : "off")
                + "\nReturn max: " + v[8]
                + "\nReturn window: " + v[9] + " min";
    }

    static String text(Reply reply) { return new String(reply.text, StandardCharsets.UTF_8); }
}
