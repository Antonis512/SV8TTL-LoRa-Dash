package org.overmesh.android;

import java.nio.charset.StandardCharsets;

/**
 * Reads the Meshtastic ATAK plugin payload (port 72), so positions and chat
 * from ATAK users on the mesh show in this app ("compatible with ATAK").
 * Written from the field numbers of the public Meshtastic TAKPacket schema
 * (contact 2: callsign 1; group 3: team 2; pli 5: latitude_i 1,
 * longitude_i 2; chat 6: message 1, to 2). No schema files are copied.
 * The radio firmware expands compressed packets before handing them to the
 * phone; a packet still marked compressed is not read.
 */
final class TakPacket {
    boolean compressed, position;
    String callsign = "", message = "", to = "";
    double latitude, longitude;
    int team;

    static TakPacket parse(byte[] body) {
        try {
            TakPacket packet = new TakPacket();
            ProtoWire.Reader reader = new ProtoWire.Reader(body);
            while (reader.next()) {
                if (reader.field == 1) packet.compressed = reader.number() != 0;
                else if (reader.field == 2) {
                    ProtoWire.Reader contact = new ProtoWire.Reader(reader.bytes());
                    while (contact.next()) {
                        if (contact.field == 1) packet.callsign = text(contact.bytes());
                        else contact.skip();
                    }
                } else if (reader.field == 3) {
                    ProtoWire.Reader group = new ProtoWire.Reader(reader.bytes());
                    while (group.next()) {
                        if (group.field == 2) packet.team = (int) group.number();
                        else group.skip();
                    }
                } else if (reader.field == 5) {
                    ProtoWire.Reader pli = new ProtoWire.Reader(reader.bytes());
                    int lat = 0, lon = 0;
                    while (pli.next()) {
                        if (pli.field == 1) lat = (int) pli.number();
                        else if (pli.field == 2) lon = (int) pli.number();
                        else pli.skip();
                    }
                    packet.latitude = lat / 1e7;
                    packet.longitude = lon / 1e7;
                    packet.position = (lat != 0 || lon != 0) && MapData.valid(packet.latitude, packet.longitude);
                } else if (reader.field == 6) {
                    ProtoWire.Reader chat = new ProtoWire.Reader(reader.bytes());
                    while (chat.next()) {
                        if (chat.field == 1) packet.message = text(chat.bytes());
                        else if (chat.field == 2) packet.to = text(chat.bytes());
                        else chat.skip();
                    }
                } else reader.skip();
            }
            return packet;
        } catch (RuntimeException error) {
            return null;
        }
    }

    /** The name to show: the ATAK callsign, or "ATAK" when there is none. */
    String name() {
        return callsign.isEmpty() ? "ATAK" : callsign;
    }

    private static String text(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8).replaceAll("\\p{Cntrl}", " ").trim();
    }
}
