package org.overmesh.android;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeSet;

/**
 * Multi-packet transfer used by the Meshtastic ATAK plugin on port 257, so a
 * CoT event larger than one radio packet still reaches ATAK (compatible with
 * ATAK). It is a Luby transform ("fountain") code: the data, prefixed with a
 * type byte (0 = CoT), is cut into K blocks of 214 bytes; each radio packet
 * carries the XOR of a few blocks chosen from its 16-bit seed with a robust
 * soliton degree distribution (c = 0.1, delta = 0.5) and java.util.Random.
 * Any K or a few more packets rebuild the data; the receiver answers with a
 * COMPLETE or NEED_MORE acknowledgement.
 *
 * Packet: "FTN", transfer id (3 bytes), seed (2), K (1), total length (2), block.
 * Ack: "FTN", transfer id (3), type (1: 2 complete, 3 need more), received (2),
 * needed (2), first 8 bytes of SHA-256 of the data. Big-endian.
 *
 * Written for this app from that description (interoperability); the plugin's
 * own code (GPL-3.0) is not used.
 */
final class AtakFountain {
    private AtakFountain() {}

    static final int BLOCK = 214, HEADER = 11, ACK = 19;
    /** Most blocks a map mark may use (about 1 kB compressed); a mark is far smaller. */
    static final int MAX_MARK_BLOCKS = 5;
    /** Sending: pause between parts, how long answers are awaited, most rounds of parts per transfer. */
    static final long PACE_MS = 2500, KEEP_MS = 3 * 60 * 1000L;
    static final int MAX_BURSTS = 3;
    static final byte COMPLETE = 2, NEED_MORE = 3, TYPE_COT = 0;
    private static final byte[] MAGIC = {'F', 'T', 'N'};

    static boolean isFountain(byte[] packet) {
        return packet != null && packet.length >= 3 && packet[0] == MAGIC[0] && packet[1] == MAGIC[1] && packet[2] == MAGIC[2];
    }

    static int blocks(int length) {
        return (length + BLOCK - 1) / BLOCK;
    }

    /** How many packets to send first: K plus 50% (K up to 10), 25% (up to 50) or 15%. */
    static int firstSend(int k) {
        double extra = k <= 10 ? 0.5 : k <= 50 ? 0.25 : 0.15;
        return (int) Math.ceil(k * (1 + extra));
    }

    static int seed(int transferId, int index) {
        return (transferId * 31337 + index * 7919) & 0xFFFF;
    }

    static int newTransferId(String node) {
        return (node.hashCode() ^ new java.security.SecureRandom().nextInt() ^ (int) (System.currentTimeMillis() & 0xFFFF)) & 0xFFFFFF;
    }

    /** Type byte + data: the bytes the blocks are cut from. */
    static byte[] typed(byte type, byte[] data) {
        byte[] out = new byte[data.length + 1];
        out[0] = type;
        System.arraycopy(data, 0, out, 1, data.length);
        return out;
    }

    /** The radio packet for block number index of a transfer. */
    static byte[] packet(byte[] typed, int transferId, int index) {
        int k = blocks(typed.length);
        if (k < 1 || k > 255 || typed.length > 0xFFFF) throw new IllegalArgumentException("Too large for one transfer");
        int seed = seed(transferId, index);
        byte[] out = new byte[HEADER + BLOCK];
        out[0] = MAGIC[0]; out[1] = MAGIC[1]; out[2] = MAGIC[2];
        out[3] = (byte) (transferId >> 16); out[4] = (byte) (transferId >> 8); out[5] = (byte) transferId;
        out[6] = (byte) (seed >> 8); out[7] = (byte) seed;
        out[8] = (byte) k;
        out[9] = (byte) (typed.length >> 8); out[10] = (byte) typed.length;
        for (int block : indices(seed, k, index == 0)) {
            for (int i = 0; i < BLOCK; i++) {
                int at = block * BLOCK + i;
                if (at < typed.length) out[HEADER + i] ^= typed[at];
            }
        }
        return out;
    }

    /** The source blocks a packet combines. The first packet (index 0) carries one block. */
    static int[] indices(int seed, int k, boolean first) {
        Random random = new Random(seed);
        int degree = degree(random, k);
        if (first) degree = 1;
        degree = Math.min(degree, k);
        // Picked in the generator's order until enough distinct blocks; reported sorted.
        java.util.HashSet<Integer> chosen = new java.util.HashSet<>();
        while (chosen.size() < degree) chosen.add(random.nextInt(k));
        return new TreeSet<>(chosen).stream().mapToInt(Integer::intValue).toArray();
    }

    private static int degree(Random random, int k) {
        double[] cdf = robustSoliton(k);
        double u = random.nextDouble();
        for (int d = 1; d <= k; d++) if (u <= cdf[d]) return d;
        return k;
    }

    /** Cumulative robust soliton distribution for k blocks (c = 0.1, delta = 0.5). */
    static double[] robustSoliton(int k) {
        double c = 0.1, delta = 0.5;
        double[] mu = new double[k + 1];
        double s = c * Math.log(k / delta) * Math.sqrt(k);
        int spike = (int) Math.floor(k / s);
        double total = 0;
        for (int d = 1; d <= k; d++) {
            double ideal = d == 1 ? 1.0 / k : 1.0 / (d * (d - 1.0));
            double extra = d < spike ? s / (k * d) : d == spike ? s * Math.log(s / delta) / k : 0;
            mu[d] = ideal + extra;
            total += mu[d];
        }
        double[] cdf = new double[k + 1];
        double sum = 0;
        for (int d = 1; d <= k; d++) {
            sum += mu[d] / total;
            cdf[d] = sum;
        }
        return cdf;
    }

