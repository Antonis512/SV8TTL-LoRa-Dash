package org.overmesh.android;

import java.util.*;
import org.json.*;

/** A radio updated to firmware 2.8 has a new node number: settings, jobs, pings, copies and linked people follow it. */
public final class RadioRenumberSmoke {
    static final String OLD="!89eb75a2",NEW="!4f1c20d7";
    static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);}
    public static void main(String[] args) throws Exception {
        check(RadioRenumber.valid(OLD,NEW)&&!RadioRenumber.valid(OLD,OLD)&&!RadioRenumber.valid("",NEW)&&!RadioRenumber.valid("89eb75a2",NEW)&&!RadioRenumber.valid(OLD,"aabbccddeeff"),"IDs");
        Map<String,Object> saved=new HashMap<>();
        saved.put("radio_favorite:mt:"+OLD+":!aaaa0001",true);
        saved.put("radio_favorite:mt:"+OLD+":!aaaa0002",true);saved.put("radio_favorite:mt:"+NEW+":!aaaa0002",false);
        saved.put("radio_favorite:mt:!11112222:"+OLD,true); // Another radio's star for this node.
        saved.put("own_favorite:"+OLD,true);saved.put("node_name_mt:"+OLD,"Base");saved.put("radio_rf:mt:"+OLD,"Long Fast");
        saved.put("imported_contact:"+OLD+":!aaaa0001",true);saved.put("imported_contact:mt:"+OLD,true);saved.put("favorite_intent:mt:"+OLD,"x:true");
        saved.put("own_favorite:"+OLD+"9",true);saved.put("nodes_selected_mt",OLD);saved.put("nodes_selected_mc","aabb");saved.put("sound_mode","all");
        saved.put("tactical_mutes","{\"mt:"+OLD+":0\":{\"until\":1},\"mt:"+NEW+":0\":{\"until\":2},\"mt:"+OLD+":1\":{\"until\":3}}");
        saved.put("member_config","{\"channels\":{\"mt:"+OLD+"\":[{\"index\":1}]},\"enabled\":true}");
        saved.put("lora_profiles_v1","[{\"radio\":\"mt\",\"device\":\""+OLD+"\"}]");saved.put("notification_silences","{not json "+OLD);
        Map<String,Object> changes=RadioRenumber.settings(saved,OLD,NEW);
        check(Boolean.TRUE.equals(changes.get("radio_favorite:mt:"+NEW+":!aaaa0001"))&&changes.containsKey("radio_favorite:mt:"+OLD+":!aaaa0001")&&changes.get("radio_favorite:mt:"+OLD+":!aaaa0001")==null,"Own radio's settings move");
        check(!changes.containsKey("radio_favorite:mt:"+NEW+":!aaaa0002"),"What is set under the new number stays");
        check("Base".equals(changes.get("node_name_mt:"+NEW))&&Boolean.TRUE.equals(changes.get("own_favorite:"+NEW))&&"Long Fast".equals(changes.get("radio_rf:mt:"+NEW))&&Boolean.TRUE.equals(changes.get("imported_contact:"+NEW+":!aaaa0001")),"Name, star and radio settings");
        for(String other:new String[]{"radio_favorite:mt:!11112222:"+OLD,"imported_contact:mt:"+OLD,"favorite_intent:mt:"+OLD,"own_favorite:"+OLD+"9","nodes_selected_mc","sound_mode","notification_silences"})check(!changes.containsKey(other),"Untouched: "+other);
        check(NEW.equals(changes.get("nodes_selected_mt")),"Selected radio");
        JSONObject mutes=new JSONObject((String)changes.get("tactical_mutes"));
        check(mutes.length()==2&&mutes.getJSONObject("mt:"+NEW+":0").getInt("until")==2&&mutes.getJSONObject("mt:"+NEW+":1").getInt("until")==3,"Muted channels");
        JSONObject member=new JSONObject((String)changes.get("member_config"));check(member.getBoolean("enabled")&&member.getJSONObject("channels").has("mt:"+NEW),"Member channels");
        check(new JSONArray((String)changes.get("lora_profiles_v1")).getJSONObject(0).getString("device").equals(NEW),"Settings profiles");

        JSONArray jobs=new JSONArray("[{\"radio\":\"mt\",\"nodeId\":\""+OLD+"\",\"peer\":\"!aaaa0001\"},{\"radio\":\"mc\",\"nodeId\":\"aabb\"}]");
        check(RadioRenumber.destinations(jobs,OLD,NEW)&&jobs.getJSONObject(0).getString("nodeId").equals(NEW)&&!RadioRenumber.destinations(jobs,OLD,NEW),"Waiting jobs");

        JSONArray people=new JSONArray("[{\"id\":\"1\",\"edited\":1,\"nodes\":[{\"radio\":\"mt\",\"id\":\""+OLD+"\",\"name\":\"n\"}]},{\"id\":\"2\",\"nodes\":[{\"radio\":\"mt\",\"id\":\""+OLD+"\"},{\"radio\":\"mt\",\"id\":\""+NEW+"\"}]},{\"id\":\"3\",\"nodes\":[{\"radio\":\"mc\",\"id\":\"aabb\"}]},{\"id\":\"4\"}]");
        JSONArray changed=RadioRenumber.contacts(people,OLD,NEW,9);
        check(changed.length()==2&&changed.getJSONObject(0).getJSONArray("nodes").getJSONObject(0).getString("id").equals(NEW)&&changed.getJSONObject(0).getLong("edited")==9&&changed.getJSONObject(1).getJSONArray("nodes").length()==1,"Linked people");

        MtPingBook pings=new MtPingBook("{}");
        pings.schedule(OLD,"!aaaa0001",200000,1000);pings.record(OLD,"!aaaa0001",MtPingBook.entry(1,"ok",false));pings.record(NEW,"!aaaa0001",MtPingBook.entry(2,"failed",false));pings.record("!11112222","!aaaa0001",MtPingBook.entry(3,"ok",false));
        pings.renumber(OLD,NEW);
        check(pings.schedules(NEW,"!aaaa0001").length()==1&&pings.log(NEW,"!aaaa0001").length()==2&&pings.log(NEW,"!aaaa0001").getJSONObject(0).getLong("time")==2&&pings.radios("!aaaa0001").size()==2,"Pings, newest first");

        Map<String,String> disk=new HashMap<>();disk.put("copy:mt:"+OLD+":!aaaa0001","pending");disk.put("copy:mt:"+NEW+":!aaaa0002","pending");
        NodeCopyBook copies=new NodeCopyBook(new NodeCopyBook.Store(){
            public Map<String,String> all(){return new HashMap<>(disk);}public void put(String k,String v){disk.put(k,v);}public void remove(Collection<String> k){disk.keySet().removeAll(k);}});
        copies.renumber("mt",OLD,NEW);
        check(copies.pending("mt",NEW).size()==2&&copies.pending("mt",OLD).isEmpty()&&disk.size()==2&&disk.containsKey("copy:mt:"+NEW+":!aaaa0001"),"Waiting copies");
        System.out.println("Radio with a new number: settings, jobs, pings, copies and linked people follow it");
    }
}
