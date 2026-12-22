package org.overmesh.android;

/**
 * Picks the time an incoming message is saved and sorted under.
 * A Meshtastic radio leaves rx_time at 0 (or an uptime count) when it has no clock time for a
 * packet, which Store &amp; Forward replays often show. Such a message used to sort before all
 * history and read "Time unavailable"; it now takes the time the phone received it.
 * A packet that arrives live is being received now, so a radio time far from the phone's clock
 * means the radio's clock is wrong; the phone's time is used, as for the user's own messages.
 * A reply also never sorts before the message it answers.
 */
final class MessageTime {
    private MessageTime() {}

    /** 2020-01-01 UTC. Anything earlier is a radio without a clock, not a real time. */
    static final long EARLIEST = 1577836800L;
    /** How far a live packet's radio time may be from the phone's clock before the radio clock is not trusted. */
    static final long LIVE_SKEW = 10 * 60;

    static boolean known(long seconds) { return seconds >= EARLIEST; }

    /**
     * @param heardAt   the radio's receive time in seconds, 0 when it has none
     * @param phoneNow  the phone's clock in seconds, when the app got the packet
     * @param repliedAt the time of the message this one replies to, 0 when none is saved
     * @param live      false for messages the radio had queued before the phone connected
     */
    static long incoming(long heardAt, long phoneNow, long repliedAt, boolean live) {
        return incoming(heardAt, phoneNow, repliedAt, live, 0);
    }

    /**
     * @param queuedSince the newest message time saved for this radio before this connection, 0 when unknown.
     *                    A Meshtastic radio hands over the packets it held for the phone only after its
     *                    configuration, when the app already treats packets as live. A radio time between
     *                    this and now is when such a waiting packet really arrived, so it is kept.
     */
    static long incoming(long heardAt, long phoneNow, long repliedAt, boolean live, long queuedSince) {
        boolean waited = known(queuedSince) && heardAt >= queuedSince - LIVE_SKEW && heardAt <= phoneNow + LIVE_SKEW;
        boolean trusted = known(heardAt) && (!live || waited || Math.abs(heardAt - phoneNow) <= LIVE_SKEW);
        // A message is never newer than the moment the phone got it (a clock a little ahead would sort it after later messages).
        long at = trusted ? Math.min(heardAt, phoneNow) : phoneNow;
        return known(repliedAt) && repliedAt > at ? repliedAt : at;
    }

    /**
     * MeshCore messages carry the SENDER's clock, and many nodes, repeaters and room servers never get
     * their clock set. A time before 2020 or ahead of the phone is never real. A message that arrives
     * while connected is seconds old, so a sender time far from the phone's means the sender's clock is
     * wrong. A message the radio queued while the phone was away cannot be older than the newest message
     * saved before this connection.
     * @param senderAt    the sender's timestamp in seconds
     * @param phoneNow    the phone's clock in seconds, when the app got the message
     * @param live        true once the radio's queued messages have been loaded
     * @param queuedSince the newest message time saved for this radio before this connection, 0 when unknown
     *                    (pass 0 for room server history, which is old on purpose)
     */
    static long meshcore(long senderAt, long phoneNow, boolean live, long queuedSince) {
        if (!known(senderAt) || senderAt > phoneNow + LIVE_SKEW) return phoneNow;
        if (live && Math.abs(senderAt - phoneNow) > LIVE_SKEW) return phoneNow;
        if (!live && known(queuedSince) && senderAt < queuedSince - LIVE_SKEW) return phoneNow;
        // A sender clock a few minutes ahead must not sort a message after the user's reply to it.
        return Math.min(senderAt, phoneNow);
    }
}