    static byte[] hash(byte[] data) {
        try {
            return Arrays.copyOf(MessageDigest.getInstance("SHA-256").digest(data), 8);
        } catch (Exception error) {
            throw new IllegalStateException(error);
        }
    }

    static byte[] ack(int transferId, byte type, int received, int needed, byte[] hash) {
        byte[] out = new byte[ACK];
        out[0] = MAGIC[0]; out[1] = MAGIC[1]; out[2] = MAGIC[2];
        out[3] = (byte) (transferId >> 16); out[4] = (byte) (transferId >> 8); out[5] = (byte) transferId;
        out[6] = type;
        out[7] = (byte) (received >> 8); out[8] = (byte) received;
        out[9] = (byte) (needed >> 8); out[10] = (byte) needed;
        System.arraycopy(hash, 0, out, 11, 8);
        return out;
    }

    static int transferId(byte[] packet) {
        return ((packet[3] & 0xFF) << 16) | ((packet[4] & 0xFF) << 8) | (packet[5] & 0xFF);
    }

    static boolean isAck(byte[] packet) {
        return isFountain(packet) && packet.length == ACK && (packet[6] == COMPLETE || packet[6] == NEED_MORE);
    }

    static int needed(byte[] ack) {
        return ((ack[9] & 0xFF) << 8) | (ack[10] & 0xFF);
    }

    /** Collects packets per sender and transfer and rebuilds the data (type byte first). */
    static final class Receiver {
        private static final long TIMEOUT = 5 * 60 * 1000L;
        private static final int MAX_TRANSFERS = 20;
        private final Map<String, Transfer> transfers = new HashMap<>();

        private static final class Transfer {
            int k, length;
            long touched;
            boolean done;
            final Map<Integer, byte[]> packets = new HashMap<>();
        }

        /** The finished data (type byte first) the first time a transfer completes, else null. */
        byte[] accept(String sender, byte[] packet, long now) {
            if (!isFountain(packet) || packet.length < HEADER + 1 || isAck(packet)) return null;
            for (Iterator<Transfer> it = transfers.values().iterator(); it.hasNext(); )
                if (now - it.next().touched > TIMEOUT) it.remove();
            int id = transferId(packet), seed = ((packet[6] & 0xFF) << 8) | (packet[7] & 0xFF);
            int k = packet[8] & 0xFF, length = ((packet[9] & 0xFF) << 8) | (packet[10] & 0xFF);
            if (k < 1 || length < 1 || length > k * BLOCK || blocks(length) != k) return null;
            String key = sender + "\n" + id;
            Transfer transfer = transfers.get(key);
            if (transfer == null) {
                if (transfers.size() >= MAX_TRANSFERS) return null;
                transfer = new Transfer();
                transfer.k = k;
                transfer.length = length;
                transfers.put(key, transfer);
            }
            transfer.touched = now;
            if (transfer.done || transfer.k != k || transfer.length != length || transfer.packets.containsKey(seed)) return null;
            // A sender never needs many more parts than blocks; a stream of junk parts must not fill memory.
            if (transfer.packets.size() >= 2 * k + 8) return null;
            byte[] block = Arrays.copyOfRange(packet, HEADER, HEADER + BLOCK);
            transfer.packets.put(seed, block);
            if (transfer.packets.size() < k) return null;
            byte[] data = decode(transfer, seed(id, 0));
            if (data == null) return null;
            transfer.done = true;
            return data;
        }

        private static byte[] decode(Transfer transfer, int firstSeed) {
            int k = transfer.k;
            List<int[]> sets = new ArrayList<>();
            List<byte[]> payloads = new ArrayList<>();
            for (Map.Entry<Integer, byte[]> entry : transfer.packets.entrySet()) {
                sets.add(indices(entry.getKey(), k, entry.getKey() == firstSeed));
                payloads.add(entry.getValue().clone());
            }
            byte[][] solved = new byte[k][];
            int count = 0;
            boolean progress = true;
            while (progress && count < k) {
                progress = false;
                for (int p = 0; p < sets.size(); p++) {
                    int[] set = sets.get(p);
                    if (set == null) continue;
                    int open = -1, left = 0;
                    for (int index : set) {
                        if (solved[index] == null) { open = index; left++; }
                    }
                    if (left == 1) {
                        byte[] value = payloads.get(p);
                        for (int index : set) if (index != open) xor(value, solved[index]);
                        solved[open] = value;
                        count++;
                        sets.set(p, null);
                        progress = true;
                    } else if (left == 0) sets.set(p, null);
                }
            }
            if (count < k) return null;
            byte[] out = new byte[transfer.length];
            for (int i = 0; i < k; i++) System.arraycopy(solved[i], 0, out, i * BLOCK, Math.min(BLOCK, transfer.length - i * BLOCK));
            return out;
        }

        private static void xor(byte[] target, byte[] source) {
            for (int i = 0; i < target.length; i++) target[i] ^= source[i];
        }
    }
}
