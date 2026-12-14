package org.overmesh.android;

import java.util.Arrays;

/**
 * Whether a channel's key is known to everyone. Marks, overlays and geofences
 * are only sent to private channels (or direct messages), so only the team
 * that holds the key can see, update or delete them (Antonis, 2026-12-14).
 * Public: MeshCore's well-known Public key, MeshCore hashtag channels (key
 * derived from the name), Meshtastic channels with no key, a one-byte key
 * (the default key and its simple variants) or the expanded default key.
 */
final class ChannelPrivacy {
    private ChannelPrivacy() {}

    static final byte[] MESHCORE_PUBLIC = {(byte) 0x8b, 0x33, (byte) 0x87, (byte) 0xe9, (byte) 0xc5, (byte) 0xcd, (byte) 0xea, 0x6a,
            (byte) 0xc9, (byte) 0xe5, (byte) 0xed, (byte) 0xba, (byte) 0xa1, 0x15, (byte) 0xcd, 0x72};
    static final byte[] MESHTASTIC_DEFAULT = {(byte) 0xd4, (byte) 0xf1, (byte) 0xbb, 0x3a, 0x20, 0x29, 0x07, 0x59,
            (byte) 0xf0, (byte) 0xbc, (byte) 0xff, (byte) 0xab, (byte) 0xcf, 0x4e, 0x69, 0x01};

    /** true private, false public, null when the radio has not reported the key yet. */
    static Boolean isPrivate(boolean meshcore, String name, byte[] secret) {
        if (secret == null) return null;
        if (meshcore) {
            if (allZero(secret) || Arrays.equals(secret, MESHCORE_PUBLIC)) return false;
            if (name != null && name.trim().startsWith("#")) return false;
            return true;
        }
        if (secret.length <= 1) return false;
        if (Arrays.equals(Arrays.copyOf(secret, Math.min(secret.length, 16)), MESHTASTIC_DEFAULT) && secret.length == 16) return false;
        return !allZero(secret);
    }

    private static boolean allZero(byte[] bytes) {
        for (byte b : bytes) if (b != 0) return false;
        return true;
    }
}
