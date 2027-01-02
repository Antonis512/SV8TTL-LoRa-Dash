package org.overmesh.android;

import java.util.*;

/** The database part of RadioRenumber. Plain Java, so tests/radio-renumber-store.cjs can run it against a real SQLite database. */
final class RadioRenumberSql {
    private RadioRenumberSql() {}
    /** IDs go into the SQL as text, so nothing but a node number may pass. */
    private static final String ID="!(?!00000000|ffffffff)[0-9a-f]{8}";

    static boolean valid(String from,String to){return from.matches(ID)&&to.matches(ID)&&!from.equals(to);}

    /** {table, column holding the user's own radio, what makes two rows the same entry, column telling which is newer} */
    private static final String[][] DEVICE_TABLES={
        {"channel_names","node_id","",""},
        {"node_heard","node_id","peer","heard"},
        {"reception_settings","device","",""},
        {"trace_history","node_id","",""},
        {"map_nodes","device","id","position_at"},
        {"map_positions","device","",""},
        {"map_heard","device","",""},
        {"map_items","device","",""},
        {"map_geofence_state","device","",""},
        {"map_route_breaks","device","",""},
        {"map_shared_positions","device","",""},
    };
    /** The radio's own place among the nodes it lists, for its position history. */
    private static final String[][] OWN_ROWS={
        {"map_nodes","device","id","position_at"},
        {"map_positions","device","node",""},
        {"map_heard","device","node",""},
        {"map_geofence_state","device","node",""},
    };

    /** SQL to run in one transaction. Where both IDs have the same entry, the newer one stays; nothing else is removed. */
    static List<String> sql(String from,String to) {
        if(!valid(from,to))throw new IllegalArgumentException("Invalid radio ID");
        String old="'"+from+"'",now="'"+to+"'";
        List<String> all=new ArrayList<>();
        // A message the radio handed over again under its new ID is the same message, not a second one.
        all.add("DELETE FROM messages WHERE radio='mt' AND node_id="+old+" AND own=0 AND packet_id<>0 AND EXISTS(SELECT 1 FROM messages n WHERE n.radio='mt' AND n.node_id="+now+
            " AND n.packet_id=messages.packet_id AND n.own=0 AND n.sender=messages.sender AND n.peer=messages.peer AND n.channel=messages.channel AND n.body=messages.body AND n.reaction=messages.reaction)");
        all.add("UPDATE messages SET node_id="+now+" WHERE radio='mt' AND node_id="+old);
        // These two tables have no column for the radio's family.
        all.add("UPDATE signal_history SET node_id="+now+" WHERE node_id="+old);
        all.add("UPDATE mt_usage SET device="+now+" WHERE device="+old);
        for(String[] t:DEVICE_TABLES)move(all,t[0],"radio='mt' AND "+t[1]+"=",t[1],t[2],t[3],old,now);
        for(String[] t:OWN_ROWS)move(all,t[0],"radio='mt' AND "+t[1]+"="+now+" AND "+t[2]+"=",t[2],"",t[3],old,now);
        move(all,"geofence_node_settings","radio='mt' AND node=","node","","edited",old,now);
        all.add("UPDATE known_radios SET address=(SELECT o.address FROM known_radios o WHERE o.radio='mt' AND o.id="+old+") WHERE radio='mt' AND id="+now+" AND address='' AND EXISTS(SELECT 1 FROM known_radios o WHERE o.radio='mt' AND o.id="+old+")");
        all.add("UPDATE OR IGNORE known_radios SET id="+now+" WHERE radio='mt' AND id="+old);
        all.add("DELETE FROM known_radios WHERE radio='mt' AND id="+old);
        return all;
    }
    private static void move(List<String> all,String table,String where,String column,String same,String newer,String old,String now) {
        if(!newer.isEmpty())all.add("DELETE FROM "+table+" WHERE "+where+now+" AND EXISTS(SELECT 1 FROM (SELECT * FROM "+table+" WHERE "+where+old+") o WHERE "+
            (same.isEmpty()?"":"o."+same+"="+table+"."+same+" AND ")+"o."+newer+">"+table+"."+newer+")");
        all.add("UPDATE OR IGNORE "+table+" SET "+column+"="+now+" WHERE "+where+old);
        all.add("DELETE FROM "+table+" WHERE "+where+old);
    }
}
