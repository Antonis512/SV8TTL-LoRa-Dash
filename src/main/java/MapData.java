package org.overmesh.android;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;

/** Local map records. Radio identity and receiving device are kept separate. */
final class MapData {
    private final ChatStore store;
    MapData(ChatStore store){this(store,false);}
    MapData(ChatStore store,boolean promote){this.store=store;if(promote)promoteSharedPositions();}
    // Older builds retained shared trails without updating the node's last-known point.
    private void promoteSharedPositions(){
        try(Cursor c=db().rawQuery("SELECT p.radio,p.device,p.sender,p.label,p.lat,p.lon,p.time FROM map_shared_positions p WHERE p.time=(SELECT MAX(q.time) FROM map_shared_positions q WHERE q.radio=p.radio AND q.device=p.device AND q.sender=p.sender)",null)){
            while(c.moveToNext())sharedNodePosition(c.getString(0),c.getString(1),c.getString(2),c.getString(3),c.getDouble(4),c.getDouble(5),c.getLong(6));
        }
    }
    private void sharedNodePosition(String radio,String device,String sender,String label,double lat,double lon,long time){
        if(!MapLocationHistory.recent(time,System.currentTimeMillis())||!valid(lat,lon))return;
        boolean own=sender.equals(device);
        node(radio,device,sender,label,"",new NodePosition(lat,lon,time,0,time,32,own?"shared_phone_sent":"shared_phone_received"),false);
        if(!own)heard(radio,device,sender,time/1000);
    }
    private SQLiteDatabase db(){return store.getWritableDatabase();}
    static boolean valid(double lat,double lon){return NodePosition.valid(lat,lon);}
    /** Set by the app; without it (e.g. a bare backup helper) nodes are never removed, only old positions. */
    volatile java.util.function.Supplier<MapLocationHistory.NodeKeep> nodeKeep;
    /** (own radio, node): true for a node the user added by hand, which the radio may never have heard. */
    volatile java.util.function.BiPredicate<String,String> neverHeard=(device,node)->false;
    void prune(){java.util.function.Supplier<MapLocationHistory.NodeKeep> k=nodeKeep;MapLocationHistory.prune(db(),System.currentTimeMillis(),k==null?null:k.get());}
    void sharedLocation(String radio,String device,String stream,String sender,String label,int channel,double lat,double lon,long time){
        MapLocationHistory.record(db(),radio,device,stream,sender,label,channel,lat,lon,time,System.currentTimeMillis());
        sharedNodePosition(radio,device,sender,label,lat,lon,time);
    }
    void node(String radio,String device,String id,String name,String role,double lat,double lon,boolean fresh) {
        node(radio,device,id,name,role,new NodePosition(lat,lon,0,0,fresh?System.currentTimeMillis():0,0,"legacy"),fresh);
    }
    private static void putPosition(ContentValues values,NodePosition position) {
        values.put("lat",position.latitude);values.put("lon",position.longitude);
        values.put("position_time",position.reportTime);values.put("gps_time",position.fixTime);
        values.put("position_received",position.receivedTime);values.put("precision_bits",position.precisionBits);
        values.put("position_source",position.source);
    }
    private static JSONObject positionJson(JSONObject item,NodePosition p) throws JSONException {
        return item.put("positionTime",p.reportTime).put("fixTime",p.fixTime).put("receivedAt",p.receivedTime)
                .put("precisionBits",p.precisionBits).put("positionSource",p.source);
    }
    private static NodePosition backupPosition(JSONObject item) {
        return new NodePosition(item.optDouble("lat",Double.NaN),item.optDouble("lon",Double.NaN),
                item.optLong("positionTime"),item.optLong("fixTime"),item.optLong("receivedAt",item.optLong("positionAt")),
                item.optInt("precisionBits"),item.optString("positionSource","legacy"));
    }
    NodePosition node(String radio,String device,String id,String name,String role,NodePosition incoming,boolean fresh) {
        if(device.isEmpty()||id.isEmpty()||(!radio.equals("mt")&&!radio.equals("mc")))return incoming;
        SQLiteDatabase db=db();long now=System.currentTimeMillis();
        NodePosition old=null;
        try(Cursor c=db.rawQuery("SELECT lat,lon,position_time,gps_time,position_received,precision_bits,position_source,position_at FROM map_nodes WHERE radio=? AND device=? AND id=?",new String[]{radio,device,id})) {
            if(c.moveToFirst())old=new NodePosition(c.isNull(0)?Double.NaN:c.getDouble(0),c.isNull(1)?Double.NaN:c.getDouble(1),
                    c.getLong(2),c.getLong(3),c.getLong(4)>0?c.getLong(4):c.getLong(7),c.getInt(5),c.getString(6));
        }
        NodePosition chosen=NodePosition.choose(old,incoming);
        ContentValues row=new ContentValues();row.put("radio",radio);row.put("device",device);row.put("id",id);
        row.put("name",name==null?"":name);row.put("role",role==null?"":role);
        db.insertWithOnConflict("map_nodes",null,row,SQLiteDatabase.CONFLICT_IGNORE);
        ContentValues update=new ContentValues();if(name!=null&&!name.isEmpty())update.put("name",name);if(role!=null&&!role.isEmpty())update.put("role",role);
        if(chosen!=null&&chosen.valid()){
            putPosition(update,chosen);update.put("position_at",chosen.receivedTime);
        }
        if(update.size()>0)db.update("map_nodes",update,"radio=? AND device=? AND id=?",new String[]{radio,device,id});
        if(fresh&&chosen!=null&&chosen.valid()&&chosen!=old&&!chosen.source.equals("mt_preserved")){
            double previousLat=Double.NaN,previousLon=Double.NaN;long previousAt=0;
            try(Cursor c=db.rawQuery("SELECT lat,lon,reported_at FROM map_positions WHERE radio=? AND device=? AND node=? ORDER BY reported_at DESC,id DESC LIMIT 1",new String[]{radio,device,id})){
                if(c.moveToFirst()){previousLat=c.getDouble(0);previousLon=c.getDouble(1);previousAt=c.getLong(2);}
            }
            if(chosen.latitude!=previousLat||chosen.longitude!=previousLon||now-previousAt>=300000){
                ContentValues point=new ContentValues();point.put("radio",radio);point.put("device",device);point.put("node",id);
                putPosition(point,chosen);point.put("reported_at",chosen.receivedTime>0?chosen.receivedTime:now);db.insert("map_positions",null,point);
            }
        }
        return chosen;
    }
    void heard(String radio,String device,String id,long seconds){
        if(device.isEmpty()||id.isEmpty()||seconds<=0)return;
        long ms=seconds*1000L;if(ms>System.currentTimeMillis()+300000)return;
        try(Cursor c=db().rawQuery("SELECT heard_at FROM map_heard WHERE radio=? AND device=? AND node=? ORDER BY heard_at DESC LIMIT 1",new String[]{radio,device,id})){
            if(c.moveToFirst()&&Math.abs(ms-c.getLong(0))<60000)return;
        }
        ContentValues v=new ContentValues();v.put("radio",radio);v.put("device",device);v.put("node",id);v.put("heard_at",ms);db().insert("map_heard",null,v);
    }
    JSONArray nodes() throws JSONException {
        JSONArray out=new JSONArray();
        java.util.Map<String,String> current=new java.util.HashMap<>();
        try(Cursor c=db().rawQuery("SELECT radio,device,settings FROM reception_settings ORDER BY since",null)){
            while(c.moveToNext())current.put(c.getString(0)+":"+c.getString(1),c.getString(2));
        }
        try(Cursor c=db().rawQuery("SELECT n.radio,n.device,n.id,n.name,n.role,n.lat,n.lon,n.position_at,COALESCE((SELECT MAX(h.heard_at) FROM map_heard h WHERE h.radio=n.radio AND h.device=n.device AND h.node=n.id),0) , r.settings,n.position_time,n.gps_time,n.position_received,n.precision_bits,n.position_source FROM map_nodes n LEFT JOIN node_heard r ON r.radio=n.radio AND r.node_id=n.device AND r.peer=n.id ORDER BY n.name,n.id",null)){
            while(c.moveToNext()){
                JSONObject item=new JSONObject().put("radio",c.getString(0)).put("device",c.getString(1)).put("id",c.getString(2)).put("name",c.getString(3)).put("role",c.getString(4)).put("positionAt",c.getLong(7)).put("lastHeard",c.getLong(8)).put("receivingRf",c.getString(9));
                // No heard time (the radio had no clock, or it is the user's own radio): the radio's present settings.
                if(item.optString("receivingRf").isEmpty()&&!neverHeard.test(c.getString(1),c.getString(2)))
                    item.put("receivingRf",current.getOrDefault(c.getString(0)+":"+c.getString(1),""));
                if(!c.isNull(5)&&!c.isNull(6))item.put("lat",c.getDouble(5)).put("lon",c.getDouble(6));
                positionJson(item,new NodePosition(c.isNull(5)?Double.NaN:c.getDouble(5),c.isNull(6)?Double.NaN:c.getDouble(6),c.getLong(10),c.getLong(11),c.getLong(12)>0?c.getLong(12):c.getLong(7),c.getInt(13),c.getString(14)));out.put(item);
            }
        }return out;
    }
    JSONArray positions(String radio,String device,String node,long from,long to) throws JSONException {return positions(radio,device,node,from,to,"10000");}
    private JSONArray positions(String radio,String device,String node,long from,long to,String limit) throws JSONException {
        JSONArray out=new JSONArray();List<String> args=new ArrayList<>();String where="1=1";
        if(!radio.isEmpty()){where+=" AND radio=?";args.add(radio);}if(!device.isEmpty()){where+=" AND device=?";args.add(device);}if(!node.isEmpty()){where+=" AND node=?";args.add(node);}
        if(from>0){where+=" AND reported_at>=?";args.add(Long.toString(from));}if(to>0){where+=" AND reported_at<=?";args.add(Long.toString(to));}
        try(Cursor c=db().query("map_positions",new String[]{"radio","device","node","lat","lon","reported_at","position_time","gps_time","position_received","precision_bits","position_source"},where,args.toArray(new String[0]),null,null,"reported_at ASC,id ASC",limit)){
            while(c.moveToNext())out.put(positionJson(new JSONObject().put("radio",c.getString(0)).put("device",c.getString(1)).put("node",c.getString(2)).put("lat",c.getDouble(3)).put("lon",c.getDouble(4)).put("time",c.getLong(5)),
                    new NodePosition(c.getDouble(3),c.getDouble(4),c.getLong(6),c.getLong(7),c.getLong(8)>0?c.getLong(8):c.getLong(5),c.getInt(9),c.getString(10))));
        }return out;
    }
    JSONArray heardEvents() throws JSONException {return heardEvents(true);}
    private JSONArray heardEvents(boolean limited) throws JSONException {
        JSONArray out=new JSONArray();try(Cursor c=db().rawQuery("SELECT radio,device,node,heard_at FROM map_heard ORDER BY heard_at DESC"+(limited?" LIMIT 50000":""),null)){
            while(c.moveToNext())out.put(new JSONObject().put("radio",c.getString(0)).put("device",c.getString(1)).put("node",c.getString(2)).put("time",c.getLong(3)));
        }return out;
    }
    JSONArray items() throws JSONException {
        JSONArray out=new JSONArray();try(Cursor c=db().rawQuery("SELECT id,kind,title,description,geometry,enabled,radio,device,channel,created,edited,meta FROM map_items ORDER BY edited DESC",null)){
            while(c.moveToNext()){
                JSONObject item=new JSONObject().put("id",c.getString(0)).put("kind",c.getString(1)).put("title",c.getString(2)).put("description",c.getString(3)).put("geometry",new JSONObject(c.getString(4))).put("enabled",c.getInt(5)!=0).put("radio",c.getString(6)).put("device",c.getString(7)).put("channel",c.getInt(8)).put("created",c.getLong(9)).put("edited",c.getLong(10));
                JSONObject meta;try{meta=new JSONObject(c.getString(11));}catch(JSONException bad){meta=new JSONObject();}
                for(String key:META_KEYS)if(meta.has(key))item.put(key,meta.get(key));
                out.put(item);
            }
        }return out;
    }
    /**
     * Extra item fields kept in the meta column: mark symbol, who shared it over radio,
     * whether it was sent, its share id (same id on every phone, so a resend updates it),
     * when it expires, where it was sent (so a delete can follow), and an MECP message's text.
     */
    static final String[] META_KEYS={"symbol","from","sender","sent","share","expires","sentTo","style","circle","mecp"};
    static JSONObject meta(JSONObject item) throws JSONException {
        JSONObject meta=new JSONObject();
        String symbol=item.optString("symbol","");
        if(!symbol.isEmpty()&&!"mark".equals(symbol)){if(!symbol.matches("[a-zA-Z0-9-]{1,30}"))throw new JSONException("Invalid mark symbol");meta.put("symbol",symbol);}
        String from=item.optString("from","").trim();
        if(!from.isEmpty())meta.put("from",from.substring(0,Math.min(200,from.length())));
        String sender=item.optString("sender","").trim();
        if(!sender.isEmpty())meta.put("sender",sender.substring(0,Math.min(160,sender.length())));
        // An MECP message shown as a map mark keeps its text, so the page can show it in the app's language.
        String mecp=item.optString("mecp","");
        if(!mecp.isEmpty()&&mecp.startsWith("MECP/"))meta.put("mecp",mecp.substring(0,Math.min(400,mecp.length())));
        if(item.optBoolean("sent",false))meta.put("sent",true);
        String share=item.optString("share","");
        if(!share.isEmpty()){if(!share.matches("[0-9a-z]{3}"))throw new JSONException("Invalid share id");meta.put("share",share);}
        long expires=item.optLong("expires",0);
        if(expires>0)meta.put("expires",expires);
        JSONArray targets=item.optJSONArray("sentTo"),kept=new JSONArray();
        if(targets!=null)for(int i=0;i<targets.length()&&kept.length()<20;i++){
            JSONObject t=targets.optJSONObject(i);if(t==null)continue;
            kept.put(new JSONObject().put("radio",t.optString("radio")).put("device",t.optString("device")).put("channel",t.optInt("channel",-1)).put("peer",t.optString("peer")));
        }
        if(kept.length()>0)meta.put("sentTo",kept);
        JSONObject style=item.optJSONObject("style");
        if(style!=null){
            JSONObject clean=new JSONObject();String c=style.optString("c",""),line=style.optString("s","");int w=style.optInt("w",0);
            if(c.matches("[roygcbpwk]"))clean.put("c",c);
            if(line.matches("[dt]"))clean.put("s",line);
            if(w==1||w==3)clean.put("w",w);
            if(clean.length()>0)meta.put("style",clean);
        }
        JSONObject circle=item.optJSONObject("circle");
        if(circle!=null){
            double lon=circle.optDouble("lon",Double.NaN),lat=circle.optDouble("lat",Double.NaN),r=circle.optDouble("r",0);
            if(!valid(lat,lon)||!(r>=1&&r<=100000))throw new JSONException("Invalid circle");
            meta.put("circle",new JSONObject().put("lon",lon).put("lat",lat).put("r",Math.round(r)));
        }
        return meta;
    }
    /** Received marks and shapes whose sender set an expiry time are removed once it passes. */
    void pruneExpired(long now) throws JSONException {
        JSONArray all=items();
        for(int i=0;i<all.length();i++){JSONObject item=all.getJSONObject(i);long expires=item.optLong("expires",0);
            if(expires>0&&expires<now&&!item.optString("radio").isEmpty())delete(item.getString("id"));}
    }
    void put(JSONObject item,boolean imported) throws JSONException {
        String id=item.getString("id"),kind=item.getString("kind"),title=item.getString("title").trim();
        if(!id.matches("[a-zA-Z0-9-]{1,80}")||!java.util.Arrays.asList("mark","overlay","geofence").contains(kind)||title.isEmpty()||title.length()>100)throw new JSONException("Invalid map item");
        JSONObject geometry=item.getJSONObject("geometry");String type=geometry.optString("type");JSONArray coordinates=geometry.optJSONArray("coordinates");
        if(coordinates==null||!(kind.equals("mark")?type.equals("Point"):kind.equals("geofence")?type.equals("Polygon"):type.equals("LineString")||type.equals("Polygon")))throw new JSONException("Invalid geometry");
        validateGeometry(type,coordinates);
        if(geometry.toString().length()>100000)throw new JSONException("Map item is too large");
        long now=System.currentTimeMillis(),created=item.optLong("created",now),edited=item.optLong("edited",now);
        if(imported)try(Cursor c=db().rawQuery("SELECT edited FROM map_items WHERE id=?",new String[]{id})){if(c.moveToFirst()&&c.getLong(0)>=edited)return;}
        ContentValues v=new ContentValues();v.put("id",id);v.put("kind",kind);v.put("title",title);v.put("description",item.optString("description","").substring(0,Math.min(2000,item.optString("description","").length())));v.put("geometry",geometry.toString());v.put("enabled",item.optBoolean("enabled",true)?1:0);v.put("radio",item.optString("radio",""));v.put("device",item.optString("device",""));v.put("channel",item.optInt("channel",-1));v.put("created",created);v.put("edited",edited);v.put("meta",meta(item).toString());db().insertWithOnConflict("map_items",null,v,SQLiteDatabase.CONFLICT_REPLACE);
    }
    void delete(String id){db().delete("map_items","id=?",new String[]{id});db().delete("map_geofence_state","item=?",new String[]{id});db().delete("map_shared_positions","stream=?",new String[]{id});}
    void deleteSharedRoute(JSONObject route)throws JSONException{
        String radio=route.getString("radio"),device=route.getString("device"),sender=route.getString("sender");
        long from=route.getLong("from"),to=route.getLong("to");
        if(!(radio.equals("mc")||radio.equals("mt"))||device.isEmpty()||sender.isEmpty()||from<0||to<from)throw new JSONException("Invalid route");
        MapLocationHistory.delete(db(),radio,device,sender,route.getInt("channel"),from,to,route);
    }
    void breakSharedRoute(JSONObject point)throws JSONException{MapLocationHistory.breakAfter(db(),point);}
    static String geofenceNodeKey(String radio,String node) {
        String key=node.toLowerCase(java.util.Locale.ROOT);
        return "mc".equals(radio)&&key.matches("[0-9a-f]{64}")?key.substring(0,12):key;
    }
    boolean geofenceNodeExcluded(String radio,String node) {
        try(Cursor c=db().rawQuery("SELECT excluded FROM geofence_node_settings WHERE radio=? AND node=?",new String[]{radio,geofenceNodeKey(radio,node)})){
            return c.moveToFirst()&&c.getInt(0)!=0;
        }
    }
    void setGeofenceNodeExcluded(String radio,String node,boolean excluded) {
        if(radio==null||node==null||!validIdentity(radio,node,node))throw new IllegalArgumentException("Invalid node");
        ContentValues v=new ContentValues();v.put("radio",radio);v.put("node",geofenceNodeKey(radio,node));v.put("excluded",excluded?1:0);v.put("edited",System.currentTimeMillis());
        db().insertWithOnConflict("geofence_node_settings",null,v,SQLiteDatabase.CONFLICT_REPLACE);
    }
    JSONArray geofenceNodeSettings() throws JSONException {
        JSONArray result=new JSONArray();
        try(Cursor c=db().rawQuery("SELECT radio,node,excluded,edited FROM geofence_node_settings ORDER BY radio,node",null)){
            while(c.moveToNext())result.put(new JSONObject().put("radio",c.getString(0)).put("node",c.getString(1)).put("excluded",c.getInt(2)!=0).put("edited",c.getLong(3)));
        }return result;
    }
    JSONArray geofenceChanges(String radio,String device,String node,double lat,double lon) throws JSONException {
        return geofenceChanges(radio,device,node,new NodePosition(lat,lon,0,0,0,0,"legacy"));
    }
    JSONArray geofenceChanges(String radio,String device,String node,NodePosition position) throws JSONException {
        return geofenceChanges(radio,device,"",node,position);
    }
    /** deviceName: what the user calls the receiving radio, kept with each alert so history shows it. */
    JSONArray geofenceChanges(String radio,String device,String deviceName,String node,NodePosition position) throws JSONException {
        double lat=position.latitude,lon=position.longitude,radius=position.uncertaintyRadius(radio);
        JSONArray changes=new JSONArray();if(!position.canTriggerGeofence(radio))return changes;
        long sampleTime=position.time()>0?position.time():position.receivedTime;
        if(sampleTime>0&&!MapLocationHistory.recent(sampleTime,System.currentTimeMillis()))return changes;
        SQLiteDatabase database=db();database.beginTransaction();
        try { boolean excluded=geofenceNodeExcluded(radio,node);JSONArray fences=items();for(int i=0;i<fences.length();i++){JSONObject item=fences.getJSONObject(i);if(!item.getString("kind").equals("geofence")||!item.getBoolean("enabled"))continue;
            JSONObject geometry=item.getJSONObject("geometry");if(!geometry.optString("type").equals("Polygon"))continue;
            JSONArray coordinates=geometry.getJSONArray("coordinates");double[][][] rings=new double[coordinates.length()][][];
            for(int r=0;r<rings.length;r++){JSONArray ring=coordinates.getJSONArray(r);rings[r]=new double[ring.length()][2];
                for(int p=0;p<ring.length();p++){JSONArray point=ring.getJSONArray(p);rings[r][p][0]=point.getDouble(0);rings[r][p][1]=point.getDouble(1);}}
            boolean inside=GeofenceGeometry.overlaps(rings,lat,lon,radius);String id=item.getString("id");boolean known=false;int old=0;
            int current=inside?(radius>0?2:1):0;
            try(Cursor c=db().rawQuery("SELECT inside FROM map_geofence_state WHERE item=? AND radio=? AND device=? AND node=?",new String[]{id,radio,device,node})){if(c.moveToFirst()){known=true;old=c.getInt(0);}}
            ContentValues v=new ContentValues();v.put("item",id);v.put("radio",radio);v.put("device",device);v.put("node",node);v.put("inside",current);db().insertWithOnConflict("map_geofence_state",null,v,SQLiteDatabase.CONFLICT_REPLACE);
            String event=GeofenceGeometry.event(known,old,current);
            if(event!=null&&!excluded){
                String name=node;
                try(Cursor c=database.rawQuery("SELECT name FROM map_nodes WHERE radio=? AND device=? AND id=?",new String[]{radio,device,node})){if(c.moveToFirst()&&!c.getString(0).isEmpty())name=c.getString(0);}
                JSONObject alert=new JSONObject().put("id",java.util.UUID.randomUUID().toString()).put("time",System.currentTimeMillis()).put("fence",id).put("title",item.getString("title")).put("node",node).put("name",name).put("radio",radio).put("device",device).put("lat",lat).put("lon",lon).put("event",event);
                alert.put("uncertaintyRadius",radius);if(deviceName!=null&&!deviceName.trim().isEmpty())alert.put("deviceName",deviceName.trim());saveAlert(alert);changes.put(alert);
            }
        }database.setTransactionSuccessful();return changes;
        }finally{database.endTransaction();}
    }
    JSONArray alerts() throws JSONException {
        JSONArray out=new JSONArray();try(Cursor c=db().rawQuery("SELECT body FROM map_alerts ORDER BY time DESC,id",null)){while(c.moveToNext())out.put(new JSONObject(c.getString(0)));}return out;
    }
    void deleteAlert(String id){db().delete("map_alerts","id=?",new String[]{id});}
    private void saveAlert(JSONObject alert) throws JSONException {
        if(!alert.getString("id").matches("[a-zA-Z0-9-]{1,80}")||!validIdentity(alert.getString("radio"),alert.getString("device"),alert.getString("node"))||!valid(alert.getDouble("lat"),alert.getDouble("lon")))throw new JSONException("Invalid geofence alert");
        ContentValues row=new ContentValues();row.put("id",alert.getString("id"));row.put("time",alert.getLong("time"));row.put("body",alert.toString());db().insertWithOnConflict("map_alerts",null,row,SQLiteDatabase.CONFLICT_IGNORE);
    }
    private static void validateGeometry(String type,JSONArray coordinates) throws JSONException {
        if(type.equals("Point")){validatePoint(coordinates);return;}
        JSONArray points=type.equals("Polygon")?coordinates.getJSONArray(0):coordinates;
        if(points.length()<(type.equals("Polygon")?4:2)||points.length()>5000)throw new JSONException("Invalid number of map points");
        for(int i=0;i<points.length();i++)validatePoint(points.getJSONArray(i));
        if(type.equals("Polygon")){
            JSONArray first=points.getJSONArray(0),last=points.getJSONArray(points.length()-1);
            if(first.getDouble(0)!=last.getDouble(0)||first.getDouble(1)!=last.getDouble(1))throw new JSONException("Area must close at its starting point");
        }
    }
    private static void validatePoint(JSONArray point) throws JSONException {
        if(point.length()!=2||!valid(point.getDouble(1),point.getDouble(0)))throw new JSONException("Invalid map coordinates");
    }
    JSONObject snapshot() throws JSONException {prune();pruneExpired(System.currentTimeMillis());return new JSONObject().put("nodes",nodes()).put("positions",positions("","","",0,0)).put("sharedPositions",MapLocationHistory.read(db())).put("routeBreaks",MapLocationHistory.breaks(db())).put("heard",heardEvents()).put("items",items()).put("alerts",alerts()).put("geofenceNodes",geofenceNodeSettings());}
    JSONObject backup() throws JSONException {
        prune();
        JSONArray fences=new JSONArray();try(Cursor c=db().rawQuery("SELECT item,radio,device,node,inside FROM map_geofence_state",null)){
            while(c.moveToNext())fences.put(new JSONObject().put("item",c.getString(0)).put("radio",c.getString(1)).put("device",c.getString(2)).put("node",c.getString(3)).put("inside",c.getInt(4)));
        }
        return new JSONObject().put("nodes",nodes()).put("positions",positions("","","",0,0,null)).put("sharedPositions",MapLocationHistory.read(db())).put("routeBreaks",MapLocationHistory.breaks(db())).put("heard",heardEvents(false)).put("items",items()).put("fenceState",fences).put("alerts",alerts()).put("geofenceNodes",geofenceNodeSettings());
    }
    void mergeBackup(JSONObject data) throws JSONException {
        if(data==null)return;SQLiteDatabase db=db();
        JSONArray ns=data.optJSONArray("nodes"),ps=data.optJSONArray("positions"),hs=data.optJSONArray("heard"),items=data.optJSONArray("items"),fs=data.optJSONArray("fenceState");
        if(ns==null||ps==null||hs==null||items==null)throw new JSONException("Invalid Map backup");
        JSONArray settings=data.optJSONArray("geofenceNodes");
        if(settings!=null)for(int i=0;i<settings.length();i++){
            JSONObject setting=settings.getJSONObject(i);String radio=setting.getString("radio"),node=setting.getString("node");
            if(!validIdentity(radio,node,node))continue;node=geofenceNodeKey(radio,node);
            long edited=setting.optLong("edited");
            try(Cursor c=db.rawQuery("SELECT edited FROM geofence_node_settings WHERE radio=? AND node=?",new String[]{radio,node})){
                if(c.moveToFirst()&&c.getLong(0)>=edited)continue;
            }
            ContentValues v=new ContentValues();v.put("radio",radio);v.put("node",node);v.put("excluded",setting.optBoolean("excluded")?1:0);v.put("edited",edited);
            db.insertWithOnConflict("geofence_node_settings",null,v,SQLiteDatabase.CONFLICT_REPLACE);
        }
        JSONArray alerts=data.optJSONArray("alerts");if(alerts!=null)for(int i=0;i<alerts.length();i++)saveAlert(alerts.getJSONObject(i));
        for(int i=0;i<ns.length();i++){JSONObject n=ns.getJSONObject(i);String radio=n.getString("radio"),device=n.getString("device"),id=n.getString("id");if(!validIdentity(radio,device,id))continue;
            ContentValues v=new ContentValues();v.put("radio",radio);v.put("device",device);v.put("id",id);v.put("name",n.optString("name",id));v.put("role",n.optString("role",""));if(n.has("lat")&&n.has("lon")&&valid(n.optDouble("lat"),n.optDouble("lon"))){v.put("lat",n.getDouble("lat"));v.put("lon",n.getDouble("lon"));}v.put("position_at",n.optLong("positionAt",0));NodePosition imported=backupPosition(n);if(imported.valid())putPosition(v,imported);db.insertWithOnConflict("map_nodes",null,v,SQLiteDatabase.CONFLICT_IGNORE);
        }
        for(int i=0;i<ps.length();i++){JSONObject p=ps.getJSONObject(i);String radio=p.getString("radio"),device=p.getString("device"),node=p.getString("node");double lat=p.getDouble("lat"),lon=p.getDouble("lon");long time=p.getLong("time");if(!validIdentity(radio,device,node)||!valid(lat,lon)||time<=0)continue;
            ContentValues v=new ContentValues();v.put("radio",radio);v.put("device",device);v.put("node",node);v.put("lat",lat);v.put("lon",lon);v.put("reported_at",time);NodePosition imported=backupPosition(p);if(imported.valid())putPosition(v,imported);db.insertWithOnConflict("map_positions",null,v,SQLiteDatabase.CONFLICT_IGNORE);
        }
        for(int i=0;i<hs.length();i++){JSONObject h=hs.getJSONObject(i);String radio=h.getString("radio"),device=h.getString("device"),node=h.getString("node");long time=h.getLong("time");if(!validIdentity(radio,device,node)||time<=0)continue;
            ContentValues v=new ContentValues();v.put("radio",radio);v.put("device",device);v.put("node",node);v.put("heard_at",time);db.insertWithOnConflict("map_heard",null,v,SQLiteDatabase.CONFLICT_IGNORE);
        }
        for(int i=0;i<items.length();i++)put(items.getJSONObject(i),true);
        if(fs!=null)for(int i=0;i<fs.length();i++){JSONObject f=fs.getJSONObject(i);ContentValues v=new ContentValues();v.put("item",f.getString("item"));v.put("radio",f.getString("radio"));v.put("device",f.getString("device"));v.put("node",f.getString("node"));v.put("inside",f.optInt("inside",0)==2?2:f.optInt("inside",0)!=0?1:0);db.insertWithOnConflict("map_geofence_state",null,v,SQLiteDatabase.CONFLICT_IGNORE);}
        JSONArray breaks=data.optJSONArray("routeBreaks");if(breaks!=null)for(int i=0;i<breaks.length();i++)MapLocationHistory.breakAfter(db,breaks.getJSONObject(i));
        MapLocationHistory.merge(db,data.optJSONArray("sharedPositions"));promoteSharedPositions();prune();
    }
    private static boolean validIdentity(String radio,String device,String node){return (radio.equals("mc")||radio.equals("mt"))&&device.length()>0&&device.length()<160&&node.length()>0&&node.length()<160;}
}
