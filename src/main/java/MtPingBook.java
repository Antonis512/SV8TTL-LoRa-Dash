package org.overmesh.android;

import org.json.*;
import java.util.*;

/**
 * MT Ping: one-off scheduled pings and the per-node ping log, kept on the phone.
 * A radio is the connected Meshtastic radio's own node ID; a peer is the pinged node's ID.
 * Thread-safe: the page reads it from the WebView bridge thread.
 */
final class MtPingBook {
    static final int LOG_LIMIT=50, NODE_SCHEDULE_LIMIT=10, SCHEDULE_LIMIT=50;
    static final long MIN_AHEAD=60_000L, MAX_AHEAD=30L*24*3600_000L;
    /** A scheduled ping found this much past its time was due while the app was not running. */
    static final long MISSED_AFTER=5*60_000L;

    private final JSONArray schedules;
    private final JSONObject logs;

    MtPingBook(String saved) {
        JSONArray s=new JSONArray();JSONObject l=new JSONObject();
        try {JSONObject root=new JSONObject(saved==null||saved.isEmpty()?"{}":saved);
            s=root.optJSONArray("schedules")!=null?root.getJSONArray("schedules"):s;
            l=root.optJSONObject("logs")!=null?root.getJSONObject("logs"):l;
        } catch(JSONException ignored) {}
        schedules=s;logs=l;
    }
    static boolean validNode(String id){return id!=null&&id.matches("![0-9a-fA-F]{8}")&&!id.matches("!(00000000|ffffffff)");}
    private static String key(String radio,String peer){return radio.toLowerCase(Locale.ROOT)+"|"+peer.toLowerCase(Locale.ROOT);}
    private static boolean same(JSONObject s,String radio,String peer){return key(s.optString("radio"),s.optString("peer")).equals(key(radio,peer));}

    synchronized String save() {
        try {return new JSONObject().put("schedules",schedules).put("logs",logs).toString();}
        catch(JSONException e){return "{}";}
    }

    synchronized JSONObject schedule(String radio,String peer,long at,long now) throws JSONException {
        if(!validNode(radio)||!validNode(peer)||radio.equalsIgnoreCase(peer))throw new IllegalArgumentException("Choose a Meshtastic node");
        if(at<now+MIN_AHEAD)throw new IllegalArgumentException("Choose a time at least 1 minute from now");
        if(at>now+MAX_AHEAD)throw new IllegalArgumentException("Choose a time within 30 days");
        int node=0;
        for(int i=0;i<schedules.length();i++){
            JSONObject s=schedules.getJSONObject(i);
            if(same(s,radio,peer)){node++;if(Math.abs(s.optLong("at")-at)<MIN_AHEAD)throw new IllegalArgumentException("A ping is already scheduled for that minute");}
        }
        if(node>=NODE_SCHEDULE_LIMIT)throw new IllegalArgumentException("This node already has 10 scheduled pings");
        if(schedules.length()>=SCHEDULE_LIMIT)throw new IllegalArgumentException("Cancel a scheduled ping first (maximum 50)");
        JSONObject item=new JSONObject().put("id",UUID.randomUUID().toString()).put("radio",radio).put("peer",peer).put("at",at);
        schedules.put(item);return item;
    }
    synchronized boolean cancel(String id) {
        for(int i=0;i<schedules.length();i++)if(schedules.optJSONObject(i).optString("id").equals(id)){schedules.remove(i);return true;}
        return false;
    }
    /** Removes and returns the scheduled pings whose time has come, oldest first. */
    synchronized List<JSONObject> takeDue(long now) {
        List<JSONObject> due=new ArrayList<>();
        for(int i=schedules.length()-1;i>=0;i--){JSONObject s=schedules.optJSONObject(i);if(s!=null&&s.optLong("at")<=now){due.add(s);schedules.remove(i);}}
        due.sort(Comparator.comparingLong(s->s.optLong("at")));return due;
    }
    static boolean missed(JSONObject schedule,long now){return now-schedule.optLong("at")>MISSED_AFTER;}
    synchronized long nextDue() {
        long next=Long.MAX_VALUE;for(int i=0;i<schedules.length();i++)next=Math.min(next,schedules.optJSONObject(i).optLong("at"));return next;
    }
    synchronized JSONArray schedules(String radio,String peer) {
        List<JSONObject> rows=new ArrayList<>();
        for(int i=0;i<schedules.length();i++){JSONObject s=schedules.optJSONObject(i);if(same(s,radio,peer))rows.add(s);}
        rows.sort(Comparator.comparingLong(s->s.optLong("at")));return new JSONArray(rows);
    }

