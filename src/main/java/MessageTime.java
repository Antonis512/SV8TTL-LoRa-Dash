package org.overmesh.android;

/**
 * Picks the time an incoming message is saved and sorted under.
 * A Meshtastic radio leaves rx_time at 0 (or an uptime count) when it has no clock time for a
 * packet, which Store &amp; Forward replays often show. Such a message used to sort before all
 * history and read "Time unavailable"; it now takes the time the phone received it.
 * A reply also never sorts before the message it answers.
 */
final class MessageTime {
    private MessageTime() {}

    /** 2020-01-01 UTC. Anything earlier is a radio without a clock, not a real time. */
    static final long EARLIEST = 1577836800L;

    static boolean known(long seconds) { return seconds >= EARLIEST; }

    /**
     * @param heardAt   the radio's receive time in seconds, 0 when it has none
     * @param phoneNow  the phone's clock in seconds, when the app got the packet
     * @param repliedAt the time of the message this one replies to, 0 when none is saved
     */
    static long incoming(long heardAt, long phoneNow, long repliedAt) {
        long at = known(heardAt) ? heardAt : phoneNow;
        return known(repliedAt) && repliedAt > at ? repliedAt : at;
    }
}
