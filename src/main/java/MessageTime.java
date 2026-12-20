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
        boolean trusted = known(heardAt) && (!live || Math.abs(heardAt - phoneNow) <= LIVE_SKEW);
        long at = trusted ? heardAt : phoneNow;
        return known(repliedAt) && repliedAt > at ? repliedAt : at;
    }
}