    /** result: "ok", "failed", "missed" or "skipped". */
    synchronized void record(String radio,String peer,JSONObject entry) {
        try {
            JSONArray log=logs.optJSONArray(key(radio,peer));if(log==null){log=new JSONArray();logs.put(key(radio,peer),log);}
            log.put(entry);while(log.length()>LOG_LIMIT)log.remove(0);
        } catch(JSONException ignored) {}
    }
    /** Newest first. */
    synchronized JSONArray log(String radio,String peer) {
        JSONArray log=logs.optJSONArray(key(radio,peer)),out=new JSONArray();
        if(log!=null)for(int i=log.length()-1;i>=0;i--)out.put(log.opt(i));
        return out;
    }
    synchronized JSONObject last(String radio,String peer) {
        JSONArray log=logs.optJSONArray(key(radio,peer));
        if(log!=null)for(int i=log.length()-1;i>=0;i--){JSONObject e=log.optJSONObject(i);String r=e==null?"":e.optString("result");if(r.equals("ok")||r.equals("failed"))return e;}
        return null;
    }
    /** The radios that have pings or scheduled pings of this node. */
    synchronized java.util.Set<String> radios(String peer) {
        java.util.Set<String> ids=new java.util.TreeSet<>();String end=key("",peer);
        for(java.util.Iterator<String> i=logs.keys();i.hasNext();){String k=i.next();if(k.endsWith(end))ids.add(k.substring(0,k.length()-end.length()));}
        for(int i=0;i<schedules.length();i++){String radio=schedules.optJSONObject(i).optString("radio");if(same(schedules.optJSONObject(i),radio,peer))ids.add(radio.toLowerCase(Locale.ROOT));}
        return ids;
    }
    synchronized void clearLog(String radio,String peer){logs.remove(key(radio,peer));}
    /** Drops scheduled pings and the log for a node the app forgets. */
    synchronized void forget(String radio,String peer) {
        clearLog(radio,peer);
        for(int i=schedules.length()-1;i>=0;i--)if(same(schedules.optJSONObject(i),radio,peer))schedules.remove(i);
    }

    /** The user's own radio has a new ID: its scheduled pings and logs follow it. */
    synchronized void renumber(String from,String to) {
        try {
            for(int i=0;i<schedules.length();i++){JSONObject s=schedules.getJSONObject(i);if(from.equalsIgnoreCase(s.optString("radio")))s.put("radio",to);}
            String prefix=key(from,"");List<String> moved=new ArrayList<>();
            for(Iterator<String> i=logs.keys();i.hasNext();){String k=i.next();if(k.startsWith(prefix))moved.add(k);}
            for(String k:moved){
                JSONArray all=logs.getJSONArray(k),later=logs.optJSONArray(key(to,k.substring(prefix.length())));
                if(later!=null)for(int i=0;i<later.length();i++)all.put(later.get(i));
                while(all.length()>LOG_LIMIT)all.remove(0);
                logs.remove(k);logs.put(key(to,k.substring(prefix.length())),all);
            }
        } catch(JSONException ignored) {}
    }

    static JSONObject entry(long time,String result,boolean scheduled) throws JSONException {
        return new JSONObject().put("time",time).put("result",result).put("scheduled",scheduled);
    }
}
