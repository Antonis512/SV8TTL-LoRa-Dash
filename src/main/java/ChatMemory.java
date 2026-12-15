package org.overmesh.android;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Caps how many messages of one chat (a channel or a direct conversation) stay in memory.
 * Messages are never deleted from the database; "Load older" reads them back from there.
 */
final class ChatMemory {
    private ChatMemory() {}

    /** Messages kept in memory per chat. */
    static final int LIMIT = 500;
    /** Trim only once a chat is this far over its cap, so a busy channel is not re-sorted on every message. */
    static final int SLACK = 50;

    /**
     * Removes the oldest entries beyond {@code cap}, keeping any entry {@code keep} accepts
     * (for example a message still waiting for delivery). Returns how many were removed.
     */
    static <T> int trim(List<T> history, int cap, Comparator<T> oldestFirst, Predicate<T> keep) {
        if (history.size() <= cap + SLACK) return 0;
        List<T> sorted = new ArrayList<>(history);
        sorted.sort(oldestFirst);
        int excess = history.size() - cap;
        Map<T, Boolean> drop = new IdentityHashMap<>();
        for (T entry : sorted) {
            if (drop.size() >= excess) break;
            if (!keep.test(entry)) drop.put(entry, Boolean.TRUE);
        }
        if (drop.isEmpty()) return 0;
        history.removeIf(drop::containsKey);
        return drop.size();
    }

    /** The cap for one chat: the base limit plus older pages the user asked for with "Load older". */
    static int cap(Map<String, Integer> loadedOlder, String conversation) {
        return LIMIT + Math.max(0, loadedOlder.getOrDefault(conversation, 0));
    }
}
