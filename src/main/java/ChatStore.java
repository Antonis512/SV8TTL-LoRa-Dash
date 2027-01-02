package org.overmesh.android;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Phone-local history partitioned by the radio's own stable identity. */
final class ChatStore extends SQLiteOpenHelper {
    static final class Message {
        final long id, receivedAt;
        long packetId,replyId;
        boolean reaction;
        /** "sf" when a Meshtastic Store & Forward server replayed it, else "". */
        String via="";
        final String radio, nodeId, sender, text, time, delivery, peer, paths;
        final int channel, hops, heardRepeats;
        final boolean own, unread;
        Message(long id, String radio, String nodeId, int channel, String sender, String text,
                String time, long receivedAt, boolean own, String delivery, String peer, boolean unread, int hops, int heardRepeats, String paths) {
            this.id=id; this.radio=radio; this.nodeId=nodeId; this.channel=channel;
            this.sender=sender; this.text=text; this.time=time; this.receivedAt=receivedAt;
            this.own=own; this.delivery=delivery; this.peer=peer; this.unread=unread; this.hops=hops; this.heardRepeats=heardRepeats;this.paths=paths;
        }
    }
    static final class KnownRadio {
        final String radio, id, name, address;
        final long lastSeen;
        KnownRadio(String radio, String id, String name, String address, long lastSeen) {
            this.radio=radio; this.id=id; this.name=name; this.address=address; this.lastSeen=lastSeen;
        }
    }
    static final class SavedChannel {
        final int index;
        final String name;
        SavedChannel(int index, String name) { this.index=index; this.name=name; }
    }
    ChatStore(Context context) { super(context, "chat-history.db", null, 31); setWriteAheadLoggingEnabled(true); }
    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE messages (id INTEGER PRIMARY KEY AUTOINCREMENT, radio TEXT NOT NULL, " +
                "node_id TEXT NOT NULL DEFAULT '', channel INTEGER NOT NULL, sender TEXT NOT NULL, " +
                "body TEXT NOT NULL, time TEXT NOT NULL, received_at INTEGER NOT NULL DEFAULT 0, " +
                "own INTEGER NOT NULL, delivery TEXT NOT NULL, peer TEXT NOT NULL DEFAULT '', unread INTEGER NOT NULL DEFAULT 0, hops INTEGER NOT NULL DEFAULT -1, heard_repeats INTEGER NOT NULL DEFAULT -1, paths TEXT NOT NULL DEFAULT '[]', packet_id INTEGER NOT NULL DEFAULT 0, reply_id INTEGER NOT NULL DEFAULT 0, reaction INTEGER NOT NULL DEFAULT 0, via TEXT NOT NULL DEFAULT '')");
        db.execSQL("CREATE INDEX messages_node ON messages(radio,node_id,channel,id)");
        createPacketIndex(db);
        createUsageHistory(db);
        addUsageSegments(db);
        createRadioTables(db);
        addRadioNameFreshness(db);
        addHeardSettings(db);
        createHistoryIndex(db);
        createSignalHistory(db);
        createTraceHistory(db);
        createReceptionSettings(db);
        createLogTable(db);
        createMapTables(db);
        MapLocationHistory.create(db);
        addMapPositionMetadata(db);
        ContactsStore.create(db);
        createGeofenceAlerts(db);
        createGeofenceNodeSettings(db);
    }
    private void createUsageHistory(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE mt_usage(device TEXT NOT NULL,time INTEGER NOT NULL,air REAL,channel REAL)");
        db.execSQL("CREATE INDEX mt_usage_time ON mt_usage(device,time)");
    }
    private void addUsageSegments(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE mt_usage ADD COLUMN segment TEXT NOT NULL DEFAULT ''");
    }
    void saveUsage(String device,long time,Float air,Float channel,String segment) {
        ContentValues values=new ContentValues();
        values.put("device",device);values.put("time",time);
        values.put("air",air);values.put("channel",channel);
        values.put("segment",segment);
        getWritableDatabase().insertOrThrow("mt_usage",null,values);
    }
    org.json.JSONArray usageDevices() {
        org.json.JSONArray result=new org.json.JSONArray();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT DISTINCT device FROM mt_usage ORDER BY device",null)){
            while(c.moveToNext())result.put(c.getString(0));
        }
        return result;
    }
    org.json.JSONArray usageHistory(String device,long start,long end,boolean graph,int page) {
        org.json.JSONArray result=new org.json.JSONArray();
        if(start<0 || end<start || page<0)return result;
        String filter=" FROM mt_usage WHERE device=? AND time BETWEEN ? AND ?";
        // Bucket within continuous runs, never across reconnects or missing samples.
        long bucket=(end-start)/360+1;
        String sql=graph ? "SELECT time,air,channel,segment"+filter+" ORDER BY time,rowid"
                : "SELECT time,air,channel"+filter+" ORDER BY time DESC,rowid DESC LIMIT 101 OFFSET "+(100L*page);
        try(Cursor c=getReadableDatabase().rawQuery(sql,new String[]{device,String.valueOf(start),String.valueOf(end)})){
            long first=0,last=0,bin=-1,run=0;
            String segment=null;
            double airSum=0,channelSum=0;
            int airCount=0,channelCount=0;
            boolean pending=false,airMissing=false,channelMissing=false;
            while(c.moveToNext()) {
                if(graph) {
                    long time=c.getLong(0),nextBin=(time-start)/bucket;
                    boolean gap=pending && (!c.getString(3).equals(segment) || time-last>900000 ||
                            airMissing!=c.isNull(1) || channelMissing!=c.isNull(2));
                    if(pending && (gap || nextBin!=bin)) {
                        result.put(usageBucket(first,last,airSum,airCount,channelSum,channelCount,run));
                        airSum=channelSum=0;airCount=channelCount=0;pending=false;
                    }
                    if(gap)run++;
                    if(!pending){first=time;bin=nextBin;pending=true;}
                    last=time;segment=c.getString(3);airMissing=c.isNull(1);channelMissing=c.isNull(2);
                    if(!airMissing){airSum+=c.getDouble(1);airCount++;}
                    if(!channelMissing){channelSum+=c.getDouble(2);channelCount++;}
                    continue;
                }
                org.json.JSONArray row=new org.json.JSONArray().put(c.getLong(0));
                for(int i=1;i<=2;i++)row.put(c.isNull(i)?org.json.JSONObject.NULL:(Object)c.getDouble(i));
                result.put(row);
            }
            if(graph && pending)result.put(usageBucket(first,last,airSum,airCount,channelSum,channelCount,run));
        }
        return result;
    }
    private org.json.JSONArray usageBucket(long first,long last,double air,int airCount,double channel,int channelCount,long run) {
        return new org.json.JSONArray().put(first)
                .put(airCount==0?org.json.JSONObject.NULL:(Object)(air/airCount))
                .put(channelCount==0?org.json.JSONObject.NULL:(Object)(channel/channelCount)).put(run).put(last);
    }
    private void createHistoryIndex(SQLiteDatabase db) {
        db.execSQL("CREATE INDEX IF NOT EXISTS messages_history ON messages(radio,node_id,peer,channel,received_at,id)");
        db.execSQL("CREATE TABLE IF NOT EXISTS pending_backup_settings(id INTEGER PRIMARY KEY,body TEXT NOT NULL)");
    }
    private void createRadioTables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS node_heard (radio TEXT NOT NULL,node_id TEXT NOT NULL,peer TEXT NOT NULL,heard INTEGER NOT NULL,PRIMARY KEY(radio,node_id,peer))");
        db.execSQL("CREATE TABLE IF NOT EXISTS known_radios (radio TEXT NOT NULL, id TEXT NOT NULL, " +
                "name TEXT NOT NULL, address TEXT NOT NULL DEFAULT '', last_seen INTEGER NOT NULL, PRIMARY KEY(radio,id))");
        db.execSQL("CREATE TABLE IF NOT EXISTS channel_names (radio TEXT NOT NULL, node_id TEXT NOT NULL, " +
                "channel INTEGER NOT NULL, name TEXT NOT NULL, PRIMARY KEY(radio,node_id,channel))");
    }
    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if(oldVersion<24)MapLocationHistory.create(db);
        if(oldVersion<20)createUsageHistory(db);
        if(oldVersion<21)addUsageSegments(db);
        if(oldVersion<22)createGeofenceNodeSettings(db);
        if(oldVersion<18)createGeofenceAlerts(db);
        if(oldVersion<17)ContactsStore.create(db);
        if(oldVersion<15)createMapTables(db);
        if(oldVersion<14)createLogTable(db);
        if(oldVersion<13)createSignalHistory(db);
        if(oldVersion<10) db.execSQL("ALTER TABLE messages ADD COLUMN reaction INTEGER NOT NULL DEFAULT 0");
        if(oldVersion<9) {
            createRadioTables(db);
            db.execSQL("ALTER TABLE messages ADD COLUMN packet_id INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE messages ADD COLUMN reply_id INTEGER NOT NULL DEFAULT 0");
        }
        if (oldVersion < 2) db.execSQL("ALTER TABLE messages ADD COLUMN peer TEXT NOT NULL DEFAULT ''");
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE messages ADD COLUMN node_id TEXT NOT NULL DEFAULT ''");
            db.execSQL("ALTER TABLE messages ADD COLUMN received_at INTEGER NOT NULL DEFAULT 0");
            db.execSQL("CREATE INDEX messages_node ON messages(radio,node_id,channel,id)");
            createRadioTables(db);
            db.execSQL("INSERT OR IGNORE INTO known_radios(radio,id,name,address,last_seen) " +
                    "SELECT radio,'','Unassigned legacy history','',0 FROM messages GROUP BY radio");
        }
        if (oldVersion < 4) db.execSQL("ALTER TABLE messages ADD COLUMN unread INTEGER NOT NULL DEFAULT 0");
        if (oldVersion < 5) {
            db.execSQL("DELETE FROM messages WHERE node_id=''");
            db.execSQL("DELETE FROM known_radios WHERE id=''");
        }
        if (oldVersion < 8) db.execSQL("ALTER TABLE messages ADD COLUMN paths TEXT NOT NULL DEFAULT '[]'");
        if (oldVersion < 7) db.execSQL("ALTER TABLE messages ADD COLUMN heard_repeats INTEGER NOT NULL DEFAULT -1");
        if (oldVersion < 6) db.execSQL("ALTER TABLE messages ADD COLUMN hops INTEGER NOT NULL DEFAULT -1");
        if (oldVersion < 11) createHistoryIndex(db);
        if (oldVersion < 12) db.execSQL("CREATE TABLE IF NOT EXISTS pending_backup_settings(id INTEGER PRIMARY KEY,body TEXT NOT NULL)");
        if(oldVersion<16)addHeardSettings(db);
        if(oldVersion<19)addMapPositionMetadata(db);
        if(oldVersion<25)addRadioNameFreshness(db);
        if(oldVersion<26)addMapItemMeta(db);
        if(oldVersion<27)repairUntimedReplays(db);
        if(oldVersion<28)repairMeshCoreTimes(db);
        if(oldVersion<29)db.execSQL("ALTER TABLE messages ADD COLUMN via TEXT NOT NULL DEFAULT ''");
        if(oldVersion<30)createTraceHistory(db);
        if(oldVersion<31)createReceptionSettings(db);
    }
    /**
     * MeshCore messages were saved under the sender's clock. A sender without a set clock put them before
     * 2020 (start of history) or ahead of the phone (stuck at the end). Rows are saved in arrival order,
     * so the latest real time saved before such a row is the best guess for when it arrived.
     */
    private void repairMeshCoreTimes(SQLiteDatabase db) {
        long now=System.currentTimeMillis()/1000;
        String before="(SELECT MAX(b.received_at) FROM messages b WHERE b.radio=messages.radio AND b.node_id=messages.node_id AND b.id<messages.id "+
                "AND b.received_at>="+MessageTime.EARLIEST+" AND b.received_at<="+now+")";
        db.execSQL("UPDATE messages SET received_at=COALESCE("+before+","+now+") WHERE radio='mc' AND own=0 "+
                "AND (received_at<"+MessageTime.EARLIEST+" OR received_at>"+(now+MessageTime.LIVE_SKEW)+")");
    }
    /** The newest message time among the latest saved messages of this radio, never later than now; 0 when none. */
    long latestMessageTime(String radio,String nodeId,long now) {
        try(Cursor c=getReadableDatabase().rawQuery("SELECT MAX(received_at) FROM (SELECT received_at FROM messages WHERE radio=? AND node_id=? "+
                "AND received_at<=? ORDER BY id DESC LIMIT 200)",new String[]{radio,nodeId,Long.toString(now)})){return c.moveToFirst()?c.getLong(0):0;}
    }
    private void createPacketIndex(SQLiteDatabase db) {
        db.execSQL("CREATE INDEX IF NOT EXISTS messages_packet ON messages(radio,node_id,packet_id)");
    }
    /**
     * Meshtastic messages saved without a time (often Store & Forward replays) sat before all history.
     * Drop repeat copies of the same packet, and move a reply to the time of the message it answers.
     */
    private void repairUntimedReplays(SQLiteDatabase db) {
        createPacketIndex(db);
        db.execSQL("DELETE FROM messages WHERE radio='mt' AND own=0 AND reaction=0 AND received_at<"+MessageTime.EARLIEST+" AND packet_id<>0 "+
                "AND EXISTS(SELECT 1 FROM messages o WHERE o.radio=messages.radio AND o.node_id=messages.node_id AND o.packet_id=messages.packet_id "+
                "AND o.sender=messages.sender AND o.body=messages.body AND o.own=0 AND o.reaction=0 AND o.id<messages.id)");
        db.execSQL("UPDATE messages SET received_at=(SELECT MAX(r.received_at) FROM messages r WHERE r.radio=messages.radio AND r.node_id=messages.node_id "+
                "AND r.packet_id=messages.reply_id AND r.reaction=0) WHERE radio='mt' AND own=0 AND received_at<"+MessageTime.EARLIEST+" AND reply_id<>0 "+
                "AND (SELECT MAX(r.received_at) FROM messages r WHERE r.radio=messages.radio AND r.node_id=messages.node_id "+
                "AND r.packet_id=messages.reply_id AND r.reaction=0)>="+MessageTime.EARLIEST);
        // Any other untimed message: rows are saved in arrival order, so the latest time saved before it is the best guess.
        String before="(SELECT MAX(b.received_at) FROM messages b WHERE b.radio=messages.radio AND b.node_id=messages.node_id AND b.id<messages.id)";
        db.execSQL("UPDATE messages SET received_at="+before+" WHERE radio='mt' AND own=0 AND received_at<"+MessageTime.EARLIEST+" AND "+before+">="+MessageTime.EARLIEST);
    }
    /** When the message with this packet id was saved, or 0 when it is not saved. */
    long packetTime(String radio,String nodeId,long packetId) {
        if(packetId==0)return 0;
        try(Cursor c=getReadableDatabase().rawQuery("SELECT MAX(received_at) FROM messages WHERE radio=? AND node_id=? AND packet_id=? AND reaction=0",new String[]{radio,nodeId,Long.toString(packetId)})){return c.moveToFirst()?c.getLong(0):0;}
    }
    /** True when this sender's message with this packet id is already saved (a repeat Store & Forward replay). */
    boolean hasIncomingPacket(String radio,String nodeId,String sender,long packetId) {
        if(packetId==0)return false;
        try(Cursor c=getReadableDatabase().rawQuery("SELECT id FROM messages WHERE radio=? AND node_id=? AND packet_id=? AND sender=? AND own=0 AND reaction=0 LIMIT 1",new String[]{radio,nodeId,Long.toString(packetId),sender})){return c.moveToFirst();}
    }
    private void addMapItemMeta(SQLiteDatabase db) {
        // createMapTables already adds the column when a very old database gets its map tables now.
        try(Cursor c=db.rawQuery("PRAGMA table_info(map_items)",null)){while(c.moveToNext())if("meta".equals(c.getString(1)))return;}
        db.execSQL("ALTER TABLE map_items ADD COLUMN meta TEXT NOT NULL DEFAULT '{}'");
    }
    private void addRadioNameFreshness(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE known_radios ADD COLUMN name_observed_at INTEGER NOT NULL DEFAULT 0");
        db.execSQL("UPDATE known_radios SET name_observed_at=last_seen");
    }
    boolean updateKnownRadioName(String radio,String id,String name,long observedAt) {
        if(name==null||name.trim().isEmpty()||observedAt<=0||observedAt>System.currentTimeMillis()+300000)return false;
        if("mc".equals(radio)&&id.matches("[a-fA-F0-9]{12}")) {
            for(KnownRadio known:radios())if(known.radio.equals(radio)&&known.id.length()==64&&known.id.regionMatches(true,0,id,0,12)){id=known.id;break;}
        }
        ContentValues v=new ContentValues();v.put("name",name.trim());v.put("name_observed_at",observedAt);
        // Hearing a remembered radio does not change its address or last connection time.
        return getWritableDatabase().update("known_radios",v,"radio=? AND id=? AND name_observed_at<?",
                new String[]{radio,id,Long.toString(observedAt)})>0;
    }
    private void addMapPositionMetadata(SQLiteDatabase db) {
        for(String table:new String[]{"map_nodes","map_positions"}) {
            java.util.Set<String> existing=new java.util.HashSet<>();
            try(Cursor c=db.rawQuery("PRAGMA table_info("+table+")",null)){while(c.moveToNext())existing.add(c.getString(1));}
            for(String column:new String[]{"position_time","gps_time","position_received","precision_bits","position_source"})
                if(!existing.contains(column))db.execSQL("ALTER TABLE "+table+" ADD COLUMN "+column+
                        (column.equals("position_source")?" TEXT NOT NULL DEFAULT 'legacy'":" INTEGER NOT NULL DEFAULT 0"));
        }
    }
    private void addHeardSettings(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE node_heard ADD COLUMN settings TEXT NOT NULL DEFAULT ''");
    }
    /** Which LoRa settings each of the user's radios had, and from when (seconds). A node has the settings of the radio that heard it. */
    private void createReceptionSettings(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS reception_settings(radio TEXT NOT NULL,device TEXT NOT NULL,since INTEGER NOT NULL,settings TEXT NOT NULL,PRIMARY KEY(radio,device,since))");
    }
    /**
     * Remember the radio's settings and give them to its nodes saved without any.
     * since=0: these settings were seen at an unknown time, after everything already recorded.
     */
    void recordReceptionSettings(String radio,String device,String settings,long since) {
        if(device.isEmpty()||settings.isEmpty())return;
        String[] args={radio,device};
        SQLiteDatabase db=getWritableDatabase();db.beginTransactionNonExclusive();
        try {
            String last="";long lastSince=0;
            try(Cursor c=db.rawQuery("SELECT settings,since FROM reception_settings WHERE radio=? AND device=? ORDER BY since DESC LIMIT 1",args)){
                if(c.moveToFirst()){last=c.getString(0);lastSince=c.getLong(1);}
            }
            long evidence=lastSince;
            // First time: receptions saved with their settings show what the radio used before.
            if(last.isEmpty())try(Cursor c=db.rawQuery("SELECT heard,settings FROM node_heard WHERE radio=? AND node_id=? AND settings NOT IN ('','"+ReceptionSettings.MQTT+"') ORDER BY heard",args)){
                while(c.moveToNext()){
                    evidence=c.getLong(0);
                    if(!c.getString(1).equals(last)){last=c.getString(1);insertReceptionSettings(db,radio,device,evidence,last);}
                }
            }
            if(!settings.equals(last))insertReceptionSettings(db,radio,device,since>0?since:evidence+1,settings);
            db.execSQL("UPDATE node_heard SET settings=COALESCE("+
                    "(SELECT s.settings FROM reception_settings s WHERE s.radio=node_heard.radio AND s.device=node_heard.node_id AND s.since<=node_heard.heard ORDER BY s.since DESC LIMIT 1),"+
                    "(SELECT s.settings FROM reception_settings s WHERE s.radio=node_heard.radio AND s.device=node_heard.node_id ORDER BY s.since LIMIT 1),'') "+
                    "WHERE settings='' AND radio=? AND node_id=?",args);
            db.setTransactionSuccessful();
        } finally {db.endTransaction();}
    }
    private void insertReceptionSettings(SQLiteDatabase db,String radio,String device,long since,String settings) {
        ContentValues v=new ContentValues();v.put("radio",radio);v.put("device",device);v.put("since",since);v.put("settings",settings);
        db.insertWithOnConflict("reception_settings",null,v,SQLiteDatabase.CONFLICT_REPLACE);
    }
    /** The radio's settings at that time; before the first known ones, the first known ones. Empty only if never known. */
    String receptionSettings(String radio,String device,long seconds) {
        try(Cursor c=getReadableDatabase().rawQuery("SELECT settings FROM reception_settings WHERE radio=? AND device=? "+
                "ORDER BY since<=CAST(? AS INTEGER) DESC,CASE WHEN since<=CAST(? AS INTEGER) THEN -since ELSE since END LIMIT 1",
                new String[]{radio,device,Long.toString(seconds),Long.toString(seconds)})){return c.moveToFirst()?c.getString(0):"";}
    }
    private void createGeofenceNodeSettings(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS geofence_node_settings(radio TEXT NOT NULL,node TEXT NOT NULL,excluded INTEGER NOT NULL,edited INTEGER NOT NULL,PRIMARY KEY(radio,node))");
    }
    private void createGeofenceAlerts(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS map_alerts(id TEXT PRIMARY KEY,time INTEGER NOT NULL,body TEXT NOT NULL)");
    }
    private void createMapTables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS map_nodes(radio TEXT NOT NULL,device TEXT NOT NULL,id TEXT NOT NULL,name TEXT NOT NULL DEFAULT '',role TEXT NOT NULL DEFAULT '',lat REAL,lon REAL,position_at INTEGER NOT NULL DEFAULT 0,PRIMARY KEY(radio,device,id))");
        db.execSQL("CREATE TABLE IF NOT EXISTS map_positions(id INTEGER PRIMARY KEY AUTOINCREMENT,radio TEXT NOT NULL,device TEXT NOT NULL,node TEXT NOT NULL,lat REAL NOT NULL,lon REAL NOT NULL,reported_at INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS map_positions_node ON map_positions(radio,device,node,reported_at)");
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS map_positions_unique ON map_positions(radio,device,node,lat,lon,reported_at)");
        db.execSQL("CREATE TABLE IF NOT EXISTS map_heard(id INTEGER PRIMARY KEY AUTOINCREMENT,radio TEXT NOT NULL,device TEXT NOT NULL,node TEXT NOT NULL,heard_at INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS map_heard_node ON map_heard(radio,device,node,heard_at)");
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS map_heard_unique ON map_heard(radio,device,node,heard_at)");
        db.execSQL("CREATE TABLE IF NOT EXISTS map_items(id TEXT PRIMARY KEY,kind TEXT NOT NULL,title TEXT NOT NULL,description TEXT NOT NULL,geometry TEXT NOT NULL,enabled INTEGER NOT NULL,radio TEXT NOT NULL DEFAULT '',device TEXT NOT NULL DEFAULT '',channel INTEGER NOT NULL DEFAULT -1,created INTEGER NOT NULL,edited INTEGER NOT NULL,meta TEXT NOT NULL DEFAULT '{}')");
        db.execSQL("CREATE TABLE IF NOT EXISTS map_geofence_state(item TEXT NOT NULL,radio TEXT NOT NULL,device TEXT NOT NULL,node TEXT NOT NULL,inside INTEGER NOT NULL,PRIMARY KEY(item,radio,device,node))");
    }
    private void createLogTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS log_items(id TEXT PRIMARY KEY,kind TEXT NOT NULL,title TEXT NOT NULL,body TEXT NOT NULL,categories TEXT NOT NULL,created INTEGER NOT NULL,edited INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS log_items_kind ON log_items(kind,edited)");
        db.execSQL("INSERT OR IGNORE INTO log_items(id,kind,title,body,categories,created,edited) VALUES ('starter-daily-note','template','Daily Note','What happened:\nDetails:\nFollow-up:','[]',strftime('%s','now')*1000,strftime('%s','now')*1000)");
    }
    org.json.JSONArray logItems() throws org.json.JSONException {
        org.json.JSONArray result=new org.json.JSONArray();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT id,kind,title,body,categories,created,edited FROM log_items",null)) {
            while(c.moveToNext())result.put(new org.json.JSONObject().put("id",c.getString(0)).put("kind",c.getString(1)).put("title",c.getString(2)).put("body",c.getString(3)).put("categories",new org.json.JSONArray(c.getString(4))).put("created",c.getLong(5)).put("edited",c.getLong(6)));
        }
        return result;
    }
    void putLogItem(org.json.JSONObject item,boolean imported) throws org.json.JSONException {
        String id=item.getString("id"),kind=item.getString("kind"),title=item.getString("title").trim(),body=item.optString("body","");
        if(!id.matches("[a-zA-Z0-9-]{1,80}")||!java.util.Arrays.asList("note","category","template","templateCategory").contains(kind)||title.isEmpty()||title.length()>200||body.length()>200000)throw new org.json.JSONException("Invalid Log item");
        org.json.JSONArray categories=item.optJSONArray("categories");if(categories==null)categories=new org.json.JSONArray();
        if(categories.length()>100)throw new org.json.JSONException("Too many categories");
        for(int i=0;i<categories.length();i++)if(!categories.getString(i).matches("[a-zA-Z0-9-]{1,80}"))throw new org.json.JSONException("Invalid category ID");
        long created=item.optLong("created",System.currentTimeMillis()),edited=item.optLong("edited",created);
        if(created<0||edited<0)throw new org.json.JSONException("Invalid Log date");
        SQLiteDatabase db=getWritableDatabase();
        if(imported)try(Cursor c=db.rawQuery("SELECT edited FROM log_items WHERE id=?",new String[]{id})){if(c.moveToFirst()&&c.getLong(0)>=edited)return;}
        ContentValues v=new ContentValues();v.put("id",id);v.put("kind",kind);v.put("title",title);v.put("body",body);v.put("categories",categories.toString());v.put("created",created);v.put("edited",edited);
        db.insertWithOnConflict("log_items",null,v,SQLiteDatabase.CONFLICT_REPLACE);
    }
    void deleteLogItems(org.json.JSONArray ids) throws org.json.JSONException {
        if(ids.length()>100000)throw new org.json.JSONException("Too many Log items");
        java.util.Set<String> deleting=new java.util.HashSet<>();
        for(int i=0;i<ids.length();i++){
            String id=ids.getString(i);
            if(!id.matches("[a-zA-Z0-9-]{1,80}"))throw new org.json.JSONException("Invalid Log item ID");
            deleting.add(id);
        }
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try {
            java.util.Set<String> categories=new java.util.HashSet<>();
            for(String id:deleting)try(Cursor c=db.rawQuery("SELECT kind FROM log_items WHERE id=?",new String[]{id})){
                if(c.moveToFirst()&&(c.getString(0).equals("category")||c.getString(0).equals("templateCategory")))categories.add(id);
            }
            if(!categories.isEmpty()){
                java.util.Map<String,String> updated=new java.util.LinkedHashMap<>();
                try(Cursor c=db.rawQuery("SELECT id,categories FROM log_items WHERE kind IN ('note','template')",null)){
                    while(c.moveToNext()){
                        if(deleting.contains(c.getString(0)))continue;
                        org.json.JSONArray old=new org.json.JSONArray(c.getString(1)),kept=new org.json.JSONArray();
                        for(int i=0;i<old.length();i++)if(!categories.contains(old.getString(i)))kept.put(old.getString(i));
                        if(kept.length()!=old.length())updated.put(c.getString(0),kept.toString());
                    }
                }
                for(java.util.Map.Entry<String,String> entry:updated.entrySet()){
                    ContentValues values=new ContentValues();values.put("categories",entry.getValue());values.put("edited",System.currentTimeMillis());
                    db.update("log_items",values,"id=?",new String[]{entry.getKey()});
                }
            }
            for(String id:deleting)db.delete("log_items","id=?",new String[]{id});
            db.setTransactionSuccessful();
        }
        finally{db.endTransaction();}
    }
    void forgetNode(String radio,String peer,String senderName) {
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try {
            db.delete("messages","radio=? AND (peer=? OR sender=? OR (own=0 AND sender='MeshCore' AND ?<>'' AND substr(body,1,length(?)+2)=? || ': '))",
                    new String[]{radio,peer,peer,senderName,senderName,senderName});
            db.delete("node_heard","radio=? AND peer=?",new String[]{radio,peer});
            db.delete("map_nodes","radio=? AND id=?",new String[]{radio,peer});
            db.delete("map_shared_positions","radio=? AND sender=?",new String[]{radio,peer});
            for(String table:new String[]{"map_positions","map_heard","map_geofence_state"})
                db.delete(table,"radio=? AND node=?",new String[]{radio,peer});
            db.delete("signal_history","peer=? AND "+("mc".equals(radio)?"node_id LIKE 'mc:%'":"node_id NOT LIKE 'mc:%'"),new String[]{peer});
            db.delete("trace_history","radio=? AND peer=?",new String[]{radio,peer});
            db.setTransactionSuccessful();
        } finally {db.endTransaction();}
    }
    private void createSignalHistory(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS signal_history(id INTEGER PRIMARY KEY AUTOINCREMENT,node_id TEXT NOT NULL,peer TEXT NOT NULL,body TEXT NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS signal_peer ON signal_history(node_id,peer,id)");
    }
    void saveSignal(String ownId,String peer,String body) {
        if(ownId.isEmpty())return;
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try {
            ContentValues values=new ContentValues();values.put("node_id",ownId);values.put("peer",peer);values.put("body",body);
            db.insertOrThrow("signal_history",null,values);
            db.execSQL("DELETE FROM signal_history WHERE node_id=? AND peer=? AND id NOT IN (SELECT id FROM signal_history WHERE node_id=? AND peer=? ORDER BY id DESC LIMIT 1000)",new Object[]{ownId,peer,ownId,peer});
            db.setTransactionSuccessful();
        } finally {db.endTransaction();}
    }
    org.json.JSONArray signals(String ownId,String peer) {
        org.json.JSONArray rows=new org.json.JSONArray();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT body FROM signal_history WHERE node_id=? AND peer=? ORDER BY id DESC LIMIT 1000",new String[]{ownId,peer})) {
            while(c.moveToNext())try{rows.put(new org.json.JSONObject(c.getString(0)));}catch(org.json.JSONException ignored){}
        }
        return rows;
    }
    /** The user's own Meshtastic radios that have saved readings of this node. */
    List<String> signalReceivers(String peer) {
        List<String> ids=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT DISTINCT node_id FROM signal_history WHERE peer=? AND node_id NOT LIKE 'mc:%'",new String[]{peer})) {while(c.moveToNext())ids.add(c.getString(0));}
        return ids;
    }
    Map<String,org.json.JSONObject> latestSignals(String ownId) {
        Map<String,org.json.JSONObject> rows=new java.util.HashMap<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT peer,body FROM signal_history WHERE id IN (SELECT MAX(id) FROM signal_history WHERE node_id=? GROUP BY peer)",new String[]{ownId})) {
            while(c.moveToNext())try{rows.put(c.getString(0),new org.json.JSONObject(c.getString(1)));}catch(org.json.JSONException ignored){}
        }
        return rows;
    }
    void clearSignalFields(String ownId,String peer,boolean statistics) {
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try(Cursor c=db.rawQuery("SELECT id,body FROM signal_history WHERE node_id=? AND peer=?",new String[]{ownId,peer})) {
            while(c.moveToNext())try {
                org.json.JSONObject row=new org.json.JSONObject(c.getString(1));
                if(statistics)row.remove("stats");
                else {row.remove("snr");row.remove("rssi");}
                String[] id={Long.toString(c.getLong(0))};
                if(row.optString("stats").isEmpty()&&!row.has("snr")&&!row.has("rssi"))db.delete("signal_history","id=?",id);
                else {ContentValues values=new ContentValues();values.put("body",row.toString());db.update("signal_history",values,"id=?",id);}
            } catch(org.json.JSONException ignored){}
            db.setTransactionSuccessful();
        } finally {db.endTransaction();}
    }
    void clearSignals(String ownId,String peer) {getWritableDatabase().delete("signal_history","node_id=? AND peer=?",new String[]{ownId,peer});}
    /** Finished traceroutes (MT) and path discoveries (MC): one row per request, answered or not. time = when it was sent. */
    private void createTraceHistory(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS trace_history(id INTEGER PRIMARY KEY AUTOINCREMENT,radio TEXT NOT NULL,node_id TEXT NOT NULL,peer TEXT NOT NULL,time INTEGER NOT NULL,body TEXT NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS trace_peer ON trace_history(radio,node_id,peer,time)");
    }
    static final int TRACE_LIMIT=1000, TRACE_PAGE=500;
    void saveTrace(String radio,String nodeId,String peer,long time,String body) {
        if(nodeId.isEmpty()||peer.isEmpty())return;
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try {
            ContentValues values=new ContentValues();values.put("radio",radio);values.put("node_id",nodeId);values.put("peer",peer);values.put("time",time);values.put("body",body);
            db.insertOrThrow("trace_history",null,values);
            db.execSQL("DELETE FROM trace_history WHERE radio=? AND node_id=? AND peer=? AND id NOT IN (SELECT id FROM trace_history WHERE radio=? AND node_id=? AND peer=? ORDER BY time DESC,id DESC LIMIT "+TRACE_LIMIT+")",
                    new Object[]{radio,nodeId,peer,radio,nodeId,peer});
            db.setTransactionSuccessful();
        } finally {db.endTransaction();}
    }
    /** An empty radio selects every saved node; an empty nodeId selects one node as traced by all of the user's radios. */
    private static String traceFilter(String radio,String nodeId) {
        return "time BETWEEN ? AND ?"+(radio.isEmpty()?"":" AND radio=? AND peer=?"+(nodeId.isEmpty()?"":" AND node_id=?"));
    }
    private static String[] traceArgs(String radio,String nodeId,String peer,long start,long end) {
        String from=Long.toString(start),to=Long.toString(end);
        return radio.isEmpty()?new String[]{from,to}:nodeId.isEmpty()?new String[]{from,to,radio,peer}:new String[]{from,to,radio,peer,nodeId};
    }
    int traceCount(String radio,String nodeId,String peer,long start,long end) {
        try(Cursor c=getReadableDatabase().rawQuery("SELECT COUNT(*) FROM trace_history WHERE "+traceFilter(radio,nodeId),traceArgs(radio,nodeId,peer,start,end))){return c.moveToFirst()?c.getInt(0):0;}
    }
    /** Newest first, at most TRACE_PAGE rows. */
    org.json.JSONArray traces(String radio,String nodeId,String peer,long start,long end) {
        org.json.JSONArray rows=new org.json.JSONArray();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT id,radio,node_id,peer,time,body FROM trace_history WHERE "+traceFilter(radio,nodeId)+" ORDER BY time DESC,id DESC LIMIT "+TRACE_PAGE,traceArgs(radio,nodeId,peer,start,end))) {
            while(c.moveToNext())try{rows.put(new org.json.JSONObject(c.getString(5)).put("id",c.getLong(0)).put("radio",c.getString(1)).put("device",c.getString(2)).put("peer",c.getString(3)).put("time",c.getLong(4)));}
            catch(org.json.JSONException ignored){}
        }
        return rows;
    }
    /** Every radio/node pair that has saved traceroutes, most recently traced first, with the name saved last. */
    org.json.JSONArray traceSources() throws org.json.JSONException {
        org.json.JSONArray rows=new org.json.JSONArray();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT t.radio,t.node_id,t.peer,t.body,COALESCE(k.name,'') FROM trace_history t LEFT JOIN known_radios k ON k.radio=t.radio AND k.id=t.node_id "+
                "WHERE t.id IN (SELECT MAX(id) FROM trace_history GROUP BY radio,node_id,peer) ORDER BY t.time DESC",null)) {
            while(c.moveToNext()) {
                String name="";try{name=new org.json.JSONObject(c.getString(3)).optString("name");}catch(org.json.JSONException ignored){}
                rows.put(new org.json.JSONObject().put("radio",c.getString(0)).put("device",c.getString(1)).put("peer",c.getString(2))
                        .put("name",name.isEmpty()?c.getString(2):name).put("deviceName",c.getString(4).isEmpty()?c.getString(1):c.getString(4)));
            }
        }
        return rows;
    }
    int deleteTraces(String radio,String nodeId,String peer,long start,long end) {
        return getWritableDatabase().delete("trace_history",traceFilter(radio,nodeId),traceArgs(radio,nodeId,peer,start,end));
    }
    int deleteTrace(long id) {return getWritableDatabase().delete("trace_history","id=?",new String[]{Long.toString(id)});}
    void pendingSettings(String json) {ContentValues v=new ContentValues();v.put("id",1);v.put("body",json);getWritableDatabase().insertWithOnConflict("pending_backup_settings",null,v,SQLiteDatabase.CONFLICT_REPLACE);}
    String pendingSettings() {try(Cursor c=getReadableDatabase().rawQuery("SELECT body FROM pending_backup_settings WHERE id=1",null)){return c.moveToFirst()?c.getString(0):null;}}
    void clearPendingSettings(){getWritableDatabase().delete("pending_backup_settings","id=1",null);}
    void setReaction(long id,boolean reaction) {
        ContentValues v=new ContentValues();v.put("reaction",reaction?1:0);getWritableDatabase().update("messages",v,"id=?",new String[]{Long.toString(id)});
    }
    boolean hasPacket(String radio,String nodeId,long packetId) {
        if(packetId==0)return false;
        try(Cursor c=getReadableDatabase().rawQuery("SELECT id FROM messages WHERE radio=? AND node_id=? AND packet_id=? LIMIT 1",new String[]{radio,nodeId,Long.toString(packetId)})){return c.moveToFirst();}
    }
    /** Text of the user's own message with this packet id, or null when the packet is not one of ours. */
    String ownMessageText(String radio,String nodeId,long packetId) {
        if(packetId==0)return null;
        try(Cursor c=getReadableDatabase().rawQuery("SELECT body FROM messages WHERE radio=? AND node_id=? AND packet_id=? AND own=1 AND reaction=0 LIMIT 1",new String[]{radio,nodeId,Long.toString(packetId)})){return c.moveToFirst()?c.getString(0):null;}
    }
    void setVia(long id,String via) {
        ContentValues v=new ContentValues();v.put("via",via==null?"":via);
        getWritableDatabase().update("messages",v,"id=?",new String[]{Long.toString(id)});
    }
    void setReferences(long id,long packetId,long replyId) {
        ContentValues v=new ContentValues();v.put("packet_id",packetId);v.put("reply_id",replyId);
        getWritableDatabase().update("messages",v,"id=?",new String[]{Long.toString(id)});
    }
    long lastHeard(String radio,String nodeId,String peer) {
        try(Cursor c=getReadableDatabase().rawQuery("SELECT heard FROM node_heard WHERE radio=? AND node_id=? AND peer=?",new String[]{radio,nodeId,peer})) {return c.moveToFirst()?c.getLong(0):0;}
    }
    java.util.Map<String,Long> heardTimes(String radio,String nodeId) {
        java.util.Map<String,Long> result=new java.util.HashMap<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT peer,heard FROM node_heard WHERE radio=? AND node_id=?",new String[]{radio,nodeId})) {
            while(c.moveToNext())result.put(c.getString(0),c.getLong(1));
        }
        return result;
    }
    void heard(String radio,String nodeId,String peer,long seconds) {
        heard(radio,nodeId,peer,seconds,"");
    }
    void heard(String radio,String nodeId,String peer,long seconds,String settings) {
        if(nodeId.isEmpty()||seconds<=0||seconds>System.currentTimeMillis()/1000+300) return;
        long previous=lastHeard(radio,nodeId,peer);
        if(seconds>=previous&&settings.isEmpty())settings=receptionSettings(radio,nodeId,seconds);
        if(seconds==previous&&!settings.isEmpty()) {
            ContentValues knownSettings=new ContentValues();knownSettings.put("settings",settings);
            getWritableDatabase().update("node_heard",knownSettings,"radio=? AND node_id=? AND peer=?"+
                    (settings.equals(ReceptionSettings.MQTT)?"":" AND settings=''"),new String[]{radio,nodeId,peer});
        }
        if(seconds<=previous) return;
        ContentValues v=new ContentValues();v.put("radio",radio);v.put("node_id",nodeId);v.put("peer",peer);v.put("heard",seconds);v.put("settings",settings);
        getWritableDatabase().insertWithOnConflict("node_heard",null,v,SQLiteDatabase.CONFLICT_REPLACE);
        new MapData(this).heard(radio,nodeId,peer,seconds);
    }
    void setPaths(long id,String paths) {
        if(id<0) return;
        ContentValues v=new ContentValues();v.put("paths",paths);
        getWritableDatabase().update("messages",v,"id=?",new String[]{Long.toString(id)});
    }
    void setHeardRepeats(long id,int count) {
        if(id<0) return;
        ContentValues v=new ContentValues();v.put("heard_repeats",count);
        getWritableDatabase().update("messages",v,"id=?",new String[]{Long.toString(id)});
    }
    long save(String radio, String nodeId, int channel, String sender, String text, String time,
              long receivedAt, boolean own, String delivery, String peer) {
        ContentValues v=new ContentValues();
        v.put("radio",radio); v.put("node_id",nodeId); v.put("channel",channel);
        v.put("sender",sender); v.put("body",text); v.put("time",time);
        v.put("received_at",receivedAt); v.put("own",own?1:0); v.put("delivery",delivery); v.put("peer",peer);
        return getWritableDatabase().insertOrThrow("messages",null,v);
    }
    long saveIncoming(String radio,String nodeId,int channel,String sender,String text,String time,
                      long receivedAt,String peer,int hops,long packetId,long replyId,String paths) {
        ContentValues v=new ContentValues();
        v.put("radio",radio);v.put("node_id",nodeId);v.put("channel",channel);
        v.put("sender",sender);v.put("body",text);v.put("time",time);v.put("received_at",receivedAt);
        v.put("own",0);v.put("delivery","");v.put("peer",peer);v.put("unread",1);
        v.put("hops",hops);v.put("packet_id",packetId);v.put("reply_id",replyId);v.put("paths",paths);
        return getWritableDatabase().insertOrThrow("messages",null,v);
    }
    void deleteMessage(String radio,String nodeId,long id) {
        getWritableDatabase().delete("messages","id=? AND radio=? AND node_id=?",new String[]{Long.toString(id),radio,nodeId});
    }
    void setDelivery(long id, String delivery) {
        if (id<0) return;
        ContentValues v=new ContentValues(); v.put("delivery",delivery);
        getWritableDatabase().update("messages",v,"id=?",new String[]{Long.toString(id)});
    }
    /** Marks an own Meshtastic DM delivered when its recipient's ACK arrives late; returns the row id or -1. */
    long markLateDelivered(String nodeId,String peer,long packetId) {return markLateDelivered(nodeId,peer,packetId,false);}
    long markLateDelivered(String nodeId,String peer,long packetId,boolean verified) {
        if(packetId==0||nodeId.isEmpty())return -1;
        String[] args={nodeId,peer.toLowerCase(java.util.Locale.ROOT),Long.toString(packetId)};
        try(Cursor c=getReadableDatabase().rawQuery("SELECT id FROM messages WHERE radio='mt' AND node_id=? AND own=1 AND LOWER(peer)=? AND packet_id=? AND delivery NOT IN ('delivered','delivered_verified') ORDER BY id DESC LIMIT 1",args)){
            if(!c.moveToFirst())return -1;
            long id=c.getLong(0);setDelivery(id,verified?"delivered_verified":"delivered");return id;
        }
    }
    void setHops(long id,int hops) {
        if(id<0) return;
        ContentValues v=new ContentValues(); v.put("hops",hops);
        getWritableDatabase().update("messages",v,"id=?",new String[]{Long.toString(id)});
    }
    void markInterruptedSends() {
        ContentValues v=new ContentValues(); v.put("delivery","unconfirmed");
        getWritableDatabase().update("messages",v,"own=1 AND (delivery IN (?,?,?,?) OR delivery LIKE 'sending:%' OR (radio='mc' AND peer<>'' AND delivery='sent_radio'))",new String[]{"queued","sent_to_radio","accepted","relayed"});
    }
    /** One stored message by its row id, or null. Avoids reading a radio's whole history to find it. */
    Message message(String radio,String nodeId,long id) {
        List<Message> found=readMessages("radio=? AND node_id=? AND id=?",new String[]{radio,nodeId,Long.toString(id)},null,"1");
        return found.isEmpty()?null:found.get(0);
    }
    List<Message> load(String radio, String nodeId) {
        return readMessages("radio=? AND node_id=?",new String[]{radio,nodeId},"received_at ASC,id ASC",null);
    }
    // Unknown dates (zero) precede dated messages, with stable ID ordering for ties.
    List<Message> page(String radio,String nodeId,String peer,int channel,long beforeId) {
        String where="radio=? AND node_id=? AND peer=?"+(peer.isEmpty()?" AND channel=?":"");
        List<String> args=new ArrayList<>();args.add(radio);args.add(nodeId);args.add(peer);
        if(peer.isEmpty())args.add(Integer.toString(channel));
        if(beforeId>0) {
            where+=" AND (received_at<(SELECT received_at FROM messages WHERE id=?) OR (received_at=(SELECT received_at FROM messages WHERE id=?) AND id<?))";
            for(int i=0;i<3;i++)args.add(Long.toString(beforeId));
        }
        List<Message> result=readMessages(where,args.toArray(new String[0]),"received_at DESC,id DESC","100");
        java.util.Collections.reverse(result);return result;
    }
    List<Message> recent(String radio,String nodeId) {
        List<Message> result=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT peer,CASE WHEN peer='' THEN channel ELSE -1 END FROM messages WHERE radio=? AND node_id=? GROUP BY peer,CASE WHEN peer='' THEN channel ELSE -1 END",new String[]{radio,nodeId})) {
            while(c.moveToNext())result.addAll(page(radio,nodeId,c.getString(0),c.getInt(1),0));
        }
        return result;
    }
    static final class SearchSenders {
        final boolean own;final String sender;final int count;
        SearchSenders(boolean own,String sender,int count){this.own=own;this.sender=sender;this.count=count;}
        String key(){return own?"own":"sender:"+sender;}
    }
    static final class SearchIdentity {
        final String key,sender,body;
        SearchIdentity(String key,String sender,String body){this.key=key;this.sender=sender;this.body=body;}
    }
    static SearchIdentity searchIdentity(String radio,boolean own,String sender,String body){
        if(own)return new SearchIdentity("own","Me",body);
        if(radio.equals("mc")&&sender.equals("MeshCore")){
            int colon=body.indexOf(": ");
            if(colon>0&&colon<=80){String name=body.substring(0,colon);return new SearchIdentity("sender:"+name,name,body.substring(colon+2));}
        }
        return new SearchIdentity("sender:"+sender,sender,body);
    }
    static final class SearchPage {
        final List<Message> messages;final boolean more;
        SearchPage(List<Message> messages,boolean more){this.messages=messages;this.more=more;}
    }
    private static String conversationWhere(String peer){return "radio=? AND node_id=? AND reaction=0"+
            (peer.equals("*")?" AND channel=?":peer.isEmpty()?" AND peer=? AND channel=?":" AND peer=?");}
    private static String[] conversationArgs(String radio,String nodeId,String peer,int channel){
        return peer.equals("*")?new String[]{radio,nodeId,Integer.toString(channel)}:
                peer.isEmpty()?new String[]{radio,nodeId,peer,Integer.toString(channel)}:new String[]{radio,nodeId,peer};
    }
    List<SearchSenders> searchSenders(String radio,String nodeId,String peer,int channel){
        java.util.Map<String,Integer> counts=new java.util.HashMap<>();java.util.Map<String,SearchIdentity> identities=new java.util.HashMap<>();
        try(Cursor c=getReadableDatabase().query("messages",new String[]{"own","sender","body"},conversationWhere(peer),
                conversationArgs(radio,nodeId,peer,channel),null,null,null)){
            while(c.moveToNext()){SearchIdentity identity=searchIdentity(radio,c.getInt(0)!=0,c.getString(1),c.getString(2));
                counts.merge(identity.key,1,Integer::sum);identities.put(identity.key,identity);}
        }
        counts.putIfAbsent("own",0);identities.putIfAbsent("own",new SearchIdentity("own","Me",""));
        List<SearchSenders> result=new ArrayList<>();for(String key:counts.keySet()){
            SearchIdentity identity=identities.get(key);result.add(new SearchSenders(key.equals("own"),identity.sender,counts.get(key)));
        }
        result.sort((a,b)->a.own!=b.own?(a.own?-1:1):a.sender.compareToIgnoreCase(b.sender));return result;
    }
    SearchPage searchMessages(String radio,String nodeId,String peer,int channel,String query,java.util.Set<String> selected,long beforeTime,long beforeId){
        List<Message> result=new ArrayList<>();if(selected.isEmpty())return new SearchPage(result,false);
        String where=conversationWhere(peer);List<String> args=new ArrayList<>(java.util.Arrays.asList(conversationArgs(radio,nodeId,peer,channel)));
        if(beforeId>0){where+=" AND (received_at<? OR (received_at=? AND id<?))";
            args.add(Long.toString(beforeTime));args.add(Long.toString(beforeTime));args.add(Long.toString(beforeId));}
        String needle=query.toLowerCase(java.util.Locale.ROOT);boolean more=false;
        try(Cursor c=getReadableDatabase().query("messages",new String[]{"id","radio","node_id","channel","sender","body","time","received_at","own","delivery","peer","unread","hops","heard_repeats","paths","packet_id","reply_id","reaction","via"},
                where,args.toArray(new String[0]),null,null,"received_at DESC,id DESC")){
            while(c.moveToNext()){
                boolean own=c.getInt(8)!=0;String sender=c.getString(4),body=c.getString(5);
                SearchIdentity identity=searchIdentity(radio,own,sender,body);
                if(!selected.contains(identity.key)||!identity.body.toLowerCase(java.util.Locale.ROOT).contains(needle))continue;
                if(result.size()==100){more=true;break;}
                Message message=new Message(c.getLong(0),c.getString(1),c.getString(2),c.getInt(3),sender,body,c.getString(6),c.getLong(7),own,c.getString(9),c.getString(10),c.getInt(11)!=0,c.getInt(12),c.getInt(13),c.getString(14));
                message.packetId=c.getLong(15);message.replyId=c.getLong(16);message.via=c.getString(18);result.add(message);
            }
        }return new SearchPage(result,more);
    }
    java.util.Map<String,String> heardSettings(String radio,String device) {
        java.util.Map<String,String> result=new java.util.HashMap<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT peer,settings FROM node_heard WHERE radio=? AND node_id=? AND settings<>''",new String[]{radio,device})) {
            while(c.moveToNext())result.put(c.getString(0),c.getString(1));
        }
        return result;
    }
    java.util.Map<String,Long> heardNodes(String radio,String nodeId) {
        java.util.Map<String,Long> result=new java.util.LinkedHashMap<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT peer,heard FROM node_heard WHERE radio=? AND node_id=?",new String[]{radio,nodeId})) {
            while(c.moveToNext())result.put(c.getString(0),c.getLong(1));
        }
        return result;
    }
    private List<Message> readMessages(String where,String[] args,String order,String limit) {
        List<Message> result=new ArrayList<>();
        try (Cursor c=getReadableDatabase().query("messages",
                new String[]{"id","radio","node_id","channel","sender","body","time","received_at","own","delivery","peer","unread","hops","heard_repeats","paths","packet_id","reply_id","reaction","via"},
                where,args,null,null,order,limit)) {
            while(c.moveToNext()) { Message message=new Message(c.getLong(0),c.getString(1),c.getString(2),
                    c.getInt(3),c.getString(4),c.getString(5),c.getString(6),c.getLong(7),
                    c.getInt(8)!=0,c.getString(9),c.getString(10),c.getInt(11)!=0,c.getInt(12),c.getInt(13),c.getString(14));
                message.packetId=c.getLong(15);message.replyId=c.getLong(16);message.reaction=c.getInt(17)!=0;message.via=c.getString(18);result.add(message);
            }
        }
        return result;
    }
    interface MessageVisitor {void accept(Message message) throws Exception;}
    long maxMessageId(){try(Cursor c=getReadableDatabase().rawQuery("SELECT MAX(id) FROM messages",null)){return c.moveToFirst()?c.getLong(0):0;}}
    void visitMessages(String radio,String nodeId,MessageVisitor visitor) throws Exception {
        long after=0,last=maxMessageId();
        while(true) {
            List<Message> page=readMessages("radio=? AND node_id=? AND id>? AND id<=?",new String[]{radio,nodeId,Long.toString(after),Long.toString(last)},"id ASC","100");
            if(page.isEmpty())return;
            for(Message message:page){visitor.accept(message);after=message.id;}
        }
    }
    java.util.Map<String,Long> unreadConversations(String radio,String nodeId) {
        // The first unread item of each conversation, in history order (timestamps can be backdated by the radio).
        // An unread reaction (only reactions to the user's own messages are unread) points at the message it reacts to.
        java.util.Map<String,Long> result=new java.util.HashMap<>();
        java.util.Map<String,Long> firstAt=new java.util.HashMap<>();
        String[] queries={
            "SELECT peer,channel,id,received_at FROM messages WHERE radio=? AND node_id=? AND unread=1 AND reaction=0",
            "SELECT t.peer,t.channel,t.id,t.received_at FROM messages u JOIN messages t ON t.radio=u.radio AND t.node_id=u.node_id "+
                "AND t.packet_id=u.reply_id AND t.peer=u.peer AND t.reaction=0 AND (u.peer<>'' OR t.channel=u.channel) "+
                "WHERE u.radio=? AND u.node_id=? AND u.unread=1 AND u.reaction=1 AND u.reply_id<>0"};
        for(String sql:queries)try(Cursor c=getReadableDatabase().rawQuery(sql,new String[]{radio,nodeId})) {
            while(c.moveToNext()) {
                String key=c.getString(0).isEmpty()?"c:"+c.getInt(1):"d:"+c.getString(0);
                long id=c.getLong(2),at=c.getLong(3);
                Long prior=result.get(key),priorAt=firstAt.get(key);
                if(prior==null||at<priorAt||(at==priorAt&&id<prior)){result.put(key,id);firstAt.put(key,at);}
            }
        }
        return result;
    }
    void saveRadio(String radio, String id, String name, String address) {
        KnownRadio prior=getRadio(radio,id);
        ContentValues v=new ContentValues(); v.put("radio",radio); v.put("id",id);
        v.put("name",name.isEmpty() && prior!=null?prior.name:name);
        v.put("address",address.isEmpty() && prior!=null?prior.address:address);
        v.put("last_seen",System.currentTimeMillis());
        v.put("name_observed_at",System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict("known_radios",null,v,SQLiteDatabase.CONFLICT_REPLACE);
    }
    boolean importRadio(String radio,String id,String name,String address,long lastSeen) {
        if(getRadio(radio,id)!=null) return false;
        ContentValues v=new ContentValues(); v.put("radio",radio); v.put("id",id);
        v.put("name",name); v.put("address",address); v.put("last_seen",lastSeen);
        return getWritableDatabase().insertWithOnConflict("known_radios",null,v,SQLiteDatabase.CONFLICT_IGNORE)!=-1;
    }
    KnownRadio getRadio(String radio, String id) {
        try(Cursor c=getReadableDatabase().query("known_radios",new String[]{"radio","id","name","address","last_seen"},
                "radio=? AND id=?",new String[]{radio,id},null,null,null)) {
            return c.moveToFirst()?new KnownRadio(c.getString(0),c.getString(1),c.getString(2),c.getString(3),c.getLong(4)):null;
        }
    }
    /** Whether the app has saved this node as known by that radio. */
    boolean nodeListed(String radio,String device,String id) {
        try(Cursor c=getReadableDatabase().query("map_nodes",new String[]{"id"},"radio=? AND device=? AND id=? COLLATE NOCASE",new String[]{radio,device,id},null,null,null,"1")) {return c.moveToFirst();}
    }
    /** The name last saved for this node as known by that radio, or empty. */
    String savedNodeName(String radio,String device,String id) {
        try(Cursor c=getReadableDatabase().query("map_nodes",new String[]{"name"},"radio=? AND device=? AND id=? COLLATE NOCASE",new String[]{radio,device,id},null,null,null,"1")) {return c.moveToFirst()?c.getString(0).trim():"";}
    }
    List<KnownRadio> radios() {
        List<KnownRadio> result=new ArrayList<>();
        try(Cursor c=getReadableDatabase().query("known_radios",new String[]{"radio","id","name","address","last_seen"},
                null,null,null,null,"last_seen DESC")) {
            while(c.moveToNext()) result.add(new KnownRadio(c.getString(0),c.getString(1),c.getString(2),c.getString(3),c.getLong(4)));
        }
        return result;
    }
    void removeChannel(String radio,String nodeId,int index){getWritableDatabase().delete("channel_names","radio=? AND node_id=? AND channel=?",new String[]{radio,nodeId,String.valueOf(index)});}
    void saveChannel(String radio,String nodeId,int index,String name) {
        ContentValues v=new ContentValues(); v.put("radio",radio); v.put("node_id",nodeId);
        v.put("channel",index); v.put("name",name);
        getWritableDatabase().insertWithOnConflict("channel_names",null,v,SQLiteDatabase.CONFLICT_REPLACE);
    }
    List<SavedChannel> channels(String radio,String nodeId) {
        List<SavedChannel> result=new ArrayList<>();
        try(Cursor c=getReadableDatabase().query("channel_names",new String[]{"channel","name"},
                "radio=? AND node_id=?",new String[]{radio,nodeId},null,null,"channel ASC")) {
            while(c.moveToNext()) result.add(new SavedChannel(c.getInt(0),c.getString(1)));
        }
        return result;
    }
    void deleteRadio(String radio,String id) {
        SQLiteDatabase db=getWritableDatabase(); db.beginTransaction();
        try {
            String[] args={radio,id};
            db.delete("messages","radio=? AND node_id=?",args);
            db.delete("channel_names","radio=? AND node_id=?",args);
            db.delete("node_heard","radio=? AND node_id=?",args);
            db.delete("reception_settings","radio=? AND device=?",args);
            db.delete("signal_history","node_id=?",new String[]{("mc".equals(radio)?"mc:":"")+id});
            db.delete("trace_history","radio=? AND node_id=?",args);
            db.delete("known_radios","radio=? AND id=?",args);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }
    /** Moves everything saved under a Meshtastic radio's old ID to its new one. All or nothing. */
    void renumberRadio(String from,String to) throws Exception {
        SQLiteDatabase db=getWritableDatabase(); db.beginTransaction();
        try {
            for(String sql:RadioRenumberSql.sql(from,to))db.execSQL(sql);
            ContactsStore.merge(this,RadioRenumber.contacts(ContactsStore.all(this),from,to,System.currentTimeMillis()),false);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }
    int eraseOlderThan(String radio,String id,long cutoff) {
        return getWritableDatabase().delete("messages",
                "radio=? AND node_id=? AND received_at>0 AND received_at<?",
                new String[]{radio,id,Long.toString(cutoff)});
    }
    boolean hasMessage(String radio,String id,int channel,String peer,String sender,String body,long receivedAt,boolean own) {
        try(Cursor c=getReadableDatabase().query("messages",new String[]{"id"},
                "radio=? AND node_id=? AND channel=? AND peer=? AND sender=? AND body=? AND received_at=? AND own=? AND reaction=0",
                new String[]{radio,id,Integer.toString(channel),peer,sender,body,Long.toString(receivedAt),own?"1":"0"},
                null,null,null,"1")) { return c.moveToFirst(); }
    }
    long findImportedMessage(String radio,String id,int channel,String peer,String sender,String body,long receivedAt,boolean own,boolean reaction,long packetId) {
        if(packetId!=0)try(Cursor c=getReadableDatabase().rawQuery("SELECT id FROM messages WHERE radio=? AND node_id=? AND packet_id=? AND own=? AND sender=? AND body=? LIMIT 1",new String[]{radio,id,Long.toString(packetId),own?"1":"0",sender,body})){if(c.moveToFirst())return c.getLong(0);}
        try(Cursor c=getReadableDatabase().rawQuery("SELECT id FROM messages WHERE radio=? AND node_id=? AND channel=? AND peer=? AND sender=? AND body=? AND received_at=? AND own=? AND reaction=? LIMIT 1",new String[]{radio,id,Integer.toString(channel),peer,sender,body,Long.toString(receivedAt),own?"1":"0",reaction?"1":"0"})){return c.moveToFirst()?c.getLong(0):-1;}
    }
    void enrichMessage(long id,long packetId,long replyId,int hops,int repeats,String paths) {
        getWritableDatabase().execSQL("UPDATE messages SET packet_id=CASE WHEN packet_id=0 THEN ? ELSE packet_id END,reply_id=CASE WHEN reply_id=0 THEN ? ELSE reply_id END,hops=CASE WHEN hops<0 THEN ? ELSE hops END,heard_repeats=CASE WHEN heard_repeats<0 THEN ? ELSE heard_repeats END,paths=CASE WHEN paths='[]' THEN ? ELSE paths END WHERE id=?",new Object[]{packetId,replyId,hops,repeats,paths,id});
    }
    int unreadCount() {
        try(Cursor c=getReadableDatabase().rawQuery("SELECT COUNT(*) FROM messages WHERE unread=1 AND own=0",null)) {
            return c.moveToFirst()?c.getInt(0):0;
        }
    }
    boolean hasUnread(String radio,String id,boolean directOnly) {
        String where="radio=? AND node_id=? AND unread=1"+(directOnly?" AND peer<>''":"");
        try(Cursor c=getReadableDatabase().query("messages",new String[]{"id"},where,
                new String[]{radio,id},null,null,null,"1")) { return c.moveToFirst(); }
    }
    boolean hasUnreadChannel(String radio,String id) {
        try(Cursor c=getReadableDatabase().query("messages",new String[]{"id"},
                "radio=? AND node_id=? AND unread=1 AND peer=''",new String[]{radio,id},
                null,null,null,"1")) { return c.moveToFirst(); }
    }
    void setUnread(long messageId,boolean unread) {
        if(messageId<0) return;
        ContentValues v=new ContentValues(); v.put("unread",unread?1:0);
        getWritableDatabase().update("messages",v,"id=?",new String[]{Long.toString(messageId)});
    }
    void markDirectRead(String radio,String id,String peer,long through) {
        ContentValues v=new ContentValues(); v.put("unread",0);
        getWritableDatabase().update("messages",v,"radio=? AND node_id=? AND peer=? AND id<=?",
                new String[]{radio,id,peer,Long.toString(through)});
    }
    void markChannelRead(String radio,String id,int channel,long through) {
        ContentValues v=new ContentValues(); v.put("unread",0);
        getWritableDatabase().update("messages",
                v,"radio=? AND node_id=? AND channel=? AND peer='' AND id<=?",
                new String[]{radio,id,Integer.toString(channel),Long.toString(through)});
    }
    int clearDirect(String radio,String id,String peer) {
        return getWritableDatabase().delete("messages","radio=? AND node_id=? AND peer=?",
                new String[]{radio,id,peer});
    }
    int eraseDirectOlderThan(String radio,String id,String peer,long cutoff) {
        return getWritableDatabase().delete("messages",
                "radio=? AND node_id=? AND peer=? AND received_at>0 AND received_at<?",
                new String[]{radio,id,peer,Long.toString(cutoff)});
    }
}
