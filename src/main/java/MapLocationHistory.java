package org.overmesh.android;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.json.*;

/** Shared phone locations stay separate from the radio's own advertised/GPS position. */
final class MapLocationHistory {
    static final long RETENTION=30L*24*60*60*1000;
    static void create(SQLiteDatabase db){
        db.execSQL("CREATE TABLE IF NOT EXISTS map_route_breaks(radio TEXT NOT NULL,device TEXT NOT NULL,sender TEXT NOT NULL,channel INTEGER NOT NULL,time INTEGER NOT NULL,lat REAL NOT NULL,lon REAL NOT NULL,PRIMARY KEY(radio,device,sender,channel,time,lat,lon))");
        db.execSQL("CREATE TABLE IF NOT EXISTS map_shared_positions(id INTEGER PRIMARY KEY AUTOINCREMENT,radio TEXT NOT NULL,device TEXT NOT NULL,stream TEXT NOT NULL,sender TEXT NOT NULL,label TEXT NOT NULL,channel INTEGER NOT NULL,lat REAL NOT NULL,lon REAL NOT NULL,time INTEGER NOT NULL,UNIQUE(radio,device,stream,lat,lon,time))");
        db.execSQL("CREATE INDEX IF NOT EXISTS map_shared_stream ON map_shared_positions(radio,device,stream,time)");
        db.execSQL("CREATE INDEX IF NOT EXISTS map_shared_time ON map_shared_positions(time)");
    }
    static void breakAfter(SQLiteDatabase db,JSONObject p)throws JSONException{
        String radio=p.getString("radio"),device=p.getString("device"),sender=p.getString("sender");
        long time=p.getLong("time");double lat=p.getDouble("lat"),lon=p.getDouble("lon");
        if(!(radio.equals("mt")||radio.equals("mc"))||device.isEmpty()||sender.isEmpty()||time<=0||!NodePosition.valid(lat,lon))throw new JSONException("Invalid route boundary");
        ContentValues v=new ContentValues();v.put("radio",radio);v.put("device",device);v.put("sender",sender);v.put("channel",p.getInt("channel"));v.put("time",time);v.put("lat",lat);v.put("lon",lon);
        db.insertWithOnConflict("map_route_breaks",null,v,SQLiteDatabase.CONFLICT_IGNORE);
    }
    static JSONArray breaks(SQLiteDatabase db)throws JSONException{
        JSONArray out=new JSONArray();
        try(Cursor c=db.rawQuery("SELECT radio,device,sender,channel,time,lat,lon FROM map_route_breaks ORDER BY time,lat,lon",null)){
            while(c.moveToNext())out.put(new JSONObject().put("radio",c.getString(0)).put("device",c.getString(1)).put("sender",c.getString(2)).put("channel",c.getInt(3)).put("time",c.getLong(4)).put("lat",c.getDouble(5)).put("lon",c.getDouble(6)));
        }return out;
    }
    static boolean recent(long time,long now){return time>=now-RETENTION&&time<=now+300000;}
    static void record(SQLiteDatabase db,String radio,String device,String stream,String sender,String label,int channel,double lat,double lon,long time,long now){
        if(!recent(time,now)||!NodePosition.valid(lat,lon)||device.isEmpty()||stream.isEmpty()||stream.length()>160||sender.isEmpty()||sender.length()>160||label.length()>200||!(radio.equals("mc")||radio.equals("mt")))return;
        ContentValues v=new ContentValues();v.put("radio",radio);v.put("device",device);v.put("stream",stream);v.put("sender",sender);v.put("label",label);v.put("channel",channel);v.put("lat",lat);v.put("lon",lon);v.put("time",time);
        db.insertWithOnConflict("map_shared_positions",null,v,SQLiteDatabase.CONFLICT_IGNORE);
    }
    static JSONArray read(SQLiteDatabase db)throws JSONException{
        JSONArray out=new JSONArray();
        try(Cursor c=db.rawQuery("SELECT radio,device,stream,sender,label,channel,lat,lon,time FROM map_shared_positions ORDER BY time,id",null)){
            while(c.moveToNext())out.put(new JSONObject().put("radio",c.getString(0)).put("device",c.getString(1)).put("stream",c.getString(2)).put("sender",c.getString(3)).put("label",c.getString(4)).put("channel",c.getInt(5)).put("lat",c.getDouble(6)).put("lon",c.getDouble(7)).put("time",c.getLong(8)));
        }return out;
    }
    static void merge(SQLiteDatabase db,JSONArray rows)throws JSONException{
        if(rows==null)return;long now=System.currentTimeMillis();
        for(int i=0;i<rows.length();i++){JSONObject p=rows.getJSONObject(i);record(db,p.getString("radio"),p.getString("device"),p.getString("stream"),p.getString("sender"),p.getString("label"),p.getInt("channel"),p.getDouble("lat"),p.getDouble("lon"),p.getLong("time"),now);}
    }
    static void delete(SQLiteDatabase db,String radio,String device,String sender,int channel,long from,long to,JSONObject route)throws JSONException{
        String where="radio=? AND device=? AND sender=? AND channel=? AND time>=? AND time<=?";
        String[] args={radio,device,sender,Integer.toString(channel),Long.toString(from),Long.toString(to)};
        // Match the map's coordinate ordering when several reports share a timestamp.
        if(route.has("firstLat")&&route.has("lastLat")){
            where+=" AND (time,lat,lon)>=(?,?,?) AND (time,lat,lon)<=(?,?,?)";
            args=new String[]{radio,device,sender,Integer.toString(channel),Long.toString(from),Long.toString(to),Long.toString(from),Double.toString(route.getDouble("firstLat")),Double.toString(route.getDouble("firstLon")),Long.toString(to),Double.toString(route.getDouble("lastLat")),Double.toString(route.getDouble("lastLon"))};
        }
        db.beginTransaction();
        try{
            java.util.List<String> streams=new java.util.ArrayList<>();
            try(Cursor c=db.rawQuery("SELECT DISTINCT stream FROM map_shared_positions WHERE "+where,args)){while(c.moveToNext())streams.add(c.getString(0));}
            db.delete("map_shared_positions",where,args);
            for(String stream:streams)db.delete("map_items","id=? AND radio=? AND device=? AND NOT EXISTS(SELECT 1 FROM map_shared_positions WHERE stream=?)",new String[]{stream,radio,device,stream});
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    /** Decides which saved nodes must survive the 30-day clean-up (favourites, own radios, people's linked nodes). */
    interface NodeKeep{boolean keep(String radio,String device,String id);}
    static void prune(SQLiteDatabase db,long now){prune(db,now,null);}
    static void prune(SQLiteDatabase db,long now,NodeKeep keep){
        String cutoff=Long.toString(now-RETENTION);db.beginTransaction();
        try{
            if(keep!=null)forgetUnheardNodes(db,now-RETENTION,keep);
            db.delete("map_shared_positions","time<?",new String[]{cutoff});
            db.delete("map_route_breaks","time<?",new String[]{cutoff});
            db.delete("map_positions","CASE WHEN gps_time>0 THEN gps_time WHEN position_time>0 THEN position_time ELSE reported_at END<CAST(? AS INTEGER)",new String[]{cutoff});
            db.delete("map_heard","heard_at<?",new String[]{cutoff});
            db.delete("map_alerts","time<?",new String[]{cutoff});
            // Location-sharing marks go with their positions; shared marks (tactical data) stay until they expire or are deleted.
            db.delete("map_items","kind='mark' AND radio<>'' AND edited<? AND (title='Location' OR id LIKE 'tak-%')",new String[]{cutoff});
            // Retain identities, but remove stale coordinates and stale fence transition state.
            String stale="CASE WHEN gps_time>0 THEN gps_time WHEN position_time>0 THEN position_time WHEN position_received>0 THEN position_received ELSE position_at END<"+cutoff;
            db.execSQL("DELETE FROM map_geofence_state WHERE EXISTS(SELECT 1 FROM map_nodes n WHERE n.radio=map_geofence_state.radio AND n.device=map_geofence_state.device AND n.id=map_geofence_state.node AND "+stale+")");
            db.execSQL("UPDATE map_nodes SET lat=NULL,lon=NULL,position_at=0,position_time=0,gps_time=0,position_received=0,precision_bits=0 WHERE (lat IS NOT NULL OR lon IS NOT NULL) AND "+stale);
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    /**
     * Saved nodes not heard for 30 days leave the map and the Nodes list. Last heard is the newest of
     * the radio's heard time, map heard events and position times. Nodes with no time at all are kept:
     * nothing says they are old, and the Nodes list already hides them unless "unknown" is shown.
     * Messages, names, contacts and the radio's own contact list are never touched here.
     */
    static int forgetUnheardNodes(SQLiteDatabase db,long cutoff,NodeKeep keep){
        java.util.List<String[]> stale=new java.util.ArrayList<>();
        String last="MAX(COALESCE((SELECT MAX(r.heard)*1000 FROM node_heard r WHERE r.radio=k.radio AND r.node_id=k.device AND r.peer=k.id),0),"
            +"COALESCE((SELECT MAX(h.heard_at) FROM map_heard h WHERE h.radio=k.radio AND h.device=k.device AND h.node=k.id),0),"
            +"COALESCE((SELECT MAX(p.reported_at) FROM map_positions p WHERE p.radio=k.radio AND p.device=k.device AND p.node=k.id),0),"
            +"COALESCE((SELECT MAX(n.position_at,n.position_received,n.position_time,n.gps_time) FROM map_nodes n WHERE n.radio=k.radio AND n.device=k.device AND n.id=k.id),0))";
        try(Cursor c=db.rawQuery("SELECT radio,device,id FROM (SELECT radio,device,id FROM map_nodes UNION SELECT radio,node_id,peer FROM node_heard) k WHERE "+last+" BETWEEN 1 AND CAST(? AS INTEGER)",new String[]{Long.toString(cutoff-1)})){
            while(c.moveToNext()){
                String radio=c.getString(0),device=c.getString(1),id=c.getString(2);
                if(id.equals(device)||keep.keep(radio,device,id))continue;
                stale.add(new String[]{radio,device,id});
            }
        }
        for(String[] k:stale){
            db.delete("map_nodes","radio=? AND device=? AND id=?",k);
            db.delete("node_heard","radio=? AND node_id=? AND peer=?",k);
            for(String table:new String[]{"map_positions","map_heard","map_geofence_state"})db.delete(table,"radio=? AND device=? AND node=?",k);
        }
        return stale.size();
    }
}
