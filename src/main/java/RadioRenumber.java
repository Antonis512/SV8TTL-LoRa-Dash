package org.overmesh.android;

import org.json.*;
import java.util.*;

/**
 * Meshtastic firmware 2.8 gives a radio a new node number, made from its public key, so a radio updated from 2.7
 * comes back with another ID. These are the rules that move everything saved under the old ID to the new one, also
 * when the radio has already been saved a second time. The database part is in RadioRenumberSql. Kept apart from
 * Android code so they can be tested.
 */
final class RadioRenumber {
    private RadioRenumber() {}

    static boolean valid(String from,String to){return RadioRenumberSql.valid(from,to);}

    /** Settings that hold lists of radios as text. */
    private static final Set<String> LISTS=new HashSet<>(Arrays.asList("notification_silences","tactical_mutes","member_config","lora_profiles_v1"));

    /** Settings to change: a null value removes the setting. What was set under the new ID always stays. */
    static Map<String,Object> settings(Map<String,?> saved,String from,String to) {
        if(!valid(from,to))throw new IllegalArgumentException("Invalid radio ID");
        Map<String,Object> changes=new LinkedHashMap<>();
        for(Map.Entry<String,?> e:saved.entrySet()) {
            String key=e.getKey();Object value=e.getValue();
            if(LISTS.contains(key)&&value instanceof String) {
                String text=(String)value;if(!text.contains(from))continue;
                try {changes.put(key,text.trim().startsWith("[")?rename(new JSONArray(text),from,to).toString():rename(new JSONObject(text),from,to).toString());}
                catch(JSONException unreadable) {}
                continue;
            }
            if(key.startsWith("nodes_selected_")){if(from.equals(value))changes.put(key,to);continue;}
            // "setting:mt:own radio:other node": only where the own radio stands, which is the first ID in the name.
            // favorite_intent and imported_contact:mt name a node on all radios, not the own radio.
            int at=key.indexOf('!');
            if(at<0||!key.startsWith(from,at)||key.length()>at+from.length()&&key.charAt(at+from.length())!=':'
                ||key.startsWith("favorite_intent:")||key.startsWith("imported_contact:mt:"))continue;
            changes.put(key,null);
            String moved=key.substring(0,at)+to+key.substring(at+from.length());
            if(!saved.containsKey(moved))changes.put(moved,value);
        }
        return changes;
    }
    private static JSONArray rename(JSONArray list,String from,String to) throws JSONException {
        JSONArray result=new JSONArray();for(int i=0;i<list.length();i++)result.put(value(list.get(i),from,to));return result;
    }
    private static JSONObject rename(JSONObject object,String from,String to) throws JSONException {
        JSONObject result=new JSONObject();
        for(Iterator<String> keys=object.keys();keys.hasNext();){
            String key=keys.next(),moved=key.replace(from,to);
            if(moved.equals(key)||!object.has(moved))result.put(moved,value(object.get(key),from,to));
        }
        return result;
    }
    private static Object value(Object value,String from,String to) throws JSONException {
        if(value instanceof JSONObject)return rename((JSONObject)value,from,to);
        if(value instanceof JSONArray)return rename((JSONArray)value,from,to);
        return value instanceof String?((String)value).replace(from,to):value;
    }

    /** Own radio of waiting jobs and destinations ("nodeId"). */
    static boolean destinations(JSONArray items,String from,String to) throws JSONException {
        boolean changed=false;
        for(int i=0;i<items.length();i++){
            JSONObject item=items.getJSONObject(i);
            if("mt".equals(item.optString("radio"))&&from.equals(item.optString("nodeId"))){item.put("nodeId",to);changed=true;}
        }
        return changed;
    }

    /** People linked to the old ID follow the radio. Returns the changed contacts. */
    static JSONArray contacts(JSONArray people,String from,String to,long edited) throws JSONException {
        JSONArray changed=new JSONArray();
        for(int i=0;i<people.length();i++){
            JSONObject person=people.getJSONObject(i);JSONArray nodes=person.optJSONArray("nodes");if(nodes==null)continue;
            boolean found=false,already=false;
            for(int n=0;n<nodes.length();n++){JSONObject node=nodes.getJSONObject(n);if(!"mt".equals(node.optString("radio")))continue;
                found|=from.equals(node.optString("id"));already|=to.equals(node.optString("id"));}
            if(!found)continue;
            JSONArray keep=new JSONArray();
            for(int n=0;n<nodes.length();n++){
                JSONObject node=nodes.getJSONObject(n);
                if("mt".equals(node.optString("radio"))&&from.equals(node.optString("id"))){if(already)continue;node.put("id",to);}
                keep.put(node);
            }
            changed.put(person.put("nodes",keep).put("edited",edited));
        }
        return changed;
    }
}
