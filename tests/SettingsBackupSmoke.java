package org.overmesh.android;

import android.content.SharedPreferences;
import android.util.JsonReader;
import java.io.StringReader;
import java.util.*;
import org.json.JSONObject;

/** A full-backup restore must never store a setting with a type that makes the app crash when it reads it. */
public final class SettingsBackupSmoke {
    static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);}

    /** Minimal in-memory SharedPreferences with Android's type rules (getLong on an int throws). */
    static final class Prefs implements SharedPreferences {
        final Map<String,Object> values=new HashMap<>();
        public Map<String,?> getAll(){return new HashMap<>(values);}
        public String getString(String k,String d){return values.containsKey(k)?(String)values.get(k):d;}
        public Set<String> getStringSet(String k,Set<String> d){return d;}
        public int getInt(String k,int d){return values.containsKey(k)?(Integer)values.get(k):d;}
        public long getLong(String k,long d){return values.containsKey(k)?(Long)values.get(k):d;}
        public float getFloat(String k,float d){return values.containsKey(k)?(Float)values.get(k):d;}
        public boolean getBoolean(String k,boolean d){return values.containsKey(k)?(Boolean)values.get(k):d;}
        public boolean contains(String k){return values.containsKey(k);}
        public Editor edit(){
            return new Editor(){
                public Editor putString(String k,String v){values.put(k,v);return this;}
                public Editor putStringSet(String k,Set<String> v){values.put(k,v);return this;}
                public Editor putInt(String k,int v){values.put(k,v);return this;}
                public Editor putLong(String k,long v){values.put(k,v);return this;}
                public Editor putFloat(String k,float v){values.put(k,v);return this;}
                public Editor putBoolean(String k,boolean v){values.put(k,v);return this;}
                public Editor remove(String k){values.remove(k);return this;}
                public Editor clear(){values.clear();return this;}
                public boolean commit(){return true;}
                public void apply(){}
            };
        }
        public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l){}
        public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l){}
    }

    public static void main(String[] args) throws Exception {
        // The backup file stores numbers as plain JSON; small longs come back as Integer.
        JSONObject restored=(JSONObject)HistoryBackup.readValue(new JsonReader(new StringReader(
            "{\"multi_send_cooldown_elapsed\":123456,\"multi_send_cooldown_wall\":1765700000000,\"multi_send_cooldown_boot\":7,"+
            "\"usage_recording_epoch\":42,\"chat_font_step\":2,\"message_audio\":true,\"tcp_host_mc\":\"10.0.0.2\"}")));
        check(restored.get("multi_send_cooldown_elapsed") instanceof Integer,"test premise: small numbers are read back as Integer");

        // What mergeSettings does for each key.
        Prefs prefs=new Prefs();SharedPreferences.Editor editor=prefs.edit();
        for(Iterator<String> keys=restored.keys();keys.hasNext();){
            String key=keys.next();
            if(prefs.contains(key)||SettingsBackup.deviceOnly(key))continue;
            SettingsBackup.put(editor,key,restored.get(key));
        }
        check(!prefs.contains("multi_send_cooldown_elapsed")&&!prefs.contains("multi_send_cooldown_wall")&&!prefs.contains("multi_send_cooldown_boot"),
            "the other phone's send cooldown is not restored");
        check(prefs.getLong("usage_recording_epoch",0)==42,"long settings are restored as long even when small");
        check(prefs.getInt("chat_font_step",0)==2&&prefs.getBoolean("message_audio",false)&&"10.0.0.2".equals(prefs.getString("tcp_host_mc","")),
            "ordinary settings are restored unchanged");

        // Phones that already restored a backup with the old code hold an int here: reading must not crash.
        Prefs broken=new Prefs();broken.values.put("multi_send_cooldown_elapsed",123456);
        boolean threw=false;try{broken.getLong("multi_send_cooldown_elapsed",0);}catch(ClassCastException e){threw=true;}
        check(threw,"test premise: getLong on an int setting throws");
        check(SettingsBackup.readLong(broken,"multi_send_cooldown_elapsed",0)==123456,"readLong copes with an int-typed setting");
        check(SettingsBackup.readLong(broken,"missing",-5)==-5,"readLong falls back when absent");
        check(SettingsBackup.readLong(prefs,"usage_recording_epoch",0)==42,"readLong reads a normal long");

        // Which saved radios need Bluetooth: USB has no address, TCP is tagged tcp://.
        check(KnownRadioTransport.bluetooth("AA:BB:CC:DD:EE:FF"),"a MAC address is Bluetooth");
        check(!KnownRadioTransport.bluetooth(""),"USB (no address) is not Bluetooth");
        check(!KnownRadioTransport.bluetooth("tcp://192.168.1.5:4403"),"TCP is not Bluetooth");
        System.out.println("Backup restore keeps setting types the app can read and skips phone-only timers");
    }
}
