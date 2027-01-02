package org.overmesh.android;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanRecord;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.PackageInfo;
import android.content.pm.Signature;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.usb.UsbManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.os.SystemClock;
import android.provider.Settings;
import android.provider.OpenableColumns;
import android.net.Uri;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioAttributes;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.content.ActivityNotFoundException;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.graphics.Insets;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.webkit.JavascriptInterface;
import android.webkit.JsResult;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import androidx.webkit.WebViewAssetLoader;
import androidx.core.content.FileProvider;
import com.hoho.android.usbserial.driver.UsbSerialDriver;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Iterator;
import java.util.TreeMap;
import java.io.InputStream;
import java.io.FilterInputStream;
import java.io.OutputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.File;
import java.nio.charset.StandardCharsets;

public final class MainActivity extends Activity {
    private String ui(String text){return AppLanguage.text(this,text);}
    private static final int PERSISTENT_LOCATION_PERMISSION=497;
    private RadioCopyUi radioCopyUi;
    private NodeContactUi nodeContactUi;
    private NodeContactUi nodeContacts(){if(nodeContactUi==null)nodeContactUi=new NodeContactUi(this,c->{ensureRadioCopy();radioCopyUi.importContact(c);});return nodeContactUi;}
    private static String keptNodeKey(String radio,String id){
        String key=id==null?"":id.toLowerCase(java.util.Locale.ROOT);
        return radio+":"+("mc".equals(radio)&&key.length()>12?key.substring(0,12):key);
    }
    /** Nodes the 30-day clean-up never removes: favourites, the user's own radios and nodes linked to a person. */
    private MapLocationHistory.NodeKeep nodesKeptPastRetention(){
        java.util.Set<String> anyDevice=new java.util.HashSet<>();
        for(ChatStore.KnownRadio known:chatStore.radios())anyDevice.add(keptNodeKey(known.radio,known.id));
        try{
            JSONArray people=ContactsStore.all(chatStore);
            for(int i=0;i<people.length();i++){
                JSONArray nodes=people.getJSONObject(i).optJSONArray("nodes");if(nodes==null)continue;
                for(int j=0;j<nodes.length();j++){JSONObject n=nodes.optJSONObject(j);if(n!=null)anyDevice.add(keptNodeKey(n.optString("radio"),n.optString("id")));}
            }
        }catch(Exception error){return null;} // Unsure who is linked: skip node clean-up this time.
        for(Map.Entry<String,?> entry:getPreferences(0).getAll().entrySet())
            if(entry.getKey().startsWith("radio_favorite:")&&Boolean.TRUE.equals(entry.getValue())){
                String[] parts=entry.getKey().split(":",4); // radio_favorite:radio:device:node
                if(parts.length==4)anyDevice.add(keptNodeKey(parts[1],parts[3]));
            }
        return (radio,device,id)->anyDevice.contains(keptNodeKey(radio,id));
    }
    private boolean importedShortId(String radio,String id){
        if(id.length()!=12)return false;
        String prefix="imported_contact:"+radio+":"+id;
        for(Map.Entry<String,?> entry:getPreferences(0).getAll().entrySet())if(entry.getKey().startsWith(prefix)&&Boolean.TRUE.equals(entry.getValue()))return true;
        return false;
    }
    private boolean importedNode(String radio,String id){return getPreferences(0).getBoolean("imported_contact:"+radio+":"+id,false)||importedShortId(radio,id);}
    private void ensureRadioCopy(){
        if(radioCopyUi==null)radioCopyUi=new RadioCopyUi(this,new RadioCopyUi.Host(){
            public void checkAccess(){
                try{if(new JSONObject(getPreferences(0).getString("member_config","{}")).optBoolean("enabled"))throw new IllegalArgumentException("Radio settings are unavailable in member mode.");}
                catch(JSONException e){throw new IllegalArgumentException("Could not check member settings.");}
            }
            public List<RadioCopyUi.Radio> radios(){
                List<RadioCopyUi.Radio> result=new ArrayList<>();
                for(RadioSession session:sessions.values()){
                    final int generation=session.generation;
                    result.add(new RadioCopyUi.Radio(){
                        public Object token(){return session;}
                        public String id(){return session.ownId;}
                        public String name(){return session.ownName.isEmpty()?session.name:session.ownName;}
                        public boolean mc(){return session.meshcore;}
                        public boolean valid(){return session.generation==generation&&session.connected&&!session.loading&&session.protocol!=null&&!session.ownId.isEmpty();}
                        public void check(){
                            checkConnectivityAccess(session);
                            if(!valid()||!session.protocol.transferReady()||session.protocol.connectivityAdmin().blocked()||session.protocol.loraAdmin().blocked()||session.protocol.channelAdmin().blocked()||session.protocol.favoriteAdmin().blocked()||!session.favoriteInFlight.isEmpty()||!session.ignoreInFlight.isEmpty())throw new IllegalArgumentException("The radio is still saving favorites or settings.");
                            if(!session.splitSends.isEmpty())throw new IllegalArgumentException("A message is still being sent.");
                        }
                        public void send(byte[] b){session.send(b);}
                        public void disconnect(){session.close();publish();}
                        public int nodes(){return session.knownNodes.size();}
                    });
                }
                return result;
            }
            public void imported(String radio,java.util.Collection<String> ids){
                android.content.SharedPreferences.Editor edit=getPreferences(0).edit();
                for(String id:ids)edit.putBoolean("imported_contact:"+radio+":"+id,true);
                edit.commit();publish();
            }
            public boolean visible(){return visible;}
            public void notice(String title,String text){MessageNotifications.showCopy(MainActivity.this,title,text);}
            public void progress(int percent){copyProgress(percent);}
        });
    }
    private android.os.PowerManager.WakeLock copyWake;
    /** Shows the running copy in the notification, and keeps the phone awake while it goes on with the screen off. */
    private void copyProgress(int percent){
        if(percent<0){if(copyWake!=null&&copyWake.isHeld())copyWake.release();}
        else if(copyWake==null||!copyWake.isHeld()){
            if(copyWake==null){copyWake=getSystemService(android.os.PowerManager.class).newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK,"SV8TTL:copy-radio");copyWake.setReferenceCounted(false);}
            copyWake.acquire(1800000L);
        }
        if(!closing)updateRunningNotification();
    }
    private boolean copying(RadioSession s){return s!=null&&radioCopyUi!=null&&radioCopyUi.busy(s);}
    private String copyBusyText(RadioSession s){
        int percent=radioCopyUi.percent();
        return (s.ownName.isEmpty()?s.name:s.ownName)+(percent<0?"":" · "+percent+"%")+"\n\n"+ui("Copy Radio is using this radio now, so this was not sent or changed. Try again when the copy has finished. Your other radios work as usual.");
    }
    /** Tells the user why this radio cannot be used now. A typed message stays in its box. */
    private boolean copyBlocks(RadioSession s){
        if(!copying(s))return false;
        debug(s.key+" refused: radio copy in progress");
        if(pageReady&&web!=null)web.evaluateJavascript("window.onRadioCopying("+JSONObject.quote(copyBusyText(s))+")",null);
        return true;
    }
    /** Leaving the radio, or the app, in the middle of a copy is asked first. s is null for all radios. */
    private void leaveCopy(RadioSession s,String leave,Runnable action){
        if(radioCopyUi==null||!(s==null?radioCopyUi.isBusy():copying(s))){action.run();return;}
        new AlertDialog.Builder(this).setTitle(ui("Copy Radio is still working"))
            .setMessage(ui("This stops the copy. Values already sent stay on the radio, and Verify last copy shows what is missing."))
            .setNegativeButton(ui("Keep copying"),null).setPositiveButton(ui(leave),(dialog,which)->action.run()).show();
    }
    private void openRadioCopy(boolean contactsOnly){ensureRadioCopy();radioCopyUi.open(contactsOnly);}
    private PersistentJobs persistentJobs;
    private boolean persistentComposing,persistentNativeComposer;
    private Location persistentFix;
    private LocationListener persistentLocationListener;
    private final Runnable persistentRunner=new Runnable(){public void run(){
        if(closing)return;
        if(persistentJobs!=null)persistentJobs.tick(); // A radio in use by Copy Radio gives a reason to wait.
        main.postDelayed(this,1000);
    }};
    private void initPersistentJobs(){
        try {
            persistentJobs=new PersistentJobs(new PersistentJobs.Host(){
                public long elapsed(){return SystemClock.elapsedRealtime();}
                public long wall(){return System.currentTimeMillis();}
                public void save(String json)throws Exception{
                    if(!getSharedPreferences("persistent_jobs",0).edit().putString("jobs",json).commit())throw new IOException("Cannot save persistent jobs");
                }
                public String waitReason(JSONObject job)throws Exception{
                    RadioSession s=chainRadio(job);if(s==null||s.protocol==null)return "Disconnected — waiting for original radio";
                    if(copying(s))return "Waiting for Copy Radio to finish on this radio";
                    try{validatePersistentTarget(job,s,false);}catch(Exception e){return "Destination unavailable — check original radio and channel";}
                    if(job.optBoolean("location")&&checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED)return "Precise location permission required";
                    return "";
                }
                public boolean busy(JSONObject job){
                    if(resumed&&(persistentComposing||persistentNativeComposer))return true;
                    if(sendChain!=null&&!sendChain.data.optBoolean("paused",true)&&chainUnfinished())return true;
                    for(RadioSession s:sessions.values()){
                        if(!s.splitSends.isEmpty()||!s.pendingSends.isEmpty()||!s.outgoingWrites.isEmpty())return true;
                        if(s.protocol instanceof MeshCoreProtocol&&s.connected&&((MeshCoreProtocol)s.protocol).busyForSend())return true;
                        for(ChatEntry e:s.trackedMessages.values())if(e.delivery.equals("queued")||e.delivery.equals("sent_to_radio")||e.delivery.equals("accepted")||e.delivery.startsWith("sending:"))return true;
                    }
                    return false;
                }
                public double[] location(){
                    Location f=persistentFix;
                    if(f==null||!f.hasAccuracy()||!PersistentPolicy.fresh(SystemClock.elapsedRealtime(),f.getElapsedRealtimeNanos()/1000000,f.getAccuracy())||!MapData.valid(f.getLatitude(),f.getLongitude()))return null;
                    return new double[]{f.getLatitude(),f.getLongitude()};
                }
                public long send(JSONObject job,String text,double[] fix)throws Exception{return dispatchPersistent(job,text,fix);}
                public void stopAttempts(JSONObject job){stopPersistentAttempts(job);}
                public void changed(){syncPersistentLocation();notificationText="";publish();}
            },getSharedPreferences("persistent_jobs",0).getString("jobs","[]"));
            main.postDelayed(persistentRunner,1000);
        }catch(Exception e){debug("Cannot restore persistent jobs: "+e.getClass().getSimpleName());}
    }
    // MT Ping: a silent Meshtastic reachability check, sent now or at one-off scheduled times (MtPingBook).
    private MtPingBook mtPings;
    private static final class MtPingAttempt {
        final String radio,peer,sessionKey;final boolean scheduled;final long started,wallStarted,deadline;
        MtPingAttempt(String radio,String peer,String sessionKey,boolean scheduled,long started,long wallStarted,long deadline){
            this.radio=radio;this.peer=peer;this.sessionKey=sessionKey;this.scheduled=scheduled;this.started=started;this.wallStarted=wallStarted;this.deadline=deadline;
        }
    }
    private final Map<Long,MtPingAttempt> mtPingAttempts=new LinkedHashMap<>();
    private final Runnable mtPingRunner=new Runnable(){public void run(){
        if(closing)return;
        runDueMtPings();
        main.postDelayed(this,15000);
    }};
    private void initMtPings(){
        mtPings=new MtPingBook(getSharedPreferences("mt_pings",0).getString("data","{}"));
        main.postDelayed(mtPingRunner,5000);
    }
    private void saveMtPings(){if(mtPings!=null)getSharedPreferences("mt_pings",0).edit().putString("data",mtPings.save()).apply();}
    private RadioSession mtPingSession(String radio){
        for(RadioSession s:sessions.values())
            if(!s.meshcore&&s.protocol!=null&&s.connected&&!s.loading&&s.ownId.equalsIgnoreCase(radio))return s;
        return null;
    }
    private void runDueMtPings(){
        if(mtPings==null)return;
        long now=System.currentTimeMillis();
        List<JSONObject> due=mtPings.takeDue(now);if(due.isEmpty())return;
        saveMtPings();
        for(JSONObject d:due){
            String radio=d.optString("radio"),peer=d.optString("peer");
            try{
                if(MtPingBook.missed(d,now)){recordMtPing(radio,peer,MtPingBook.entry(d.optLong("at"),"missed",true).put("detail","The app was not running at the scheduled time."));continue;}
                RadioSession s=mtPingSession(radio);
                if(s==null){recordMtPing(radio,peer,MtPingBook.entry(d.optLong("at"),"skipped",true).put("detail","The radio was not connected."));continue;}
                if(copying(s)){recordMtPing(radio,peer,MtPingBook.entry(d.optLong("at"),"skipped",true).put("detail","The radio was in use by Copy Radio."));continue;}
                sendMtPing(s,peer,true);
            }catch(JSONException ignored){}
        }
    }
    private boolean mtPingPending(String radio,String peer){
        for(MtPingAttempt a:mtPingAttempts.values())if(a.radio.equalsIgnoreCase(radio)&&a.peer.equalsIgnoreCase(peer))return true;
        return false;
    }
    private void sendMtPing(RadioSession s,String peer,boolean scheduled) throws JSONException {
        String radio=s.ownId;long wall=System.currentTimeMillis();
        NodeEntry entry=s.knownNodes.get(peer);
        if(entry==null){recordMtPing(radio,peer,MtPingBook.entry(wall,scheduled?"skipped":"failed",scheduled).put("detail","The node is not in this radio's node list."));return;}
        if(mtPingPending(radio,peer)){
            if(scheduled)recordMtPing(radio,peer,MtPingBook.entry(wall,"skipped",true).put("detail","The previous ping to this node was still waiting for a reply."));
            else pushMtPing(radio,peer,"A ping to this node is already waiting for a reply.");
            return;
        }
        long token=0;
        try{
            byte[] payload=s.protocol.nodeCommand("mtping",peer,"",entry.channel);
            token=s.protocol.lastRequestId();
            int timeout=requestTimeoutSeconds("mtping");long started=SystemClock.elapsedRealtime();
            mtPingAttempts.put(token,new MtPingAttempt(radio,peer,s.key,scheduled,started,wall,started+timeout*1000L));
            s.sendTracked(payload);
            long sent=token;
            main.postDelayed(()->finishMtPing(sent,"timeout:"+timeout,-1,null,null,0),timeout*1000L);
            debug(s.key+" MT Ping to "+peer+(scheduled?" (scheduled)":""));
            pushMtPing(radio,peer,"");
        }catch(IllegalArgumentException error){
            if(token!=0){mtPingAttempts.remove(token);s.protocol.expireRequest(token);}
            recordMtPing(radio,peer,MtPingBook.entry(wall,"failed",scheduled).put("detail",error.getMessage()));
        }
    }
    // "Copy to my radios": adds a node one radio knows to the user's other radios of the same network.
    private NodeCopyBook nodeCopies;
    private void initNodeCopies(){
        SharedPreferences saved=getSharedPreferences("node_copies",0);
        nodeCopies=new NodeCopyBook(new NodeCopyBook.Store(){
            public Map<String,String> all(){Map<String,String> all=new java.util.HashMap<>();for(Map.Entry<String,?> e:saved.getAll().entrySet())if(e.getValue() instanceof String)all.put(e.getKey(),(String)e.getValue());return all;}
            public void put(String key,String value){saved.edit().putString(key,value).apply();}
            public void remove(java.util.Collection<String> keys){SharedPreferences.Editor edit=saved.edit();for(String key:keys)edit.remove(key);edit.apply();}
        });
        java.util.Set<String> listed=new java.util.HashSet<>();
        try(Cursor c=chatStore.getReadableDatabase().rawQuery("SELECT DISTINCT radio,id FROM map_nodes",null)){
            while(c.moveToNext())listed.add(c.getString(0)+":"+c.getString(1));
            nodeCopies.prune(listed);
        }catch(RuntimeException error){debug("Saved node details not tidied: "+error.getClass().getSimpleName());}
    }
    /** Adds one waiting node to this radio when it is idle. A connection lost half-way leaves it waiting for the next one. */
    private boolean pumpNodeCopies(RadioSession s){
        if(nodeCopies==null||!s.connected||s.loading||s.ownId.isEmpty()||s.protocol==null||!s.copyInFlight.isEmpty()||!s.removeInFlight.isEmpty()||!s.favoriteInFlight.isEmpty()||!s.ignoreInFlight.isEmpty()
            ||s.protocol.favoriteAdmin().blocked()||copying(s))return false;
        long now=SystemClock.elapsedRealtime();if(now<s.copyPumpAt)return false;s.copyPumpAt=now+1000;
        String radio=s.meshcore?"mc":"mt";
        for(String id:nodeCopies.pending(radio,s.ownId)){
            NodeContact contact=nodeCopies.contact(radio,id);if(contact==null)continue; // Until a radio that knows it reports its details.
            if(s.protocol.hasContact(contact)){nodeCopies.clear(radio,s.ownId,id);pushNodeCopy(radio,id);continue;}
            java.util.Set<String> kept=new java.util.HashSet<>();
            for(Map<String,Boolean> marks:java.util.Arrays.asList(s.radioFavorites,s.radioIgnored))for(Map.Entry<String,Boolean> e:marks.entrySet())if(Boolean.TRUE.equals(e.getValue())&&!e.getKey().equals(s.ownId))kept.add(e.getKey());
            if(!kept.contains(id)&&!s.protocol.hasNodeRoom(kept.size())){nodeCopies.failed(radio,s.ownId,id,"No room: this radio is full of favorites. Remove some of them first.");pushNodeCopy(radio,id);continue;}
            try{
                byte[] frame=s.protocol.addToRadio(contact);
                s.copyInFlight=id;
                if(!s.knownNodes.containsKey(id))markCopied(s,contact,true);
                debug(s.key+" adding node "+id+" known by another radio");
                s.send(frame);pushNodeCopy(radio,id);return true;
            }catch(UnsupportedOperationException never){nodeCopies.failed(radio,s.ownId,id,never.getMessage());pushNodeCopy(radio,id);}
            catch(IllegalArgumentException busy){return false;}
        }
        return false;
    }
    /** Like a node added with Import node: listed as Imported and announced as neither heard nor new. */
    private void markCopied(RadioSession s,NodeContact contact,boolean copied){
        SharedPreferences.Editor edit=getPreferences(0).edit();String setting="imported_contact:"+s.ownId+":"+contact.id;
        if(copied)edit.putBoolean(setting,true);else edit.remove(setting);
        if(copied&&!s.meshcore)edit.putBoolean("mt_seen_identity:"+s.ownId+":"+contact.id,true);
        edit.apply();
    }
    private void pushNodeCopy(String radio,String id){
        if(!pageReady||closing||nodeCopies==null)return;
        try{
            NodeContact contact=nodeCopies.contact(radio,id);
            Map<String,JSONObject> radios=new LinkedHashMap<>();
            for(ChatStore.KnownRadio known:chatStore.radios())if(known.radio.equals(radio)&&!known.id.equalsIgnoreCase(id))
                radios.put(known.id,new JSONObject().put("id",known.id).put("name",known.name.isEmpty()?known.id:known.name).put("connected",false).put("listed",chatStore.nodeListed(radio,known.id,id)));
            for(RadioSession s:sessions.values())if(s.meshcore==radio.equals("mc")&&s.connected&&!s.loading&&s.protocol!=null&&!s.ownId.isEmpty()&&!s.ownId.equalsIgnoreCase(id))
                radios.put(s.ownId,new JSONObject().put("id",s.ownId).put("name",s.ownName.isEmpty()?s.name:s.ownName).put("connected",true)
                    .put("listed",contact==null?s.knownNodes.containsKey(id):s.protocol.hasContact(contact)).put("copying",id.equals(s.copyInFlight)));
            JSONArray list=new JSONArray();
            for(JSONObject r:radios.values()){
                String device=r.getString("id"),failure=nodeCopies.failure(radio,device,id);boolean connected=r.getBoolean("connected"),has=r.getBoolean("listed");
                String state=r.optBoolean("copying")?"copying":connected&&has?"has":nodeCopies.pending(radio,device,id)?"pending":!failure.isEmpty()?"failed":has?"had":"missing";
                list.put(new JSONObject().put("id",device).put("name",r.getString("name")).put("connected",connected).put("state",state).put("detail",failure));
            }
            JSONObject d=new JSONObject().put("radio",radio).put("id",id).put("ready",contact!=null).put("hasKey",contact!=null&&contact.hasKey()).put("radios",list);
            web.evaluateJavascript("window.onNodeCopy&&window.onNodeCopy("+d+")",null);
        }catch(JSONException ignored){}
    }
    private void finishMtPing(long token,String error,int hops,Float snr,Integer rssi,int proof){
        MtPingAttempt a=mtPingAttempts.remove(token);if(a==null)return;
        RadioSession s=sessions.get(a.sessionKey);if(s!=null&&s.protocol!=null)s.protocol.expireRequest(token);
        try{
            JSONObject e=MtPingBook.entry(a.wallStarted,error.isEmpty()?"ok":"failed",a.scheduled);
            if(error.isEmpty()){
                e.put("ms",Math.max(0,SystemClock.elapsedRealtime()-a.started)).put("verified",proof==MeshtasticProtocol.ACK_PROOF_VALID);
                if(hops>=0)e.put("hops",hops);
                if(snr!=null&&Float.isFinite(snr))e.put("snr",Math.round(snr*10)/10.0);
                if(rssi!=null)e.put("rssi",rssi);
            }else if(error.startsWith("timeout:"))e.put("timeout",Integer.parseInt(error.substring(8)));
            else e.put("detail",error);
            recordMtPing(a.radio,a.peer,e);
        }catch(JSONException ignored){}
    }
    private void recordMtPing(String radio,String peer,JSONObject entry){
        if(mtPings==null)return;
        mtPings.record(radio,peer,entry);saveMtPings();pushMtPing(radio,peer,"");publish();
    }
    private void pushMtPing(String radio,String peer,String message){
        if(!pageReady||closing||mtPings==null)return;
        try{
            RadioSession s=ownMtSession(radio);
            NodeEntry node=s==null?null:s.knownNodes.get(peer);
            MtPingAttempt pending=null;for(MtPingAttempt a:mtPingAttempts.values())if(a.radio.equalsIgnoreCase(radio)&&a.peer.equalsIgnoreCase(peer))pending=a;
            JSONObject d=new JSONObject().put("radio",radio).put("peer",peer).put("name",node==null||node.name.isEmpty()?peer:node.name)
                .put("key",s==null?"":s.key).put("radios",ownMtRadios(mtPings.radios(peer),radio)).put("connected",s!=null&&s.connected&&!s.loading).put("message",message==null?"":message)
                .put("pending",pending!=null).put("remainingMs",pending==null?0:Math.max(0,pending.deadline-SystemClock.elapsedRealtime()))
                .put("schedules",mtPings.schedules(radio,peer)).put("log",mtPings.log(radio,peer));
            web.evaluateJavascript("window.onMtPing&&window.onMtPing("+d+")",null);
        }catch(JSONException ignored){}
    }
    private void pushAllMtPings(String peer){
        if(!pageReady||closing||mtPings==null)return;
        try{
            JSONArray radios=ownMtRadios(mtPings.radios(peer),""),log=new JSONArray(),schedules=new JSONArray();
            for(int i=0;i<radios.length();i++){
                String id=radios.getJSONObject(i).getString("id");JSONArray pings=mtPings.log(id,peer),planned=mtPings.schedules(id,peer);
                for(int j=0;j<pings.length();j++)log.put(new JSONObject(pings.getJSONObject(j).toString()).put("radio",id));
                for(int j=0;j<planned.length();j++)schedules.put(planned.getJSONObject(j));
            }
            JSONObject d=new JSONObject().put("radio","").put("peer",peer).put("name",mtNodeName(peer,radios)).put("radios",radios).put("log",log).put("schedules",schedules);
            web.evaluateJavascript("window.onMtPing&&window.onMtPing("+d+")",null);
        }catch(JSONException ignored){}
    }
    private RadioSession ownMtSession(String id){
        RadioSession found=null;
        for(RadioSession s:sessions.values())if(!s.meshcore&&s.ownId.equalsIgnoreCase(id)&&(found==null||s.connected))found=s;
        return found;
    }
    /** The user's own MT radios among ids, plus always, by name: [{id,name,key}]. key is empty without a session. */
    private JSONArray ownMtRadios(java.util.Collection<String> ids,String always) throws JSONException {
        Map<String,String> names=new java.util.HashMap<>();
        for(ChatStore.KnownRadio known:chatStore.radios())if(known.radio.equals("mt"))names.put(known.id.toLowerCase(java.util.Locale.ROOT),known.name);
        for(RadioSession s:sessions.values())if(!s.meshcore&&!s.ownId.isEmpty()&&!s.ownName.isEmpty())names.put(s.ownId.toLowerCase(java.util.Locale.ROOT),s.ownName);
        java.util.Set<String> chosen=new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for(String id:ids)if(names.containsKey(id.toLowerCase(java.util.Locale.ROOT)))chosen.add(id);
        if(!always.isEmpty())chosen.add(always);
        List<JSONObject> rows=new ArrayList<>();
        for(String id:chosen){
            String name=names.get(id.toLowerCase(java.util.Locale.ROOT));RadioSession s=ownMtSession(id);
            rows.add(new JSONObject().put("id",id).put("name",name==null||name.isEmpty()?id:name).put("key",s==null?"":s.key));
        }
        rows.sort(java.util.Comparator.comparing(row->row.optString("name"),String.CASE_INSENSITIVE_ORDER));
        return new JSONArray(rows);
    }
    /** The node's name as known by the first of these radios that has one, or its ID. */
    private String mtNodeName(String peer,JSONArray radios) throws JSONException {
        for(int i=0;i<radios.length();i++){
            String id=radios.getJSONObject(i).getString("id");RadioSession s=ownMtSession(id);NodeEntry node=s==null?null:s.knownNodes.get(peer);
            String name=node==null||node.name.isEmpty()?chatStore.savedNodeName("mt",id,peer):node.name;
            if(!name.isEmpty()&&!name.equals(peer))return name;
        }
        return peer;
    }
    private static boolean validSignalScope(String device,String peer){
        return device!=null&&(device.isEmpty()||MtPingBook.validNode(device))&&MtPingBook.validNode(peer);
    }
    private void sendSignalHistory(String device,String peer,List<String> receivers,JSONArray rows){
        if(!pageReady||closing)return;
        try{
            RadioSession s=device.isEmpty()?null:ownMtSession(device);
            JSONArray radios=ownMtRadios(receivers,device),named=radios;
            if(!device.isEmpty())named=ownMtRadios(java.util.Collections.emptyList(),device);
            boolean target=s!=null&&peer.equals(s.signalTarget),pending=target&&s.pendingSignal!=0;
            JSONObject result=new JSONObject().put("device",device).put("peer",peer).put("key",s==null?"":s.key).put("receivers",radios)
                .put("name",mtNodeName(peer,named)).put("connected",s!=null&&s.connected&&!s.loading)
                .put("requestStatus",target?s.signalStatus:"").put("requestPending",pending)
                .put("remainingMs",pending?Math.max(0,s.signalDeadline-SystemClock.elapsedRealtime()):0).put("rows",rows);
            web.evaluateJavascript("window.onSignalHistory("+result+")",null);
        }catch(JSONException ignored){}
    }
    private void validatePersistentTarget(JSONObject dest,RadioSession s,boolean creating)throws Exception{
        String peer=dest.optString("peer");int channel=dest.optInt("channel",-1);
        if(peer.isEmpty()){
            String name=s.channelNames.get(channel);if(name==null)throw new IllegalArgumentException("Wait for the radio's channel names");
            byte[] secret=s.protocol.channelAdmin().secrets.get(channel);
            if(secret==null)throw new IllegalArgumentException("Wait for the radio's channel configuration");
            String fingerprint=android.util.Base64.encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(secret),android.util.Base64.NO_WRAP);
            if(creating)dest.put("channelName",name).put("channelFingerprint",fingerprint);
            else if(!name.equals(dest.optString("channelName"))||!fingerprint.equals(dest.optString("channelFingerprint")))throw new IllegalArgumentException("Channel changed");
        }else{
            if(channel!=-1||peer.equals(s.ownId)||!s.knownNodes.containsKey(peer))throw new IllegalArgumentException("Recipient unavailable");
            if(s.meshcore&&!((MeshCoreProtocol)s.protocol).hasContactKey(peer))throw new IllegalArgumentException("Recipient key unavailable");
        }
        JSONObject config=new JSONObject(getPreferences(0).getString("member_config","{}"));
        if(config.optBoolean("enabled")){
            boolean allowed=false;
            if(peer.isEmpty()){
                JSONArray channels=config.getJSONObject("channels").optJSONArray(dest.optString("radio")+":"+s.ownId);
                if(channels!=null)for(int i=0;i<channels.length();i++){JSONObject c=channels.getJSONObject(i);if(c.optInt("index",-1)==channel&&c.optString("name").equals(s.channelNames.get(channel)))allowed=true;}
            }else{
                JSONArray contacts=ContactsStore.all(chatStore),ids=config.getJSONArray("contacts");
                for(int i=0;i<contacts.length();i++){
                    JSONObject c=contacts.getJSONObject(i);boolean selected=false;
                    for(int n=0;n<ids.length();n++)if(ids.getString(n).equals(c.optString("id")))selected=true;
                    if(!selected||c.optLong("deletedAt")!=0)continue;
                    JSONArray nodes=c.optJSONArray("nodes");if(nodes!=null)for(int n=0;n<nodes.length();n++){
                        JSONObject node=nodes.getJSONObject(n);if(node.optString("radio").equals(dest.optString("radio"))&&node.optString("id").equals(peer))allowed=true;
                    }
                }
            }
            // The member UI also permits answering a specific received message.
            if(!allowed&&dest.optLong("sourceId")>0){
                List<ChatEntry> history=peer.isEmpty()?s.chats.get(channel):s.directs.get(peer);
                if(history!=null)for(ChatEntry e:history)if(e.id==dest.optLong("sourceId")&&!e.own&&!e.reaction)allowed=true;
            }
            if(!allowed)throw new IllegalArgumentException("Choose an approved member destination");
        }
    }
    private long dispatchPersistent(JSONObject job,String text,double[] fix)throws Exception{
        RadioSession s=chainRadio(job);if(s==null||s.protocol==null)throw new IllegalArgumentException("Original radio disconnected");
        validatePersistentTarget(job,s,false);
        String peer=job.optString("peer");int channel=job.optInt("channel");
        byte[] payload;
        if(fix!=null&&s.meshcore)text=String.format(java.util.Locale.ROOT,"m:%.6f,%.6f|Location @%s|poi",fix[0],fix[1],s.ownId.substring(0,Math.min(12,s.ownId.length())));
        if(fix!=null&&!s.meshcore)payload=((MeshtasticProtocol)s.protocol).waypointCommand("persistent-"+job.getString("id"),"Location","SV8TTL P.Location",fix[0],fix[1],peer.isEmpty()?channel:Math.max(0,s.knownNodes.get(peer).channel),peer);
        else payload=peer.isEmpty()?s.protocol.sendChannel(channel,text):s.protocol.nodeCommand("dm",peer,text,s.knownNodes.get(peer).channel);
        long token=s.protocol.lastRequestId();
        // The persistent scheduler owns retry timing, including on older MC firmware.
        if(s.protocol instanceof MeshCoreProtocol)((MeshCoreProtocol)s.protocol).stopFutureAttempts(token);
        ChatEntry entry=new ChatEntry("You",text,true);
        entry.id=chatStore.save(s.meshcore?"mc":"mt",s.ownId,channel,entry.sender,text,entry.time,entry.receivedAt,true,entry.delivery,peer);
        entry.packetId=s.meshcore?0:token;chatStore.setReferences(entry.id,entry.packetId,0);
        entry.heardRepeats=s.protocol.tracksRepeats(token)?0:-1;chatStore.setHeardRepeats(entry.id,entry.heardRepeats);
        PersistentJobs.remember(job.getJSONArray("messageIds"),entry.id);persistentJobs.persist();
        if(peer.isEmpty())s.chats.computeIfAbsent(channel,k->new ArrayList<>()).add(entry);else s.directs.computeIfAbsent(peer,k->new ArrayList<>()).add(entry);
        s.track(entry,token);s.sendTracked(payload);return entry.packetId;
    }
    private void stopPersistentAttempts(JSONObject job){
        JSONArray ids=job.optJSONArray("messageIds");if(ids==null)return;
        for(RadioSession s:sessions.values())if(s.matches(job.optString("radio"),job.optString("nodeId"))&&s.protocol instanceof MeshCoreProtocol)
            for(Map.Entry<Long,ChatEntry> e:s.trackedMessages.entrySet())for(int i=0;i<ids.length();i++)if(ids.optLong(i)==e.getValue().id)((MeshCoreProtocol)s.protocol).stopFutureAttempts(e.getKey());
    }
    void stopAllPersistent(){main.post(()->{try{if(persistentJobs!=null)persistentJobs.stopAll();}catch(Exception e){debug("Cannot save stopped jobs");}});}
    boolean hasActivePersistent(){return persistentJobs!=null&&persistentJobs.activeCount()>0;}
    private void persistentResult(ChatEntry entry,boolean meshcore){
        try{if(persistentJobs!=null)persistentJobs.result(entry.id,entry.delivery,meshcore,entry.heardRepeats);}catch(Exception e){debug("Cannot save persistent delivery");}
    }
    private void persistentIncoming(RadioSession s,int channel,String peer,ChatEntry entry,boolean historical){
        try{if(persistentJobs!=null&&!entry.reaction)persistentJobs.incoming(s.meshcore?"mc":"mt",s.ownId,channel,peer,entry.receivedAt*1000,entry.replyId,historical);}catch(Exception e){debug("Cannot save persistent reply");}
    }
    private void stopPersistentLocation(){
        if(persistentLocationListener!=null)try{getSystemService(LocationManager.class).removeUpdates(persistentLocationListener);}catch(SecurityException ignored){}
        persistentLocationListener=null;persistentFix=null;
    }
    private void syncPersistentLocation(){
        if(persistentJobs==null||!persistentJobs.needsLocation()){stopPersistentLocation();return;}
        if(persistentLocationListener!=null||!resumed)return;
        if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED)return;
        try{
            // Promote to a location foreground service while this Activity is visible.
            Intent service=new Intent(this,RadioConnectionService.class).putExtra("text","Persistent location active").putExtra("location",true);
            startForegroundService(service);radioServiceRunning=true;
            persistentLocationListener=new LocationListener(){
                public void onLocationChanged(Location fix){persistentFix=new Location(fix);}
                public void onProviderDisabled(String provider){persistentFix=null;}
                public void onProviderEnabled(String provider){}
                public void onStatusChanged(String provider,int status,Bundle extras){}
            };
            LocationManager manager=getSystemService(LocationManager.class);
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER,10000,0,persistentLocationListener,Looper.getMainLooper());
        }catch(SecurityException|IllegalArgumentException e){stopPersistentLocation();debug("Persistent location unavailable");}
    }
    private static final String USB_PERMISSION = "org.overmesh.android.USB_PERMISSION";
    private static final String APP_URL = "https://appassets.androidplatform.net/assets/index.html";
    private static final int GREEN = 0xff17695c;
    private static final int DARK = 0xff173d36;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final java.util.concurrent.ExecutorService updateWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private AppUpdater.Version availableUpdate;
    private File downloadedUpdate;
    private boolean startupCheckStarted, offerStartupUpdate;
    /** How long a received MECP message with a position stays on the map. */
    static final long MECP_MARK_MS=24L*3600*1000;
    /** MECP code texts downloaded from the MECP repository; null means the ones built into the app. */
    private JSONObject mecpPacks;
    private boolean mecpBusy;
    private JSONObject mecpStatus=new JSONObject();
    private boolean updateBusy, awaitingInstallPermission;
    private DebugLog debugLog;
    private static final int EXPORT_DEBUG_LOG=490;
    private ContactActions contactActions;
    private boolean contactsLoaded;
    private void debug(String text) { if(debugLog!=null) debugLog.write(text); }
    private int sessionSerial;
    private final RadioSession mt = new RadioSession("Meshtastic", false);
    private final RadioSession mc = new RadioSession("MeshCore", true);
    private final Map<String,RadioSession> sessions = new LinkedHashMap<>();
    private RadioSession selectedMt = mt, selectedMc = mc;
    private RadioSession chatLeft=mc, chatRight=mt;
    private boolean chatLeftChosen,chatRightChosen;
    private final Map<String, BluetoothDevice> discovered = new LinkedHashMap<>();
    private BluetoothLeScanner scanner;
    private RadioSession scanningSession, awaitingUsbSession, selected = mt;
    private int scanToken;
    private ChatStore chatStore;
    private MapData mapData;
    // Only immutable event values enter this queue. Session/WebView state stays on main.
    private final List<Runnable> radioStoragePending=new ArrayList<>();
    private boolean radioStorageScheduled;
    private final ThreadLocal<List<Runnable>> radioCommitCallbacks=new ThreadLocal<>();
    private final Runnable radioStorageFlusher=()->flushRadioStorage(null);
    private void storeRadioUpdate(Runnable work) {
        radioStoragePending.add(work);
        if(radioStoragePending.size()>=128)flushRadioStorage(null);
        else if(!radioStorageScheduled){radioStorageScheduled=true;main.postDelayed(radioStorageFlusher,150);}
    }
    private void flushRadioStorage(Runnable after) {
        main.removeCallbacks(radioStorageFlusher);radioStorageScheduled=false;
        List<Runnable> batch=new ArrayList<>(radioStoragePending);radioStoragePending.clear();
        radioWorker.execute(()->{
            try {
                if(!batch.isEmpty()) {
                    android.database.sqlite.SQLiteDatabase db=chatStore.getWritableDatabase();
                    db.beginTransactionNonExclusive();
                    List<Runnable> committed=new ArrayList<>();radioCommitCallbacks.set(committed);
                    boolean success=false;
                    try{for(Runnable work:batch)work.run();db.setTransactionSuccessful();success=true;}
                    finally{try{db.endTransaction();}finally{radioCommitCallbacks.remove();}}
                    if(success)for(Runnable callback:committed)main.post(callback);
                }
                if(after!=null)main.post(after);
                else if(!batch.isEmpty())main.post(()->{if(!closing){publishRadioUpdate();requestRadioMapUpdate();}});
            }catch(Exception error){main.post(()->{
                if(closing)return;
                debug("Radio storage failed: "+error.getClass().getSimpleName());
                mapSnapshotInFlight=false;mapSnapshotAgain=false;
                boolean loading=false;
                for(RadioSession s:sessions.values())if(s.loading){loading=true;s.storageFailed=true;s.syncFailed("Could not save radio data. Reconnect to retry.");}
                if(!loading)nodeActionResult(ui("Could not save radio data: ")+error.getMessage());
            });}
        });
    }
    private SatelliteCredentials satelliteCredentials;
    private MapPacks mapPacks;
    private String pendingMapPackKind;
    private String pendingMapPackSchema;
    private String pendingMapPackTitle;
    private String pendingMapPackSource,pendingMapPackDate;
    private boolean mapPackPickerOpen,mapPackImportActive;
    private String mapPackStatus="";
    private boolean mapPackStatusBusy;
    private int mapPackStatusPercent=-1;
    private SendChain sendChain;
    private long nextChainSend;
    private final Runnable chainRunner=new Runnable(){public void run(){if(closing)return;tickChain();main.postDelayed(this,500);}};
    private final Runnable splitRunner=new Runnable(){public void run(){if(closing)return;for(RadioSession s:sessions.values())if(!copying(s))tickSplit(s);main.postDelayed(this,100);}};
    private final java.util.concurrent.ExecutorService historyWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private final java.util.concurrent.ExecutorService radioWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private final java.util.concurrent.ExecutorService mapSnapshotWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private final java.util.concurrent.ExecutorService mapImportWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private final java.util.concurrent.ExecutorService messageSearchWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private boolean connectingAvailable;
    private int availableRun;
    private boolean retryingAvailable;
    private String availableDiscoveryError="";
    private final Map<String,UsbSerialDriver> expectedAvailableUsb=new LinkedHashMap<>();
    private final Map<String,ChatStore.KnownRadio> expectedAvailableBle=new LinkedHashMap<>();
    private int savedViewRevision;
    private boolean historyTransferRunning;
    private final ArrayDeque<UsbSerialDriver> availableUsb=new ArrayDeque<>();
    private final ArrayDeque<ChatStore.KnownRadio> availableBle=new ArrayDeque<>();
    private final ArrayDeque<ChatStore.KnownRadio> availableTcp=new ArrayDeque<>();
    private UsbSerialDriver awaitingUsb;
    private FrameLayout pages;
    private LinearLayout connectionsPage, messagesPage, nodesPage, chatList;
    private ScrollView chatScroll;
    private Spinner channels;
    private EditText compose;
    private TextView chatTitle, chatHint, mtStatus, mcStatus, nodeText, activeLabel;
    private int page = 0;
    private boolean resumed,radioServiceRunning,closing,disconnectDialogVisible;
    private String notificationText="";
    private boolean notificationPermissionPending,initialNotificationPermissionChecked;
    private final ArrayDeque<String> connectionWarnings=new ArrayDeque<>();
    private final Map<String,Runnable> pendingBleActions=new LinkedHashMap<>();
    private final Map<String,Runnable> pendingKnownConnections=new LinkedHashMap<>();
    private boolean knownConnectionTickPending;
    private boolean blePermissionPending,bleEnablePending,bleNeedsScan;
    private static final int MESSAGE_NOTIFICATION_PERMISSION=40, BLE_PERMISSIONS=41, MARK_LOCATION_PERMISSION=42,
            INITIAL_NOTIFICATION_PERMISSION=43, ENABLE_BLUETOOTH=409;
    private BluetoothAdapter bluetoothAdapter() {
        BluetoothManager manager=(BluetoothManager)getSystemService(BLUETOOTH_SERVICE);
        return manager==null?null:manager.getAdapter();
    }
    private boolean bluetoothEnabled() {
        try {BluetoothAdapter adapter=bluetoothAdapter();return adapter!=null&&adapter.isEnabled();}
        catch(SecurityException denied){return false;}
    }
    private void reconcileBleState() {
        if(bluetoothEnabled())return;
        for(RadioSession s:sessions.values()) if(s.ble!=null) {
            boolean unexpected=s.connected;
            s.generation++;s.markPendingUnconfirmed();s.close();s.loading=false;s.state="Bluetooth is off or permission is unavailable";
            if(unexpected&&!closing)showDisconnectWarning(s.ownName.isEmpty()?s.name:s.ownName);
        }
    }
    private boolean waitingForBluetoothOn;
    private final Runnable bluetoothActivationTimeout=()->{
        if(waitingForBluetoothOn)finishBluetoothActivation();
    };
    private void finishBluetoothActivation(){
        waitingForBluetoothOn=false;
        bleEnablePending=false;
        main.removeCallbacks(bluetoothActivationTimeout);
        if(pendingBleActions.isEmpty()||closing)return;
        if(bluetoothEnabled())continueBleRequests();
        else rejectBleRequests("Bluetooth remains off. No BLE radios were connected.");
    }
    private final BroadcastReceiver bluetoothStateReceiver=new BroadcastReceiver() {
        @Override public void onReceive(Context context,Intent intent) {
            int state=intent.getIntExtra(BluetoothAdapter.EXTRA_STATE,BluetoothAdapter.ERROR);
            if(state==BluetoothAdapter.STATE_ON&&waitingForBluetoothOn)finishBluetoothActivation();
            if(state==BluetoothAdapter.STATE_OFF||state==BluetoothAdapter.STATE_TURNING_OFF) {
                reconcileBleState();
                if(scanningSession!=null)stopScanning(scanningSession,"Bluetooth is off");
                publish();
            }
        }
    };
    // What to do when a Bluetooth radio is needed and Bluetooth is off: ask, turn it on, or leave it off.
    private static final String BLUETOOTH_ASK="ask", BLUETOOTH_ALWAYS="always", BLUETOOTH_NEVER="never";
    private String bluetoothEnableChoice() {
        android.content.SharedPreferences prefs=getPreferences(0);
        // 0.10.56 stored a one-way "Do not ask me again" that meant "never". Ask those users once more.
        if(prefs.contains("skip_bluetooth_enable_prompt"))prefs.edit().remove("skip_bluetooth_enable_prompt").apply();
        String choice=prefs.getString("bluetooth_enable_choice",BLUETOOTH_ASK);
        return BLUETOOTH_ALWAYS.equals(choice)||BLUETOOTH_NEVER.equals(choice)?choice:BLUETOOTH_ASK;
    }
    /** Tactical Mode (Config): ATAK exchange and military-style map symbols. Off by default. */
    boolean tacticalMode() {return getPreferences(0).getBoolean("tactical_mode",false);}
    /** Channels whose received map data (marks, overlays, geofences, ATAK) is ignored for a while or until unmuted. */
    private JSONObject tacticalMutes() {
        try{return new JSONObject(getPreferences(0).getString("tactical_mutes","{}"));}
        catch(JSONException error){return new JSONObject();}
    }
    boolean tacticalMuted(String radio,String device,int channel) {
        JSONObject rule=tacticalMutes().optJSONObject(radio+":"+device+":"+channel);if(rule==null)return false;
        long until=rule.optLong("until",0);return until==-1||until>System.currentTimeMillis();
    }
    private void setBluetoothEnableChoiceValue(String choice) {
        if(!BLUETOOTH_ALWAYS.equals(choice)&&!BLUETOOTH_NEVER.equals(choice))choice=BLUETOOTH_ASK;
        getPreferences(0).edit().putString("bluetooth_enable_choice",choice).remove("skip_bluetooth_enable_prompt").apply();
    }
    private void turnOnBluetooth() {
        if(bluetoothEnabled()||pendingBleActions.isEmpty()){finishBluetoothActivation();return;}
        // Android 12 and older let the app turn Bluetooth on directly. Apps targeting Android 13+
        // cannot, so there Android shows its own short "Allow?" prompt instead.
        if(Build.VERSION.SDK_INT<33){
            try {
                BluetoothAdapter adapter=bluetoothAdapter();
                if(adapter!=null&&adapter.enable()){
                    waitingForBluetoothOn=true;
                    main.postDelayed(bluetoothActivationTimeout,15000);
                    return;
                }
            }catch(SecurityException denied){debug("Direct Bluetooth activation refused; asking Android");}
        }
        try {startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE),ENABLE_BLUETOOTH);}
        catch(ActivityNotFoundException|SecurityException error){rejectBleRequests("Cannot request Bluetooth activation. Turn it on in Android settings, then connect again.");}
    }
    private void queueBle(String key,boolean scan,Runnable action) {
        if(closing)return;
        pendingBleActions.put(key,action);bleNeedsScan|=scan;continueBleRequests();publish();
    }
    private void rejectBleRequests(String message) {
        rejectBleRequests(message,true);
    }
    private void rejectBleRequests(String message,boolean showDialog) {
        boolean wasAvailable=connectingAvailable;
        connectingAvailable=false;
        // Do not reopen the permission/activation prompt for every queued Bluetooth radio,
        // but keep queued USB and TCP/Wi-Fi radios: they do not need Bluetooth.
        pendingKnownConnections.keySet().removeIf(this::queuedBluetoothRadio);
        pendingBleActions.clear();bleNeedsScan=false;blePermissionPending=false;bleEnablePending=false;
        if(scanningSession!=null){scanningSession.state=message;scanningSession.scanning=false;scanningSession=null;}
        if(pageReady&&showDialog)web.evaluateJavascript("window.onActionNotice('Bluetooth',"+JSONObject.quote(message)+")",null);
        else if(!showDialog&&!wasAvailable)android.widget.Toast.makeText(this,ui(message),android.widget.Toast.LENGTH_SHORT).show();
        if(wasAvailable){availableDiscoveryError=message;finishAvailableConnections();}
        scheduleKnownConnections();
        publish();
    }
    private boolean queuedBluetoothRadio(String queueKey) {
        int split=queueKey.indexOf(':');
        if(split<0)return true;
        ChatStore.KnownRadio item=chatStore.getRadio(queueKey.substring(0,split),queueKey.substring(split+1));
        // A radio that is no longer saved would be skipped anyway; drop it.
        return item==null||KnownRadioTransport.bluetooth(item.address);
    }
    private void continueBleRequests() {
        if(closing||pendingBleActions.isEmpty()||blePermissionPending||bleEnablePending||notificationPermissionPending)return;
        if(bluetoothAdapter()==null){rejectBleRequests("Bluetooth is not available on this phone");return;}
        List<String> missing=new ArrayList<>();
        String[] needed=Build.VERSION.SDK_INT>=31?new String[]{Manifest.permission.BLUETOOTH_CONNECT,Manifest.permission.BLUETOOTH_SCAN}:
                bleNeedsScan?new String[]{Manifest.permission.ACCESS_FINE_LOCATION}:new String[0];
        for(String permission:needed)if(checkSelfPermission(permission)!=PackageManager.PERMISSION_GRANTED)missing.add(permission);
        if(!missing.isEmpty()) {blePermissionPending=true;requestPermissions(missing.toArray(new String[0]),BLE_PERMISSIONS);return;}
        if(!bluetoothEnabled()) {
            reconcileBleState();publish();bleEnablePending=true;
            String choice=bluetoothEnableChoice();
            if(BLUETOOTH_NEVER.equals(choice)){
                rejectBleRequests("Bluetooth is off. Turn it on in Android settings, or change this in Config → Add Radio Connections.",false);
                return;
            }
            if(BLUETOOTH_ALWAYS.equals(choice)){turnOnBluetooth();return;}
            String offMessage="Bluetooth is off. Turn it on in Android settings to connect a Bluetooth radio.";
            // Four answers do not fit AlertDialog's three buttons, so they are shown as a list.
            String[] answers={ui("Yes"),ui("YES and do not ask again"),ui("No"),ui("NO and do not ask again")};
            new AlertDialog.Builder(this).setTitle(ui("Enable Bluetooth?"))
                .setItems(answers,(dialog,which)->{
                    if(which==1||which==3)setBluetoothEnableChoiceValue(which==1?BLUETOOTH_ALWAYS:BLUETOOTH_NEVER);
                    if(which<=1)turnOnBluetooth();
                    else rejectBleRequests(offMessage,false);
                })
                .setOnCancelListener(dialog->rejectBleRequests(offMessage,false)).show();
            return;
        }
        List<Runnable> actions=new ArrayList<>(pendingBleActions.values());pendingBleActions.clear();bleNeedsScan=false;
        for(Runnable action:actions)if(!closing)action.run();
    }
    void closeFromRecents() {
        debug("Lifecycle closing");closing=true;pendingBleActions.clear();
        for(RadioSession s:sessions.values()){s.generation++;s.markPendingUnconfirmed();s.close();}
        getSystemService(android.app.NotificationManager.class).cancel(201);
        finish();
    }
    private void showDisconnectWarning(String name) {
        if(closing)return;
        debug("Unexpected device disconnection");
        enqueueSound("disconnect");connectionWarnings.add(name);displayConnectionWarning();
    }
    private void displayConnectionWarning() {
        if(!resumed||closing||disconnectDialogVisible||connectionWarnings.isEmpty())return;
        disconnectDialogVisible=true;
        if(pageReady)web.evaluateJavascript("window.beforeConnectionWarning&&window.beforeConnectionWarning()",null);
        boolean greek=false;
        if("el".equals(getPreferences(0).getString("member_language","en"))){
            try{greek=new JSONObject(getPreferences(0).getString("member_config","{}")).optBoolean("enabled");}
            catch(JSONException error){debug("Could not read member settings for disconnect warning");}
        }
        String name=connectionWarnings.remove();
        new AlertDialog.Builder(this).setTitle(greek?"Αποσύνδεση κόμβου":ui("Radio disconnected"))
            .setMessage(greek?"Η συσκευή "+name+" αποσυνδέθηκε απροσδόκητα. Το πρόχειρο μήνυμά σας διατηρήθηκε. Επανασυνδέστε τη συσκευή για αποστολή.":
                name+ui(" disconnected unexpectedly. Your draft is kept. Reconnect the radio to send."))
            .setCancelable(false).setPositiveButton(greek?"Εντάξει":ui("OK"),(dialog,which)->{}).setOnDismissListener(dialog->{
                disconnectDialogVisible=false;
                if(pageReady&&!closing)web.evaluateJavascript("window.afterConnectionWarning&&window.afterConnectionWarning()",null);
                displayConnectionWarning();
            }).show();
    }
    private boolean visible;
    @Override protected void onStart() {
        super.onStart();visible=true;MessageNotifications.cancel(this);MessageNotifications.cancelCopy(this);
    }
    @Override protected void onStop() {
        visible=false;
        // Show the "new messages" line again for whatever arrives while the app is away.
        if(pageReady&&web!=null)web.evaluateJavascript("window.onAppHidden&&window.onAppHidden()",null);
        if(markLocationListener!=null)finishMarkLocation(null,"Phone position request stopped.");
        super.onStop();
    }
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);openNotificationTarget();}
    private void openNotificationTarget(){
        if(pageReady&&getIntent().hasExtra("excludeGeofenceNode")){
            String node=getIntent().getStringExtra("excludeGeofenceNode"),radio=getIntent().getStringExtra("geofenceRadio");
            getIntent().removeExtra("excludeGeofenceNode");
            setGeofenceNodeExcluded(radio,node,true);
            getSystemService(android.app.NotificationManager.class).cancel(203);
        }
        if(pageReady&&web!=null&&getIntent().hasExtra("newNode")){
            String node=getIntent().getStringExtra("newNode"),device=getIntent().getStringExtra("receivingDevice");
            getIntent().removeExtra("newNode");
            if(node!=null && device!=null && node.matches("![0-9a-f]{8}") && device.matches("![0-9a-f]{8}"))
                web.evaluateJavascript("window.openNewNode("+JSONObject.quote(device)+","+JSONObject.quote(node)+")",null);
        }
        if(pageReady&&web!=null&&getIntent().getBooleanExtra("geofenceHistory",false)){
            getIntent().removeExtra("geofenceHistory");
            web.evaluateJavascript("window.openGeofenceHistory()",null);
        }
    }
    @Override protected void onResume() {
        super.onResume();debug("Lifecycle resume");if(closing)return;resumed=true;syncPersistentLocation();reconcileBleState();notificationText="";updateRunningNotification();displayConnectionWarning();publish();
        requestInitialNotificationPermission();
        if(awaitingInstallPermission){awaitingInstallPermission=false;if(Build.VERSION.SDK_INT<26||getPackageManager().canRequestPackageInstalls())installDownloadedUpdate();else updateStatus("error","Allow installs from this app in Android settings, then check for updates again.");}
    }
    private void requestInitialNotificationPermission() {
        if(Build.VERSION.SDK_INT<33||closing||!resumed||initialNotificationPermissionChecked||
                notificationPermissionPending||blePermissionPending||bleEnablePending||markPermissionPending)return;
        // Permission belongs to this installation, not to an imported app backup.
        File prompted=new File(getNoBackupFilesDir(),"notification-permission-requested");
        initialNotificationPermissionChecked=true;
        try {if(!prompted.createNewFile())return;}
        catch(IOException error){debug("Could not remember notification permission prompt");}
        if(checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED)return;
        MessageNotifications.createChannel(this);
        notificationPermissionPending=true;
        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},INITIAL_NOTIFICATION_PERMISSION);
    }
    @Override protected void onPause() {
        debug("Lifecycle pause");resumed=false;
        notificationText="";updateRunningNotification();
        super.onPause();
    }
    private void updateRunningNotification() {
        if(closing)return;
        int count=0;for(RadioSession session:sessions.values())if(session.connected)count++;
        String text=count>0?count+" radio connection"+(count==1?"":"s")+" active · tap to return":"App open · no radios connected · tap to return";
        int activeJobs=persistentJobs==null?0:persistentJobs.activeCount();
        if(activeJobs>0)text=activeJobs+" persistent job"+(activeJobs==1?"":"s")+" · "+text;
        int unread=chatStore==null?0:chatStore.unreadCount();
        if(unread>0)text=unread+" unread · "+text;
        if(radioCopyUi!=null&&radioCopyUi.percent()>=0)text=ui("Copy Radio")+" "+radioCopyUi.percent()+"% · "+text;
        if(historyTransferRunning)text="Backup transfer in progress · keep the app open until completion";
        if(text.equals(notificationText))return;
        try {
            if(count>0||activeJobs>0) {
                Intent intent=new Intent(this,RadioConnectionService.class).putExtra("text",text).putExtra("unread",unread).putExtra("location",persistentLocationListener!=null);
                if(radioServiceRunning)startService(intent);
                else if(resumed){startForegroundService(intent);radioServiceRunning=true;}
                else notifyRunningStatus(text,unread);
            } else {
                if(radioServiceRunning){stopService(new Intent(this,RadioConnectionService.class));radioServiceRunning=false;}
                notifyRunningStatus(text,unread);
            }
            notificationText=text;
        } catch(IllegalStateException|SecurityException unavailable) {
            notificationText="";radioServiceRunning=false;
            debug("Radio running notification unavailable: "+unavailable.getClass().getSimpleName());
            try{notifyRunningStatus(text,unread);}catch(SecurityException denied){}
        }
    }
    private void notifyRunningStatus(String text,int unread) {
        if(Build.VERSION.SDK_INT<33||checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED)
            getSystemService(android.app.NotificationManager.class).notify(201,RadioConnectionService.notification(this,text,unread));
    }
    private WebView web;
    private boolean pageReady;
    private static final int EXPORT_JSON=401, EXPORT_CSV=402, IMPORT_JSON=403, EXPORT_DM_CSV=404, PICK_SOUND=405,
            EXPORT_APP_JSON=406, IMPORT_APP_JSON=407;
    private String transferRadio, transferNode, transferPeer;
    // 409 belongs to ENABLE_BLUETOOTH; every activity result needs a distinct code.
    private static final int EXPORT_CHANNEL_CSV=408, IMPORT_MAP_PACK=412, EXPORT_MAP_ITEM=410, IMPORT_MAP_ITEM=411;
    private String pendingMapExportId;
    private int transferChannel;
    private String pickingSound;
    private final ArrayDeque<String> pendingTones = new ArrayDeque<>();
    private Ringtone activeTone;
    private final Runnable advanceSoundQueue = this::playNextSound;
    private final TracerouteAllowance mtTracerouteAllowance=new TracerouteAllowance();

    private final BroadcastReceiver usbPermissionReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!USB_PERMISSION.equals(intent.getAction())) return;
            RadioSession session = awaitingUsbSession;
            UsbSerialDriver driver = awaitingUsb;
            awaitingUsbSession = null; awaitingUsb = null;
            if (session == null || driver == null || session.usb==null || !session.loading) return;
            if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) session.usb.connect(driver);
            else session.updateStatus("USB permission denied");
        }
    };

    private final class RadioSession implements RadioProtocol.Events {
        final String key;
        String name;
        boolean meshcore;
        final Map<Integer, String> channelNames = new TreeMap<>();
        final Map<Integer, List<ChatEntry>> chats = new TreeMap<>();
        final Map<String, List<ChatEntry>> directs = new TreeMap<>();
        int historyRevision;
        final java.util.Set<String> historyRequests=new java.util.HashSet<>();
        // Older messages the user loaded per chat ("c:<channel>" / "d:<peer>"); they are kept on top of ChatMemory.LIMIT.
        final Map<String,Integer> loadedOlder=new java.util.HashMap<>();
        final Map<String,Long> readThrough=new java.util.HashMap<>();
        final Map<String, NodeEntry> knownNodes = new TreeMap<>();
        final Map<String,String> shortNames=new java.util.concurrent.ConcurrentHashMap<>();
        final Map<String,Boolean> radioFavorites=new TreeMap<>();
        final Map<String,Boolean> radioIgnored=new TreeMap<>();
        // MeshCore room servers: access level per room after login, the room awaiting a login reply, rooms queued for automatic login.
        final Map<String,String> roomAccess=new TreeMap<>();
        String roomLoginTarget="";long roomLoginToken;
        final java.util.ArrayDeque<String> roomAutoLogins=new java.util.ArrayDeque<>();
        String ignoreInFlight="";
        final java.util.Set<String> failedFavorites=new java.util.HashSet<>();
        String favoriteInFlight="",favoriteToken="";
        long favoritePumpAt;
        // 30-day clean-up of the radio's own node list, one node at a time.
        final java.util.Set<String> failedRemovals=new java.util.HashSet<>();
        String removeInFlight="";
        String copyInFlight="";
        long copyPumpAt;
        long removeCheckAt;
        String rfLabel="";
        String ownRadioUsage="",ownBattery="";
        int settingsGeneration=-1;
        long settingsSince;
        String observedSettings(long seconds) {
            return ReceptionSettings.observed(rfLabel,generation,settingsGeneration,settingsSince,seconds,System.currentTimeMillis()/1000);
        }
        final ArrayDeque<ChatEntry> pendingSends = new ArrayDeque<>();
        final Map<Long,ChatEntry> trackedMessages=new java.util.LinkedHashMap<>();
        /** MeshCore DMs by the ack code the radio expects from the recipient; kept across reconnects for a late confirmation. */
        final Map<Long,Long> expectedAcks=new java.util.LinkedHashMap<Long,Long>(){
            @Override protected boolean removeEldestEntry(Map.Entry<Long,Long> eldest){return size()>64;}
        };
        /** Newest message time saved for this radio before this connection; messages that waited on the radio are not older. */
        long queuedSince;
        /** MeshCore messages saved under the phone's time instead of the sender's, by sender time, so a repeat is still recognised. */
        final Map<String,Boolean> retimedMessages=new java.util.LinkedHashMap<String,Boolean>(){
            @Override protected boolean removeEldestEntry(Map.Entry<String,Boolean> eldest){return size()>512;}
        };
        /** The time a MeshCore message is saved under; see MessageTime.meshcore. */
        long meshCoreTime(int channel,String peer,String sender,String text,long senderAt,boolean room) {
            long at=MessageTime.meshcore(senderAt,System.currentTimeMillis()/1000,!loading,room?0:queuedSince);
            if(at!=senderAt)retimedMessages.put(channel+"\n"+peer+"\n"+sender+"\n"+senderAt+"\n"+text,true);
            return at;
        }
        boolean retimedBefore(int channel,String peer,String sender,String text,long senderAt) {
            return retimedMessages.containsKey(channel+"\n"+peer+"\n"+sender+"\n"+senderAt+"\n"+text);
        }
        void rememberQueuedSince() {
            queuedSince=!ownId.isEmpty()&&chatStore!=null?chatStore.latestMessageTime(meshcore?"mc":"mt",ownId,System.currentTimeMillis()/1000):0;
        }
        final ArrayDeque<SplitSend> splitSends=new ArrayDeque<>();
        final MapShapeShare.Assembler shapeParts=new MapShapeShare.Assembler();
        long nextSplitSend;
        final Map<byte[],Long> outgoingWrites=new java.util.IdentityHashMap<>();
        void sendTracked(byte[] payload) {
            outgoingWrites.put(payload,protocol.lastRequestId()); send(payload);
        }
        void written(byte[] payload,boolean success,String reason) {
            if(radioCopyUi!=null)radioCopyUi.written(this,payload,success);
            if(protocol!=null)protocol.connectivityAdmin().written(payload,success,this);
            debug(key+" write bytes="+payload.length+" success="+success+(success?"":" reason="+reason));
            if(this==mapSenseRadio && payload==mapSensePacket){
                if(!success)lastMapSense=0;
                finishMapSense(success?"Sent to radio":"Write failed",success?"Position request written to the connected radio.":reason);
                return;
            }
            Long token=outgoingWrites.remove(payload); if(token==null) return;
            ChatEntry entry=trackedMessages.get(token);
            if(success&&entry!=null)try{saveSentPosition(entry);}catch(Exception error){debug("Could not save sent position: "+error.getMessage());}
            if(!success) {
                if(meshcore && protocol instanceof MeshCoreProtocol && ((MeshCoreProtocol)protocol).manualResetPending(token))nodeActionResult(ui("Path reset write failed: ")+reason,key);
                if(!meshcore)mtTracerouteAllowance.submissionFailed(key,token);
                if(entry!=null) delivery(token,"failed: "+reason);
                else if(pendingTrace==token||pendingMtTraces.containsKey(token)) {
                    String target=meshcore?traceTarget:pendingMtTraces.remove(token);
                    if(pendingTrace==token)pendingTrace=0;
                    showTrace(this,new TraceResult(token,target==null?traceTarget:target,new ArrayList<>(),new ArrayList<>(),new ArrayList<>(),new ArrayList<>(),reason));
                }
                finishNodeReply(token,"Write failed",reason);
                finishMtPing(token,"Write failed: "+reason,-1,null,null,0);
                if(pendingSignal==token){pendingSignal=0;signalNotice(signalTarget,"Error sending request: "+reason,false);}
                protocol.expireRequest(token);
            } else if(pendingSignal==token) signalNotice(signalTarget,"Request sent to radio. Waiting for response…",true);
            else if(entry!=null&&entry.delivery.equals("queued")) delivery(token,"sent_to_radio");
        }
        void saveSentPosition(ChatEntry entry){
            if(!entry.own||ownId.isEmpty())return;
            MeshCoreMarker marker=MeshCoreMarker.parse(ownId,entry.text,false);
            if(marker==null||!(marker.title.equals("Location")||marker.title.startsWith("Location @")))return;
            int channel=-1;
            for(Map.Entry<Integer,List<ChatEntry>> row:chats.entrySet())if(row.getValue().contains(entry)){channel=row.getKey();break;}
            String radio=meshcore?"mc":"mt";
            String stream="sent-"+java.util.UUID.nameUUIDFromBytes((radio+":"+ownId+":"+channel).getBytes(StandardCharsets.UTF_8));
            mapData.sharedLocation(radio,ownId,stream,ownId,ownName.isEmpty()?ownId:ownName,channel,marker.latitude,marker.longitude,entry.receivedAt*1000);
            sendMapData();
        }
        final Map<Long,Runnable> nodeReplyTimers=new LinkedHashMap<>();
        void waitForNodeReply(long token,String action,NodeEntry entry) {
            int seconds=requestTimeoutSeconds(action);
            Runnable timer=()->finishNodeReply(token,"timeout",Integer.toString(seconds));
            nodeReplyTimers.put(token,timer);
            main.postDelayed(timer,seconds*1000L);
            if(pageReady&&!closing)web.evaluateJavascript("window.onNodeRequest("+JSONObject.quote(key)+","+token+","
                    +JSONObject.quote(action)+","+JSONObject.quote(entry.id)+","+JSONObject.quote(entry.name)+","+seconds+")",null);
        }
        void finishNodeReply(long token,String status,String... values) {
            Runnable timer=nodeReplyTimers.remove(token);
            if(timer==null)return;
            main.removeCallbacks(timer);
            if(protocol!=null)protocol.expireRequest(token);
            JSONArray fields=new JSONArray();
            for(String value:values)fields.put(value);
            if(pageReady&&!closing)web.evaluateJavascript("window.onNodeReply("+JSONObject.quote(key)+","+token+","
                    +JSONObject.quote(status)+","+fields+")",null);
        }
        @Override public void nodeReply(long token,String status,String... values) {
            int attempt=generation;
            main.post(()->{if(generation==attempt)finishNodeReply(token,status,values);});
        }
        long pendingSignal,signalDeadline;
        String signalTarget="",signalStatus="";
        void signalNotice(String target,String message,boolean pending) {
            signalTarget=target;signalStatus=message;
            if(!pending)signalDeadline=0;
            if(pageReady&&!closing)web.evaluateJavascript("window.onSignalRequestResult("+JSONObject.quote(key)+","+JSONObject.quote(target)+","+JSONObject.quote(message)+","+pending+","+Math.max(0,signalDeadline-SystemClock.elapsedRealtime())+")",null);
        }
        long pendingTrace;
        final Map<Long,String> pendingMtTraces=new LinkedHashMap<>();
        String traceTarget="",pendingTraceKind="tr";
        JSONObject lastTrace;
        /** When each unfinished trace was sent, by request: {wall clock, elapsedRealtime}. */
        final Map<Long,long[]> traceSentAt=new LinkedHashMap<>();

        void track(ChatEntry entry, long token) {
            trackedMessages.put(token,entry);
            int currentGeneration=generation;
            main.postDelayed(() -> {
                if(generation!=currentGeneration || trackedMessages.get(token)!=entry) return;
                if(protocol.automaticDeliveryPending(token)) return;
                if(entry.delivery.equals("queued")||entry.delivery.equals("sent_to_radio")||entry.delivery.equals("accepted")||entry.delivery.equals("relayed")||
                        (meshcore&&entry.delivery.equals("sent_radio")&&directs.values().stream().anyMatch(list->list.contains(entry)))) {
                    entry.delivery="unconfirmed"; chatStore.setDelivery(entry.id,entry.delivery);
                    protocol.expireRequest(token); publishRadioUpdate();
                }
            },120000);
            if(trackedMessages.size()>256) trackedMessages.remove(trackedMessages.keySet().iterator().next());
        }
        @Override public void delivery(long token,String status) {
            int currentGeneration=generation;
            main.post(() -> {
                if(generation!=currentGeneration) return;
                ChatEntry entry=trackedMessages.get(token); if(entry==null) return;
                // A late queue response or local relay report cannot undo delivery confirmation.
                if(entry.delivery.equals("delivered_verified")) return;
                if((entry.delivery.equals("delivered")||entry.delivery.equals("delivered_mesh")) && !status.equals("delivered") && !status.equals("delivered_verified")) return;
                if(status.equals("accepted")&&!entry.delivery.equals("queued")&&!entry.delivery.equals("sent_to_radio")) return;
                if(status.equals("sent_to_radio")&&!entry.delivery.equals("queued")) return;
                entry.delivery=status; chatStore.setDelivery(entry.id,status); persistentResult(entry,meshcore);publishRadioUpdate();
            });
        }
        @Override public void expectedAck(long token,long code) {
            int currentGeneration=generation;
            main.post(() -> {
                if(generation!=currentGeneration) return;
                ChatEntry entry=trackedMessages.get(token);
                if(entry!=null&&entry.id>0) expectedAcks.put(code,entry.id);
            });
        }
        @Override public void unmatchedAck(long code) {
            main.post(() -> {
                // A MeshCore radio passes on a recipient's confirmation only while the phone is connected,
                // so this is a DM sent just before a short disconnect. Only the recipient can produce this code.
                Long id=expectedAcks.remove(code);
                if(id==null||chatStore==null) return;
                expectedAcks.values().removeIf(id::equals);
                chatStore.setDelivery(id,"delivered");
                for(List<ChatEntry> list:directs.values())for(ChatEntry entry:list)if(entry.id==id)entry.delivery="delivered";
                publishRadioUpdate();
            });
        }
        @Override public void mtPing(long token,String target,String error,int hops,Float snr,Integer rssi,int proof) {
            main.post(()->finishMtPing(token,error,hops,snr,rssi,proof));
        }
        @Override public void lateRecipientAck(long token,String recipient) {lateRecipientAck(token,recipient,false);}
        @Override public void lateRecipientAck(long token,String recipient,boolean verified) {
            int currentGeneration=generation;
            String status=verified?"delivered_verified":"delivered";
            main.post(() -> {
                if(generation!=currentGeneration||meshcore||chatStore==null) return;
                if(trackedMessages.containsKey(token)) {delivery(token,status);return;}
                long id=chatStore.markLateDelivered(ownId,recipient,token,verified); if(id<0) return;
                for(ChatEntry entry:directs.getOrDefault(recipient,java.util.Collections.emptyList()))
                    if(entry.id==id) entry.delivery=status;
                publishRadioUpdate();
            });
        }
        final Map<String,JSONArray> pendingPaths=new java.util.LinkedHashMap<>();
        String pathKey(int channel,long stamp,String text) {return channel+":"+stamp+":"+text;}
        JSONObject pathRecord(String[] hashes,int snr,int rssi) {
            JSONObject item=new JSONObject();
            try {item.put("path",new JSONArray(java.util.Arrays.asList(hashes))).put("snr",snr).put("rssi",rssi);} catch(JSONException ignored) {}
            return item;
        }
        void addPath(ChatEntry entry,JSONObject record) {
            try {
                JSONArray records=new JSONArray(entry.paths);
                if(records.length()>=32) records.remove(0);
                records.put(record);entry.paths=records.toString();chatStore.setPaths(entry.id,entry.paths);
            } catch(JSONException ignored) {}
        }
        @Override public void heardPath(long token,String[] hashes,int snr,int rssi) {
            int activeGeneration=generation;
            main.post(()->{if(generation!=activeGeneration)return;ChatEntry entry=trackedMessages.get(token);
                if(entry!=null) {addPath(entry,pathRecord(hashes,snr,rssi));publishRadioUpdate();}});
        }
        @Override public void channelPath(int channel,long stamp,String text,String[] hashes,int snr,int rssi) {
            int activeGeneration=generation;
            main.post(()->{
                if(generation!=activeGeneration)return;
                JSONObject record=pathRecord(hashes,snr,rssi);
                for(ChatEntry entry:chats.getOrDefault(channel,java.util.Collections.emptyList()))
                    if(!entry.own&&entry.receivedAt==stamp&&entry.text.equals(text)) {addPath(entry,record);publishRadioUpdate();return;}
                String key=pathKey(channel,stamp,text);
                if(pendingPaths.size()>=256) pendingPaths.remove(pendingPaths.keySet().iterator().next());
                JSONArray paths=pendingPaths.computeIfAbsent(key,k->new JSONArray());
                if(paths.length()>=32)paths.remove(0);paths.put(record);
            });
        }
        @Override public void heardRepeat(long token) {
            int currentGeneration=generation;
            main.post(() -> {
                if(generation!=currentGeneration) return;
                ChatEntry entry=trackedMessages.get(token);
                if(entry==null||entry.heardRepeats<0||entry.heardRepeats==Integer.MAX_VALUE) return;
                entry.heardRepeats++;
                chatStore.setHeardRepeats(entry.id,entry.heardRepeats);persistentResult(entry,meshcore);publishRadioUpdate();
            });
        }
        @Override public void trace(TraceResult result) {
            int currentGeneration=generation;
            main.post(() -> {
                if(generation!=currentGeneration) return;
                if(meshcore?pendingTrace!=result.requestId:pendingMtTraces.remove(result.requestId)==null)return;
                if(pendingTrace==result.requestId)pendingTrace=0;
                showTrace(this,result);
            });
        }
        @Override public void advertExport(String uri) {
            int currentGeneration=generation;
            main.post(() -> { if(generation==currentGeneration) {copyText(uri);showAdvertResult(this,"Advert link copied to clipboard",true);} });
        }
        RadioProtocol protocol;
        BleRadio ble;
        UsbRadio usb;
        TcpRadio tcp;
        String state = "Disconnected";
        String requestedRadio="", requestedId="";
        boolean knownOnly;
        // True once this attempt's TCP socket opened: an unreachable Wi-Fi radio is "not found", not "failed".
        boolean tcpReached;
        String usbDeviceName="";
        boolean typeVerified;
        long lastConnectionActivity, loadingStartedAt;
        int loadingMessages;
        String loadingStage="Connecting";
        int loadingNodes,loadingChannels;
        boolean installingNodes,storageFailed;
        final List<Runnable> loadingStorage=new ArrayList<>();
        final Map<String,String> loadingContactNames=new LinkedHashMap<>();
        final Map<String,Long> earlyHeardTimes=new LinkedHashMap<>();
        final Map<String,String> earlyHeardSettings=new LinkedHashMap<>();
        final Map<String,NodePosition> nodePositions=new LinkedHashMap<>();
        final Map<String,NodePosition> latestPositionReports=new LinkedHashMap<>();
        final java.util.Set<String> ignoredPositionReports=new java.util.HashSet<>();
        void storeUpdate(Runnable work) {
            int attempt=generation;
            Runnable admitted=()->{if(generation==attempt)work.run();};
            if(loading&&!meshcore&&!installingNodes)loadingStorage.add(admitted);
            else storeRadioUpdate(admitted);
        }
        private NodePosition persistPosition(String radio,String device,String id,String name,String role,NodePosition incoming,boolean fresh,int attempt) {
            NodePosition saved=mapData.node(radio,device,id,name,role,incoming,fresh);
            if(saved!=null&&saved.valid()&&saved!=incoming) {
                Runnable reconcile=()->{
                    if(closing||generation!=attempt||nodePositions.get(id)!=incoming)return;
                    nodePositions.put(id,saved);
                    NodeEntry old=knownNodes.get(id);
                    if(old!=null)knownNodes.put(id,new NodeEntry(id,old.name,old.role,old.model,old.channel,old.hops,saved.latitude,saved.longitude));
                    if(id.equals(ownId)){ownLatitude=saved.latitude;ownLongitude=saved.longitude;}
                    publishRadioUpdate();
                };
                List<Runnable> committed=radioCommitCallbacks.get();
                if(committed!=null)committed.add(reconcile);else main.post(reconcile);
            }
            return saved;
        }
        boolean connected, syncSucceeded, startupSoundPlayed;
        boolean loading;
        boolean scanning;
        int scanProgress;
        String scanReturnState = "Disconnected";
        String ownId = "", ownName = "", bleAddress = "";
        boolean unread;
        volatile int generation;
        double ownLatitude = Double.NaN, ownLongitude = Double.NaN;

        RadioSession(String name, boolean meshcore) {
            this.name = name; this.meshcore = meshcore;
            this.key=(meshcore?"mc":"mt")+"-"+(++sessionSerial);
        }

        boolean matches(String radio,String id) {
            return (id.equals(ownId)&&radio.equals(meshcore?"mc":"mt")) ||
                (id.equals(requestedId)&&radio.equals(requestedRadio));
        }
        void detected(boolean detectedMeshcore) {
            if(meshcore!=detectedMeshcore) {
                markPendingUnconfirmed();ownId="";ownName="";chats.clear();directs.clear();
                knownNodes.clear();channelNames.clear();
            }
            boolean changed=meshcore!=detectedMeshcore;
            meshcore=detectedMeshcore;name=meshcore?"MeshCore":"Meshtastic";
            if(changed) {
                RadioSession fallback=null;
                for(RadioSession candidate:sessions.values()) if(candidate!=this&&candidate.meshcore!=meshcore) {
                    fallback=candidate;if(candidate.connected)break;
                }
                if(fallback==null) {
                    fallback=new RadioSession(meshcore?"Meshtastic":"MeshCore",!meshcore);
                    sessions.put(fallback.key,fallback);
                }
                if(meshcore&&selectedMt==this)selectedMt=fallback;
                if(!meshcore&&selectedMc==this)selectedMc=fallback;
            }
            if(meshcore)selectedMc=this;else selectedMt=this;
            protocol=meshcore?new MeshCoreProtocol():new MeshtasticProtocol();
            configureAttempts(this);
            typeVerified=true;
            debug(key+" detected="+(meshcore?"MC":"MT"));publish();
        }
        void start() {
            startupSoundPlayed=false;syncSucceeded=false;tcpReached=false;
            loadingStorage.clear();loadingContactNames.clear();installingNodes=storageFailed=false;
            loadingStage="Connecting";loadingNodes=loadingChannels=0;
            generation++;
            close();
            protocol = meshcore ? new MeshCoreProtocol() : new MeshtasticProtocol();
            configureAttempts(this);
            markPendingUnconfirmed();
            knownNodes.clear(); pendingSends.clear(); connected = false;
            radioFavorites.clear();failedFavorites.clear();favoriteInFlight="";favoriteToken="";favoritePumpAt=0;
            radioIgnored.clear();ignoreInFlight="";
            failedRemovals.clear();removeInFlight="";removeCheckAt=0;copyInFlight="";copyPumpAt=0;
            nodePositions.clear();latestPositionReports.clear();ignoredPositionReports.clear();
            ownLatitude = Double.NaN; ownLongitude = Double.NaN;
            channelNames.clear();
            if(!ownId.isEmpty()) loadSessionHistory(this);
            rememberQueuedSince();
            bleAddress = ""; unread = false;
            loading = true; typeVerified=false;
            int attempt=generation;lastConnectionActivity=loadingStartedAt=SystemClock.elapsedRealtime();loadingMessages=0;
            main.postDelayed(new Runnable() {
                @Override public void run() {
                    if(generation!=attempt||!loading)return;
                    // Once transport is ready, MT's stage guard owns the deadline.
                    // Storage installation is not a radio stall.
                    if(connected&&!meshcore)return;
                    if(SystemClock.elapsedRealtime()-lastConnectionActivity<60000) {main.postDelayed(this,15000);return;}
                    markPendingUnconfirmed();generation++;close();loading=false;
                    updateStatus("Connection/loading timed out. Reconnect to try again.");
                }
            },60000);
            updateStatus("Connecting…");
            publish();
        }

        void close() {
            for(Long token:new ArrayList<>(nodeReplyTimers.keySet()))finishNodeReply(token,"Request interrupted: radio disconnected.");
            if(radioCopyUi!=null)radioCopyUi.disconnected(this);
            if(connectivityProgress!=null&&connectivityProgress.isShowing())connectivityProgress.setMessage(ui("Connection ended. Reconnect using the selected transport and read settings to verify. If a change was interrupted, some values may already have changed."));
            connectivityReadRequested=false;
            if(protocol!=null)protocol.connectivityAdmin().reset();
            if(protocol!=null&&protocol.loraAdmin().active()){
                loraMessage="Disconnected during settings operation. Reconnect, then use Check saved settings; some values may already have changed.";
                protocol.loraAdmin().reset();loraSaveName="";
            }
            if(protocol!=null && protocol.channelAdmin().active())channelSetupMessage="Disconnected during channel setup. Reconnect to check the radio.";
            usageGeneration=-1;
            ownRadioUsage="";ownBattery="";
            loadingStorage.clear();
            loadingContactNames.clear();
            earlyHeardTimes.clear();earlyHeardSettings.clear();
            if(this==mapSenseRadio)finishMapSense("Send unconfirmed","The radio disconnected before confirming the write.");
            if(closing)stopSplits(this,"App closed; unsent split parts cancelled");
            if (ble != null) { ble.close(); ble = null; }
            if (usb != null) { usb.close(); usb = null; }
            if (tcp != null) { tcp.close(); tcp = null; }
            connected = false;
        }

        void disconnect() {
            generation++;
            close();
            markPendingUnconfirmed();
            protocol = null;
            knownNodes.clear(); channelNames.clear(); pendingSends.clear();
            chats.clear(); directs.clear(); ownId = ""; ownName = ""; unread = false;
            loading = false;
            updateStatus("Disconnected");
            publish();
        }

        void markPendingUnconfirmed() {
            if(!ignoreInFlight.isEmpty()){
                ignoreInFlight="";nodeActionResult(ui("Ignore update interrupted. Reconnect to check the radio."),key);
                sendIgnoredNodes("Ignore update interrupted. Reconnect to check the radio.");
            }
            if(protocol!=null && protocol.channelAdmin().active())channelSetupMessage="Channel setup interrupted. Reconnect to check the radio before trying again.";
            if(pendingSignal!=0){protocol.expireRequest(pendingSignal);pendingSignal=0;signalNotice(signalTarget,"Request interrupted: radio disconnected.",false);}
            pendingPaths.clear();
            if(protocol!=null) protocol.cancelAll();
            if(pendingTrace!=0) showTrace(this,new TraceResult(pendingTrace,traceTarget,
                    new ArrayList<>(),new ArrayList<>(),new ArrayList<>(),new ArrayList<>(),
                    "Radio disconnected before the trace completed. Reconnect and try again."));
            for(ChatEntry entry:trackedMessages.values()) {
                if(entry.delivery.equals("queued")||entry.delivery.equals("sent_to_radio")||entry.delivery.equals("accepted")||entry.delivery.equals("relayed")||entry.delivery.startsWith("sending:")) {
                    entry.delivery="unconfirmed"; chatStore.setDelivery(entry.id,entry.delivery);
                }
            }
            for(Map.Entry<Long,String> trace:pendingMtTraces.entrySet()) {
                if(protocol!=null)protocol.expireRequest(trace.getKey());
                // Does nothing for the newest one, which showTrace recorded above.
                try {
                    recordTrace(this,trace.getKey(),trace.getValue(),traceBase(this,trace.getKey(),trace.getValue())
                            .put("note","Radio disconnected before the trace completed. Reconnect and try again.").put("forward",new JSONArray()).put("backward",new JSONArray()));
                } catch(JSONException ignored) {}
            }
            pendingMtTraces.clear();traceSentAt.clear();
            trackedMessages.clear(); outgoingWrites.clear(); pendingTrace=0; lastTrace=null;
            for (ChatEntry entry : pendingSends) {
                entry.delivery = "unconfirmed";
                if (chatStore != null) chatStore.setDelivery(entry.id, entry.delivery);
            }
        }

        void ready() { ready(true); }
        void ready(boolean sendInitial) {
            if(ble!=null&&!bluetoothEnabled()){reconcileBleState();publish();return;}
            connected = true; updateStatus("Connecting…");
            if (protocol != null) {
                byte[] initial=protocol.initialCommand();
                if(sendInitial){
                    if(meshcore)send(initial);
                    else{
                        send(new ProtoWire.Writer().bytes(7,new byte[0]).build());
                        int attempt=generation;
                        main.postDelayed(()->{if(generation==attempt&&connected)send(initial);},100);
                    }
                }
            }
            int activeGeneration=generation;
            main.postDelayed(new Runnable() {
                @Override public void run() {
                    if(generation!=activeGeneration||!connected||protocol==null) return;
                    if(radioCopyUi!=null&&radioCopyUi.busy(RadioSession.this)){main.postDelayed(this,250);return;}
                    // Not tracked: it must never be taken for a message being sent. Independent of poll(), which waits during settings changes.
                    byte[] alive=protocol.heartbeat();if(alive!=null)send(alive);
                    byte[] next=protocol.poll(RadioSession.this);
                    if(next!=null) sendTracked(next);
                    else if(!pumpFavorites(RadioSession.this)&&!pumpNodeCopies(RadioSession.this)&&!pumpRadioCleanup(RadioSession.this)&&protocol instanceof MeshCoreProtocol){
                        byte[] stats=((MeshCoreProtocol)protocol).pollRadioUsage();
                        if(stats!=null)send(stats);
                    }
                    main.postDelayed(this,250);
                }
            },250);
        }

        void send(byte[] payload) {
            if(radioCopyUi!=null&&!radioCopyUi.allowSend(this)){written(payload,false,"Radio copy in progress");return;}
            debug(key+" TX bytes="+payload.length+(meshcore&&payload.length>0?" type="+(payload[0]&255):""));
            if (ble != null) ble.send(payload);
            else if (usb != null) usb.send(payload);
            else if (tcp != null) tcp.send(payload);
        }

        void receive(byte[] payload) {
            lastConnectionActivity=SystemClock.elapsedRealtime();
            debug(key+" RX bytes="+payload.length+(meshcore&&payload.length>0?" type="+(payload[0]&255):""));
            if (protocol == null) return;
            if(meshcore&&loading&&payload.length>0&&(payload[0]==7||payload[0]==8||payload[0]==16||payload[0]==17||payload[0]==27))loadingMessages++;
            if(radioCopyUi!=null&&radioCopyUi.receive(this,payload))return;
            try {protocol.receive(payload, this);}
            catch(RuntimeException unreadable) {
                // One frame the app cannot read must not close the app and every radio connection.
                StackTraceElement at=unreadable.getStackTrace().length>0?unreadable.getStackTrace()[0]:null;
                debug(key+" ignored unreadable frame bytes="+payload.length+" error="+unreadable.getClass().getSimpleName()+(at==null?"":" at "+at.getFileName()+":"+at.getLineNumber()));
                return;
            }
            if(radioCopyUi!=null&&radioCopyUi.busy(this))return;
            byte[] next = protocol.nextCommand();
            if (next != null) send(next);
        }

        void updateStatus(String text) {
            int currentGeneration = generation;
            main.post(() -> {
                if (generation != currentGeneration) return;
                if (text.startsWith("BLE disconnected") || text.startsWith("USB disconnected") || text.startsWith("USB read failed")) {
                    boolean wasConnected=connected&&(radioCopyUi==null||!radioCopyUi.restarting(this));
                    usageGeneration=-1;
                    markPendingUnconfirmed(); connected = false; loading = false;
                    if(wasConnected) showDisconnectWarning(ownName.isEmpty()?name:ownName);
                }
                if (text.startsWith("No USB serial") || text.startsWith("USB permission denied") ||
                        text.startsWith("USB open failed") || text.startsWith("BLE service discovery failed") ||
                        text.startsWith("Selected radio service not found") ||
                        text.startsWith("Required BLE characteristics missing") ||
                        text.startsWith("BLE notifications unavailable") ||
                        text.startsWith("BLE notification descriptor missing") ||
                        text.startsWith("BLE notification setup failed") || text.startsWith("USB permission or device open failed")) {close();loading = false;}
                debug(key+" "+text);
                state = text;
                if (this == mt && mtStatus != null) mtStatus.setText(ui("Meshtastic · ") + text);
                if (this == mc && mcStatus != null) mcStatus.setText(ui("MeshCore · ") + text);
                if (selected == this && activeLabel != null) activeLabel.setText(name + " · " + text);
                publishRadioUpdate();
            });
        }

        @Override public void status(String text) { updateStatus(text); }
        @Override public void ownBattery(String label) {
            int attempt=generation;
            main.post(()->{
                if(attempt!=generation || ownBattery.equals(label))return;
                ownBattery=label;
                publishRadioUpdate();
            });
        }
        private void messageSound(String kind,boolean startup) {
            if(startup && (startupSoundPlayed || !soundAllowed(kind)))return;
            if(startup)startupSoundPlayed=true;
            enqueueSound(kind,startup);
        }
        @Override public void usageSample(Float air,Float channel) {
            int attempt=generation;
            long timestamp=System.currentTimeMillis();
            main.post(()->{
                if(generation!=attempt || !connected || ownId.isEmpty() ||
                        !getPreferences(0).getBoolean("record_mt_usage",false))return;
                String device=meshcore?"mc:"+ownId:ownId;
                long recordingEpoch=SettingsBackup.readLong(getPreferences(0),"usage_recording_epoch",0);
                if(usageGeneration!=generation || usageRecordingEpoch!=recordingEpoch ||
                        timestamp-lastUsageSample>900000 || timestamp<lastUsageSample) {
                    usageSegment=java.util.UUID.randomUUID().toString();
                }
                usageGeneration=generation;usageRecordingEpoch=recordingEpoch;lastUsageSample=timestamp;
                String segment=(air==null && channel==null)?java.util.UUID.randomUUID().toString():usageSegment;
                if(air==null && channel==null)usageSegment=java.util.UUID.randomUUID().toString();
                storeRadioUpdate(()->chatStore.saveUsage(device,timestamp,air,channel,segment));
            });
        }
        private String usageSegment=java.util.UUID.randomUUID().toString();
        private int usageGeneration=-1;
        private long usageRecordingEpoch=-1,lastUsageSample;
        @Override public void pathReset(String id) {
            int attempt=generation;
            main.post(()->{
                if(generation!=attempt)return;
                NodeEntry n=knownNodes.get(id);
                if(n!=null)knownNodes.put(id,new NodeEntry(id,n.name,n.role,n.model,n.channel,-1,n.latitude,n.longitude));
                publishRadioUpdate();
            });
        }
        @Override public void ownRadioUsage(String label) {
            int attempt=generation;
            main.post(()->{
                if(attempt!=generation || ownRadioUsage.equals(label))return;
                ownRadioUsage=label;
                publishRadioUpdate();
            });
        }
        @Override public void loadingProgress(String stage,int nodes,int channels) {
            int attempt=generation;
            main.post(()->{if(generation!=attempt||!loading||installingNodes)return;
                loadingStage=stage;loadingNodes=nodes;loadingChannels=channels;
                state=stage+" · "+nodes+" nodes, "+channels+" channels";
                publishRadioUpdate();
            });
        }
        String loraSaveName="",loraMessage="";
        AlertDialog connectivityProgress;
        boolean connectivityReadRequested;
        @Override public void connectivityResult(ConnectivityAdmin.State state,String message,boolean reconnect){
            int attempt=generation;
            main.post(()->{
                if(generation!=attempt||closing)return;
                if(connectivityProgress!=null)connectivityProgress.dismiss();
                connectivityProgress=null;
                boolean edit=connectivityReadRequested;connectivityReadRequested=false;
                if(edit&&state!=null&&(state.wifiSupported||(!meshcore&&state.bleSupported)))showConnectivityEditor(this,state,message);
                else new AlertDialog.Builder(MainActivity.this).setTitle(ui("Radio Wi-Fi / Bluetooth"))
                    .setMessage(ownName+"\n\n"+ui(message)+(reconnect?"\n\n"+ui("Wi-Fi: connect the phone to the same network, then use TCP / Wi-Fi with the radio's IP. Bluetooth: enable Bluetooth on the phone and scan for the radio again. USB remains a recovery option where the firmware supports it."):""))
                    .setPositiveButton(ui("OK"),null).show();
            });
        }
        @Override public void loraSettingsResult(byte[] snapshot,boolean verified,String message){
            int attempt=generation;String device=ownId,radio=meshcore?"mc":"mt",name=loraSaveName;
            main.post(()->{if(generation!=attempt)return;
                loraSaveName="";loraMessage=message;
                if(snapshot!=null&&!name.isEmpty())try{
                    JSONArray profiles=loraProfiles();
                    if(profiles.length()>=100)throw new IllegalArgumentException("The 100-profile limit was reached. Delete an old profile first.");
                    profiles.put(new JSONObject().put("id",java.util.UUID.randomUUID().toString()).put("radio",radio).put("device",device)
                        .put("deviceName",ownName).put("name",name).put("created",System.currentTimeMillis())
                        .put("summary",LoRaSettingsAdmin.summary(meshcore,snapshot)).put("data",java.util.Base64.getEncoder().encodeToString(snapshot)));
                    if(!getPreferences(0).edit().putString("lora_profiles_v1",profiles.toString()).commit())throw new IllegalArgumentException("Could not save settings on this phone.");
                }catch(Exception error){loraMessage="Settings were not saved: "+error.getMessage();}
                sendLoRaProfiles();
            });
        }
        @Override public void radioSettings(String label) {
            int currentGeneration=generation;
            main.post(()->{if(generation!=currentGeneration||label.isEmpty())return;
                if(settingsGeneration!=generation || !label.equals(rfLabel)) settingsSince=System.currentTimeMillis()/1000;
                settingsGeneration=generation;
                rfLabel=label;if(!ownId.isEmpty())getPreferences(0).edit().putString("radio_rf:"+(meshcore?"mc":"mt")+":"+ownId,label).apply();
                rememberReceptionSettings();publishRadioUpdate();
                if(pageReady&&web!=null)web.evaluateJavascript("if(!document.getElementById('tab-map').hidden)AndroidBridge.loadMap()",null);
            });
        }
        private void rememberReceptionSettings() {
            if(ownId.isEmpty()||rfLabel.isEmpty()||settingsGeneration!=generation)return;
            String radio=meshcore?"mc":"mt",device=ownId,label=rfLabel;long since=settingsSince;
            storeUpdate(()->chatStore.recordReceptionSettings(radio,device,label,since));
        }
        @Override public void syncComplete() {
            int currentGeneration=generation;
            main.post(() -> {
                if(generation!=currentGeneration) return;
                if(!loading||installingNodes)return;
                installingNodes=true;loadingStage="Saving nodes";
                List<Runnable> install=new ArrayList<>(loadingStorage);loadingStorage.clear();
                if(!meshcore){
                    String device=ownId;
                    List<NodeEntry> nodes=new ArrayList<>(knownNodes.values());
                    Map<String,NodePosition> positions=new LinkedHashMap<>(nodePositions);
                    install.add(()->{
                        if(generation!=currentGeneration)return;
                        for(NodeEntry node:nodes)persistPosition("mt",device,node.id,node.name,node.role,
                                positions.getOrDefault(node.id,NodePosition.unknown(node.latitude,node.longitude)),false,currentGeneration);
                    });
                }
                Map<String,String> names=new LinkedHashMap<>(loadingContactNames);loadingContactNames.clear();
                if(!names.isEmpty())install.add(()->{
                    if(generation!=currentGeneration)return;
                    SharedPreferences.Editor editor=getPreferences(0).edit();
                    for(Map.Entry<String,String> name:names.entrySet())editor.putString(name.getKey(),name.getValue());
                    editor.apply();
                });
                storeRadioUpdate(()->{for(Runnable work:install)work.run();});
                publishRadioUpdate();
                flushRadioStorage(()->{
                    if(generation!=currentGeneration||!loading||storageFailed)return;
                    installingNodes=false;loading=false;syncSucceeded=true;loadingStage="Ready";main.post(()->offerRenumber(this));
                    if(!meshcore){
                        SharedPreferences.Editor edit=getPreferences(0).edit();String prefix="mt_ignored:"+ownId+":";
                        for(String setting:getPreferences(0).getAll().keySet())if(setting.startsWith(prefix)&&!Boolean.TRUE.equals(radioIgnored.get(setting.substring(prefix.length()))))edit.remove(setting);
                        edit.apply();
                    }
                    reconcileContactFavorites();
                    roomAccess.clear();queueRoomLogins(this);
                    state="Connected · "+knownNodes.size()+" nodes, "+channelNames.size()+" channels";
                    debug(key+" sync complete elapsedMs="+(SystemClock.elapsedRealtime()-loadingStartedAt)+" messages="+loadingMessages+" nodes="+knownNodes.size()+" channels="+channelNames.size());
                    publish();requestRadioMapUpdate();
                });
            });
        }
        @Override public void syncFailed(String reason) {
            int currentGeneration=generation;
            main.post(()->{
                if(generation!=currentGeneration)return;
                storageFailed=true;installingNodes=false;loadingStorage.clear();
                loadingContactNames.clear();
                if(!meshcore){markPendingUnconfirmed();generation++;close();knownNodes.clear();channelNames.clear();}
                loading=false;syncSucceeded=false;updateStatus(reason);
                if(pageReady)web.evaluateJavascript("window.onActionNotice('Radio loading error',"+JSONObject.quote(reason)+")",null);
                publish();
            });
        }
        @Override public void ownNode(String id, String name) {
            int currentGeneration = generation;
            main.post(() -> {
                if (generation != currentGeneration || id.isEmpty()) return;
                String radio = meshcore ? "mc" : "mt";
                if(knownOnly&&chatStore.getRadio(radio,id)==null){generation++;close();connected=false;loading=false;updateStatus("Discovered radio is not saved; add it manually");return;}
                if(!requestedId.isEmpty()&&(!requestedId.equals(id)||!requestedRadio.equals(radio))&&!sameDevice(this,requestedRadio,requestedId)){generation++;close();connected=false;loading=false;updateStatus("Radio identity differs from the saved device");return;}
                for(RadioSession other:sessions.values())if(other!=this&&other.connected&&other.meshcore==meshcore&&other.ownId.equals(id)) {
                    generation++;close();connected=false;loading=false;updateStatus("This radio is already connected");return;
                }
                if (!id.equals(ownId)) {
                    readThrough.clear();
                    ownId = id; ownName = name; chats.clear(); directs.clear();
                    if(settingsGeneration!=generation)rfLabel=getPreferences(0).getString("radio_rf:"+radio+":"+id,"");
                    loadSessionHistory(this);
                    if(loading)rememberQueuedSince();
                    rememberReceptionSettings();
                }
                if(!rfLabel.isEmpty())getPreferences(0).edit().putString("radio_rf:"+radio+":"+id,rfLabel).apply();
                NodeEntry local = knownNodes.get(id);
                if (local != null && !local.name.isEmpty()) ownName = local.name;
                else if (!name.isEmpty() && (!name.equals("Meshtastic " + id) || ownName.isEmpty())) ownName = name;
                String savedName=ownName,savedAddress=bleAddress;
                storeUpdate(()->chatStore.saveRadio(radio,id,savedName,savedAddress));
                if(meshcore||!loading||installingNodes)for(NodeEntry known:knownNodes.values()){
                    NodePosition position=nodePositions.getOrDefault(known.id,NodePosition.unknown(known.latitude,known.longitude));
                    storeUpdate(()->persistPosition(radio,id,known.id,known.name,known.role,position,false,currentGeneration));
                }
                for(Map.Entry<String,Long> heard:earlyHeardTimes.entrySet()) {
                    String peer=heard.getKey(),settings=earlyHeardSettings.getOrDefault(peer,"");long seconds=heard.getValue();
                    storeUpdate(()->chatStore.heard(radio,id,peer,seconds,settings));
                }
                earlyHeardTimes.clear();earlyHeardSettings.clear();
                requestedId="";requestedRadio="";
                if (meshcore) selectedMc=this; else selectedMt=this;
                for (Map.Entry<Integer,String> item : channelNames.entrySet()) {
                    int index=item.getKey();String title=item.getValue();
                    storeUpdate(()->chatStore.saveChannel(radio,id,index,title));
                }
                publishRadioUpdate();
            });
        }
        @Override public void reaction(int channel,String sender,String peer,String text,long time,long packetId,long replyId) {
            int currentGeneration=generation;
            main.post(()->{
                if(generation!=currentGeneration||ownId.isEmpty()||text.isEmpty())return;
                saveMtIncoming(channel,sender,peer,text,time,-1,packetId,replyId,true);
            });
        }
        // PhoneAPI packets may arrive while the node transaction is installing.
        // Serialize their deduplication + persistence with that transaction, never wait on SQLite on main.
        private void saveMtIncoming(int channel,String sender,String peer,String text,long heardAt,int hops,long packetId,long replyId,boolean reaction) {
            saveMtIncoming(channel,sender,peer,text,heardAt,hops,packetId,replyId,reaction,false);
        }
        /** storeForward: a Store & Forward replay; it gets a "Via S&F" mark and a debug log line saying whether it was new. */
        private void saveMtIncoming(int channel,String sender,String peer,String text,long heardAt,int hops,long packetId,long replyId,boolean reaction,boolean storeForward) {
            int attempt=generation;String device=ownId;boolean startup=loading;boolean deduplicate=heardAt>0||loading;
            long arrival=System.currentTimeMillis()/1000,since=queuedSince;
            radioWorker.execute(()->{
                if(generation!=attempt)return;
                // No radio time (often a Store & Forward replay) or a radio clock that is off: use the phone's; never sort a reply before its message.
                // A packet that waited on the radio while the phone was away keeps the time the radio received it.
                long receivedAt=MessageTime.incoming(heardAt,arrival,replyId==0?0:chatStore.packetTime("mt",device,replyId),!startup,since);
                try {
                    if(reaction?chatStore.hasPacket("mt",device,packetId):
                            deduplicate&&chatStore.hasMessage("mt",device,peer.isEmpty()?channel:-1,peer,sender,text,heardAt,false)||chatStore.hasIncomingPacket("mt",device,sender,packetId)){
                        if(storeForward)debug("S&F replay from "+sender+" to "+(peer.isEmpty()?"channel "+channel:"DM")+": already in chat");
                        return;
                    }
                    ChatEntry entry=new ChatEntry(sender,text,false,receivedAt);
                    // Only a reaction to the user's own message is news worth a badge and a notification.
                    String reactedTo=reaction?chatStore.ownMessageText("mt",device,replyId):null;
                    entry.receivedChannel=channel;entry.packetId=packetId;entry.replyId=replyId;entry.hops=hops;entry.reaction=reaction;entry.unread=!reaction||reactedTo!=null;
                    android.database.sqlite.SQLiteDatabase db=chatStore.getWritableDatabase();db.beginTransactionNonExclusive();
                    try {
                        if(reaction){
                            entry.id=chatStore.save("mt",device,peer.isEmpty()?channel:-1,sender,text,entry.time,receivedAt,false,"",peer);
                            chatStore.setReferences(entry.id,packetId,replyId);chatStore.setReaction(entry.id,true);
                            if(entry.unread)chatStore.setUnread(entry.id,true);
                        }else{
                            entry.id=chatStore.saveIncoming("mt",device,peer.isEmpty()?channel:-1,sender,text,entry.time,receivedAt,peer,hops,packetId,replyId,entry.paths);
                            if(storeForward){entry.via="sf";chatStore.setVia(entry.id,"sf");}
                            if(!peer.isEmpty())chatStore.heard("mt",device,peer,receivedAt,"");
                        }
                        db.setTransactionSuccessful();
                    }finally{db.endTransaction();}
                    if(storeForward)debug("S&F replay from "+sender+" to "+(peer.isEmpty()?"channel "+channel:"DM")+": shown");
                    main.post(()->{
                        if(closing||generation!=attempt||!device.equals(ownId))return;
                        if(peer.isEmpty())chats.computeIfAbsent(channel,ignored->new ArrayList<>()).add(entry);
                        else directs.computeIfAbsent(peer,ignored->new ArrayList<>()).add(entry);
                        persistentIncoming(this,channel,peer,entry,startup);
                        if(!reaction){saveIncomingShape(peer.isEmpty()?channel:-1,sender,text,receivedAt);saveIncomingDelete(peer.isEmpty()?channel:-1,sender,text);saveIncomingMecp(peer.isEmpty()?channel:-1,sender,text,receivedAt);}
                        if(entry.unread){
                            unread=true;showMessageNotification(this,sender,reaction?reactionNotice(text,reactedTo):text);
                            if(!notificationsSilenced("mt",sender))messageSound(peer.isEmpty()?"mt":"dm",startup);
                        }
                        publishRadioUpdate();
                    });
                }catch(Exception error){main.post(()->{
                    if(closing||generation!=attempt)return;
                    if(loading)syncFailed("Could not save Meshtastic message. Reconnect to retry.");
                    else nodeActionResult(ui("Could not save Meshtastic message: ")+error.getMessage());
                });}
            });
        }
        @Override public void lastHeard(String id,long seconds,boolean viaRadio,boolean mqtt) {
            int currentGeneration=generation;
            main.post(()->{if(generation!=currentGeneration)return;
                if(ownId.isEmpty()){
                    if(seconds>earlyHeardTimes.getOrDefault(id,0L)){
                        earlyHeardTimes.put(id,seconds);earlyHeardSettings.put(id,mqtt?ReceptionSettings.MQTT:viaRadio?observedSettings(seconds):"");
                    }
                    return;
                }
                if(importedNode(ownId,id)&&(loading||!viaRadio))return; // Imported snapshots are not reception evidence.
                String radio=meshcore?"mc":"mt",device=ownId,settings=mqtt?ReceptionSettings.MQTT:viaRadio?observedSettings(seconds):"";
                storeUpdate(()->chatStore.heard(radio,device,id,seconds,settings));publishRadioUpdate();
            });
        }
        @Override public void signalSample(String target,long seconds,Float snr,Integer rssi,int hops,String stats,boolean requested,boolean mqtt) {
            int currentGeneration=generation;
            main.post(()->{if(generation!=currentGeneration||closing||ownId.isEmpty())return;
                try {
                    long phoneReceipt=System.currentTimeMillis();
                    JSONObject sample=new JSONObject().put("time",seconds>0?seconds*1000:phoneReceipt)
                        .put("phoneTime",seconds<=0).put("hops",hops).put("stats",stats).put("requested",requested).put("mqtt",mqtt)
                        .put("settings",ReceptionSettings.signalObserved(rfLabel,generation,settingsGeneration,settingsSince,seconds,phoneReceipt/1000)).put("timeSource",meshcore?"message":"reception");
                    if(snr!=null)sample.put("snr",snr);if(rssi!=null)sample.put("rssi",rssi);
                    String device=(meshcore?"mc:":"")+ownId;
                    String radio=meshcore?"mc":"mt",receiver=ownId,settings=sample.optString("settings");
                    // The signal chart may use phone receipt time for an undated report.
                    // That is not evidence of when the radio heard this node (queued reports
                    // can arrive on reconnect). Preserve the radio/message timestamp here.
                    long heardSeconds=seconds;
                    long sampleSeconds=seconds>0?seconds:phoneReceipt/1000;
                    storeUpdate(()->{
                        if(settings.isEmpty()&&!mqtt)try{sample.put("settings",chatStore.receptionSettings(radio,receiver,sampleSeconds));}catch(JSONException ignored){}
                        chatStore.saveSignal(device,target,sample.toString());
                        if(!mqtt&&!target.equals(receiver))chatStore.heard(radio,receiver,target,heardSeconds,settings);
                    });
                    if(!loading)flushRadioStorage(()->{
                        if(generation==currentGeneration&&pageReady&&!closing){web.evaluateJavascript("window.onSignalSampleSaved("+JSONObject.quote(key)+","+JSONObject.quote(target)+")",null);publishRadioUpdate();requestRadioMapUpdate();}
                    });
                } catch(JSONException ignored){}
            });
        }
        @Override public void signalQuality(long requestId,String target,String result) {
            int currentGeneration=generation;
            main.post(()->{if(generation!=currentGeneration||closing)return;
                if(pendingSignal!=requestId)return;
                pendingSignal=0;signalNotice(target,result,false);
                nodeActionResult(result);
            });
        }
        @Override public void advertResult(String text,boolean success) {
            int currentGeneration=generation;
            main.post(()->{if(generation==currentGeneration) showAdvertResult(this,text,success);});
        }
        @Override public void message(int channel,String sender,String text,long receivedAt,int hops) {channelMessage(channel,sender,text,receivedAt,hops,0,0);}
        @Override public void storeForwardText(int channel,String sender,boolean direct,String text,long receivedAt,int hops,long packetId,long replyId) {
            if(meshcore){RadioProtocol.Events.super.storeForwardText(channel,sender,direct,text,receivedAt,hops,packetId,replyId);return;}
            int currentGeneration = generation;
            main.post(() -> {
                if (generation != currentGeneration || ownId.isEmpty()) return;
                saveMtIncoming(channel,sender,direct?sender:"",text,receivedAt,hops,packetId,replyId,false,true);
            });
        }
        @Override public void channelMessage(int channel, String sender, String text, long receivedAt, int hops,long packetId,long replyId) {
            int currentGeneration = generation;
            main.post(() -> {
                if (generation != currentGeneration) return;
                if (ownId.isEmpty()) return;
                if(!meshcore){saveMtIncoming(channel,sender,"",text,receivedAt,hops,packetId,replyId,false);return;}
                if ((receivedAt>0 || loading) && (chatStore.hasMessage(meshcore ? "mc" : "mt",ownId,channel,"",sender,text,receivedAt,false)||retimedBefore(channel,"",sender,text,receivedAt))) return;
                // The sender's clock may be unset or wrong; then the message is saved under the phone's time.
                ChatEntry entry = new ChatEntry(sender, text, false, meshCoreTime(channel,"",sender,text,receivedAt,false));
                entry.hops=hops;entry.packetId=packetId;entry.replyId=replyId;entry.unread=true;
                JSONArray captured=pendingPaths.remove(pathKey(channel,receivedAt,text));
                if(captured!=null)entry.paths=captured.toString();
                entry.id=chatStore.saveIncoming(meshcore?"mc":"mt",ownId,channel,entry.sender,
                    entry.text,entry.time,entry.receivedAt,"",hops,packetId,replyId,entry.paths);
                persistentIncoming(this,channel,"",entry,loading);
                saveIncomingMarker(channel,sender,text,receivedAt);
                saveIncomingShape(channel,sender,text,receivedAt);
                saveIncomingDelete(channel,sender,text);
                saveIncomingMecp(channel,sender,text,receivedAt);
                chats.computeIfAbsent(channel, ignored -> new ArrayList<>()).add(entry);
                unread = true;
                showMessageNotification(this, sender, text);
                if(!notificationsSilenced(meshcore?"mc":"mt",notificationSender(this,sender,text)))messageSound(meshcore?"mc":"mt",loading);
                if (selected == this && page == 1 && selectedChannel() == channel) renderChat();
                publishRadioUpdate();
            });
        }
        @Override public void directMessage(String id,String text,long receivedAt,int hops) {directPacket(id,text,receivedAt,hops,0,0);}
        @Override public void directPacket(String id, String text, long receivedAt, int hops,long packetId,long replyId) {
            directPacket(-1,id,text,receivedAt,hops,packetId,replyId);
        }
        @Override public void roomLogin(String id,boolean success,String access) {
            int currentGeneration=generation;
            main.post(()->{
                if(generation!=currentGeneration)return;
                boolean awaited=id.equals(roomLoginTarget);
                roomLoginTarget="";roomLoginToken=0;
                NodeEntry room=knownNodes.get(id);
                String name=room==null||room.name.isEmpty()?id:room.name;
                if(success)roomAccess.put(id,access);else roomAccess.remove(id);
                if(awaited||success)nodeActionResult(success?ui("Logged in to ")+name+" · "+ui(roomAccessLabel(access)):ui("Room login refused by ")+name+ui(". Check the password."),key);
                publish();
                nextRoomLogin(this);
            });
        }
        @Override public void roomPost(String roomId,String author,String text,long receivedAt,int hops) {
            int currentGeneration=generation;
            main.post(()->{
                if(generation!=currentGeneration)return;
                // Room posts are stored in the room's conversation under their author, so each bubble shows who wrote it.
                String sender=roomAuthor(this,roomId,author);
                if(ownId.isEmpty())return;
                if((receivedAt>0||loading)&&(chatStore.hasMessage("mc",ownId,-1,roomId,sender,text,receivedAt,false)||retimedBefore(-1,roomId,sender,text,receivedAt)))return;
                // Room history is old on purpose; only a room clock before 2020 or ahead of the phone is replaced.
                ChatEntry entry=new ChatEntry(sender,text,false,meshCoreTime(-1,roomId,sender,text,receivedAt,true));
                entry.hops=hops;entry.unread=true;
                entry.id=chatStore.saveIncoming("mc",ownId,-1,sender,text,entry.time,entry.receivedAt,roomId,hops,0,0,entry.paths);
                persistentIncoming(this,-1,roomId,entry,loading);
                chatStore.heard("mc",ownId,roomId,receivedAt,observedSettings(receivedAt));
                directs.computeIfAbsent(roomId,ignored->new ArrayList<>()).add(entry);
                unread=true;
                NodeEntry writer=knownNodes.get(sender);
                showMessageNotification(this,roomId,(writer!=null&&!writer.name.isEmpty()?writer.name:sender)+": "+text);
                if(!notificationsSilenced("mc",roomId))messageSound("dm",loading);
                publishRadioUpdate();
            });
        }
        @Override public void directPacket(int channel,String id,String text,long receivedAt,int hops,long packetId,long replyId) {
            int currentGeneration = generation;
            main.post(() -> {
                if (generation != currentGeneration) return;
                if (ownId.isEmpty()) return;
                if(!meshcore){saveMtIncoming(channel,id,id,text,receivedAt,hops,packetId,replyId,false);return;}
                if ((receivedAt>0 || loading) && (chatStore.hasMessage(meshcore ? "mc" : "mt",ownId,-1,id,id,text,receivedAt,false)||retimedBefore(-1,id,id,text,receivedAt))) return;
                ChatEntry entry = new ChatEntry(id, text, false, meshCoreTime(-1,id,id,text,receivedAt,false));
                entry.hops=hops;entry.packetId=packetId;entry.replyId=replyId;entry.unread=true;
                entry.id=chatStore.saveIncoming(meshcore?"mc":"mt",ownId,-1,id,text,entry.time,
                    entry.receivedAt,id,hops,packetId,replyId,entry.paths);
                persistentIncoming(this,-1,id,entry,loading);
                saveIncomingMarker(-1,id,text,receivedAt);
                saveIncomingShape(-1,id,text,receivedAt);
                saveIncomingDelete(-1,id,text);
                saveIncomingMecp(-1,id,text,receivedAt);
                chatStore.heard(meshcore?"mc":"mt",ownId,id,receivedAt,meshcore?observedSettings(receivedAt):"");
                directs.computeIfAbsent(id, ignored -> new ArrayList<>()).add(entry);
                unread = true;
                showMessageNotification(this, id, text);
                if(!notificationsSilenced(meshcore?"mc":"mt",id))messageSound("dm",loading);
                publishRadioUpdate();
            });
        }
        @Override public void nodeName(String id,String name,long observedAt) {
            int attempt=generation;
            main.post(()->{
                if(generation!=attempt)return;
                String radio=meshcore?"mc":"mt";
                storeUpdate(()->{try{
                    ContactsStore.updateNodeName(chatStore,radio,id,name,observedAt);
                    if(chatStore.updateKnownRadioName(radio,id,name,observedAt)) {
                        Runnable refresh=()->{
                            for(RadioSession remembered:sessions.values())
                                if(remembered.matches(radio,id)&&!remembered.connected&&!remembered.loading)remembered.ownName=name;
                            publishRadioUpdate();
                        };
                        List<Runnable> committed=radioCommitCallbacks.get();
                        if(committed!=null)committed.add(refresh);else main.post(refresh);
                    }
                }catch(Exception error){debug("Contact node name update failed");}});
            });
        }
        @Override public void positionInfo(String id,NodePosition incoming) {
            int attempt=generation;
            main.post(()->{
                if(generation!=attempt)return;
                NodePosition old=nodePositions.get(id),chosen=NodePosition.choose(old,incoming);
                latestPositionReports.put(id,incoming);
                if(chosen==old)ignoredPositionReports.add(id);else ignoredPositionReports.remove(id);
                if(chosen!=null&&chosen.valid())nodePositions.put(id,chosen);
            });
        }
        @Override public void node(String id, String name, String role, String model, int channel, int hops, double latitude, double longitude) {
            int currentGeneration = generation;
            main.post(() -> {
                if (generation != currentGeneration) return;
                NodeEntry old = knownNodes.get(id);
                String displayName=name.trim().isEmpty()||name.equals(id)
                        ?old!=null&&!old.name.trim().isEmpty()?old.name:id:name.trim();
                if(!meshcore && !ownId.isEmpty() && !id.equals(ownId)){
                    String seenKey="mt_seen_identity:"+ownId+":"+id;
                    SharedPreferences prefs=getPreferences(0);
                    boolean alerts=prefs.getBoolean("new_node_alerts",true)&&!notificationsSilenced("mt",id);
                    if(!model.isEmpty()&&!prefs.contains(seenKey)){
                        prefs.edit().putBoolean(seenKey,true).apply();
                        if(syncSucceeded && !loading && connected && alerts)
                            MessageNotifications.showNewNode(MainActivity.this,ownId,id,displayName);
                    }
                    if(alerts)MessageNotifications.updateNewNodeName(MainActivity.this,ownId,id,displayName);
                }
                NodePosition position=nodePositions.getOrDefault(id,NodePosition.unknown(latitude,longitude));
                double lat=position.valid()?position.latitude:old==null?Double.NaN:old.latitude;
                double lon=position.valid()?position.longitude:old==null?Double.NaN:old.longitude;
                knownNodes.put(id, new NodeEntry(id,
                        name.isEmpty() && old != null ? old.name : name,
                        role.isEmpty() && old != null ? old.role : role,
                        model.isEmpty() && old != null ? old.model : model,
                        channel,
                        hops < 0 && old != null ? old.hops : hops,
                        lat,lon));
                // A Meshtastic node first heard live (not in the radio's node list at connect) is added by
                // the firmware as not favourite and not ignored, so the app knows its radio state already.
                if(!meshcore&&!id.equals(ownId)){radioFavorites.putIfAbsent(id,false);radioIgnored.putIfAbsent(id,false);}
                if(!ownId.isEmpty()){
                    boolean changedPosition=meshcore&&old!=null&&position.valid()
                            &&(lat!=old.latitude||lon!=old.longitude)&&!ignoredPositionReports.contains(id);
                    String radio=meshcore?"mc":"mt",device=ownId;
                    if(meshcore||!loading||installingNodes)storeUpdate(()->{NodePosition saved=persistPosition(radio,device,id,name,role,position,changedPosition,currentGeneration);
                            if(changedPosition&&saved==position&&saved.valid())showMapGeofenceAlerts("mc",device,id,name,saved);
                        });
                }
                if (id.equals(ownId) && !name.isEmpty()) {
                    ownName = name;
                    String radio=meshcore?"mc":"mt",address=bleAddress;
                    storeUpdate(()->chatStore.saveRadio(radio,id,name,address));
                }
                if(!ownId.isEmpty()&&!name.isEmpty()) {
                    String setting="contact_name:"+(meshcore?"mc":"mt")+":"+ownId+":"+id;
                    if(loading&&!meshcore&&!installingNodes)loadingContactNames.put(setting,name);
                    else storeUpdate(()->getPreferences(0).edit().putString(setting,name).apply());
                }
                if (!loading && selected == this && page == 2) renderNodes();
                publishRadioUpdate();
                if(meshcore||!loading||installingNodes)requestRadioMapUpdate();
            });
        }
        @Override public void favorite(String id,boolean value) {
            int attempt=generation;
            main.post(()->{
                if(generation!=attempt||ownId.isEmpty())return;
                radioFavorites.put(id,value);
                String scope=favoriteScope(this,id);
                SharedPreferences prefs=getPreferences(0);
                if(!prefs.getBoolean("favorite_migrated:"+scope,false)){
                    SharedPreferences.Editor edit=prefs.edit().putBoolean("favorite_migrated:"+scope,true);
                    if(prefs.getBoolean(scope,false)&&!prefs.contains("favorite_pending:"+scope))edit.putString("favorite_pending:"+scope,java.util.UUID.randomUUID()+":true");
                    edit.apply();
                }
                getPreferences(0).edit().putBoolean("radio_favorite:"+favoriteScope(this,id),value).apply();
                publishRadioUpdate();
            });
        }
        @Override public void favoriteResult(String id,boolean value,boolean success,String message) {
            int attempt=generation;
            main.post(()->{
                if(generation!=attempt||!id.equals(favoriteInFlight))return;
                String pending="favorite_pending:"+favoriteScope(this,id);
                if(success&&getPreferences(0).getString(pending,"").equals(favoriteToken))getPreferences(0).edit().remove(pending).apply();
                if(!success)failedFavorites.add(favoriteToken);
                favoriteInFlight="";favoriteToken="";
                nodeActionResult(message,key);publish();sendContactNodes();
            });
        }
        @Override public void radioRemoved(String id,boolean success,String message){
            int attempt=generation;
            main.post(()->{
                if(generation!=attempt||!id.equals(removeInFlight))return;
                removeInFlight="";removeCheckAt=SystemClock.elapsedRealtime()+2000;
                debug(key+" "+(success?"Removed node not heard for 30 days from radio: ":"Old node not removed from radio: ")+id+(success?"":" ("+message+")"));
                if(!success){failedRemovals.add(id);return;}
                knownNodes.remove(id);radioFavorites.remove(id);
                if(protocol!=null)protocol.forgetNode(id);
                publish();sendContactNodes();
            });
        }
        @Override public void publicContact(NodeContact contact,boolean stored){main.post(()->{if(nodeCopies!=null&&!closing)nodeCopies.learn(contact,stored);});}
        @Override public void radioAdded(String id,boolean success,String message){
            int attempt=generation;
            main.post(()->{
                if(generation!=attempt||!id.equals(copyInFlight)||nodeCopies==null)return;
                copyInFlight="";
                String radio=meshcore?"mc":"mt";NodeContact contact=nodeCopies.contact(radio,id);
                debug(key+" "+(success?"Added node from another radio: ":"Node from another radio not added: ")+id+(success?"":" ("+message+")"));
                if(success){
                    if(contact!=null&&protocol!=null)protocol.contactAdded(contact,knownNodes.containsKey(id),this);
                    nodeCopies.clear(radio,ownId,id);
                    nodeActionResult(ui("Node copied to ")+(ownName.isEmpty()?name:ownName),key);
                }else{
                    if(contact!=null&&!knownNodes.containsKey(id))markCopied(this,contact,false);
                    nodeCopies.failed(radio,ownId,id,message);
                }
                pushNodeCopy(radio,id);publish();sendContactNodes();
            });
        }
        @Override public void ignored(String id,boolean value){
            int attempt=generation;
            main.post(()->{
                if(generation!=attempt||meshcore||ownId.isEmpty())return;
                radioIgnored.put(id,value);
                SharedPreferences.Editor edit=getPreferences(0).edit();String setting="mt_ignored:"+ownId+":"+id;
                if(value)edit.putBoolean(setting,true);else edit.remove(setting);edit.apply();
                publishRadioUpdate();
            });
        }
        @Override public void ignoreResult(String id,boolean value,boolean success,String message){
            int attempt=generation;
            main.post(()->{
                if(generation!=attempt||!id.equals(ignoreInFlight))return;
                ignoreInFlight="";nodeActionResult(message,key);publish();sendIgnoredNodes(message);
            });
        }
        @Override public void position(String id, double latitude, double longitude) {
            int currentGeneration = generation;
            main.post(() -> {
                if (generation != currentGeneration) return;
                if(ignoredPositionReports.contains(id))return;
                NodePosition position=nodePositions.getOrDefault(id,NodePosition.unknown(latitude,longitude));
                NodePosition report=latestPositionReports.getOrDefault(id,position);
                if(!position.valid())return;
                if(id.equals(ownId)){ownLatitude=position.latitude;ownLongitude=position.longitude;}
                NodeEntry old = knownNodes.get(id);
                if (old != null) knownNodes.put(id, new NodeEntry(id, old.name, old.role,
                        old.model, old.channel, old.hops, position.latitude, position.longitude));
                if(!ownId.isEmpty()){
                    String radio=meshcore?"mc":"mt",device=ownId;
                    String name=old==null?"":old.name,role=old==null?"":old.role;
                    storeUpdate(()->{NodePosition saved=persistPosition(radio,device,id,name,role,position,true,currentGeneration);
                        // Evaluate the current report's circle even when the map retains an older precise fix.
                        if(report.canTriggerGeofence(radio)&&(saved==report||NodePosition.choose(saved,report)!=saved))
                            showMapGeofenceAlerts(radio,device,id,name.isEmpty()?id:name,report);
                    });
                }
                publishRadioUpdate();
                if(meshcore||!loading||installingNodes)requestRadioMapUpdate();
            });
        }
        /** Overlay and geofence parts sent as text (MapShapeShare); a completed shape is saved on the map. */
        /** Direct messages count as private; a channel is private when its key is not a well-known one (ChannelPrivacy). */
        Boolean channelPrivate(int channel){
            if(channel<0)return true;
            if(protocol==null)return null;
            return ChannelPrivacy.isPrivate(meshcore,channelNames.get(channel),protocol.channelAdmin().secrets.get(channel));
        }
        /** Updates and deletes of shared map items are honoured only on private channels and in direct messages. */
        boolean trustedForUpdates(int channel){return Boolean.TRUE.equals(channelPrivate(channel));}
        private void saveIncomingShape(int channel,String sender,String text,long receivedAt) {
            String body=text,from=sender;
            MapShapeShare.Part part=MapShapeShare.parse(body);
            if(part==null&&meshcore&&channel>=0){
                int prefix=text.indexOf(": ");
                if(prefix>0){from=text.substring(0,prefix);body=text.substring(prefix+2);part=MapShapeShare.parse(body);}
            }
            if(part==null)return;
            if(channel>=0&&tacticalMuted(channel))return;
            String radio=meshcore?"mc":"mt";
            String data=shapeParts.accept(radio+"\n"+ownId+"\n"+channel+"\n"+from,part,System.currentTimeMillis());
            if(data==null)return;
            // A mark too long for one message arrives in parts, with the usual marker text inside.
            if(data.startsWith("m:")){if(meshcore)saveIncomingMarker(channel,from,data,receivedAt);return;}
            try{
                MapShapeShare.Shape shape=MapShapeShare.decode(data);
                long time=receivedAt>0?receivedAt*1000:System.currentTimeMillis();
                // On a public channel anyone could reuse the share id, so each version is kept as its own item.
                String id=sharedItemId(radio,ownId,from,trustedForUpdates(channel)?part.id:part.id+"\n"+data);
                String name=from;NodeEntry contact=channel<0||!meshcore?knownNodes.get(from):null;
                if(contact!=null&&!contact.name.isEmpty())name=contact.name;
                // A received geofence arrives with alerts off, like an imported file: the user reviews it first.
                JSONObject item=new JSONObject().put("id",id).put("kind",shape.kind).put("title",shape.name).put("description","")
                        .put("geometry",shape.geometry).put("enabled",!"geofence".equals(shape.kind)).put("share",part.id).put("expires",shape.expires)
                        .put("style",shape.style==null?JSONObject.NULL:shape.style).put("circle",shape.circle==null?JSONObject.NULL:shape.circle)
                        .put("from",name+(meshcore?" · MeshCore":" · Meshtastic")).put("sender",from)
                        .put("radio",radio).put("device",ownId).put("channel",channel).put("created",time).put("edited",time);
                mapData.put(item,true);sendMapData();
            }catch(Exception error){debug("Invalid shared map shape ignored: "+error.getMessage());}
        }
        /**
         * An MECP message with a position becomes a map mark for a day, on every channel (emergencies are
         * never muted). Repeats of the same message from the same sender give the same mark.
         */
        private void saveIncomingMecp(int channel,String sender,String text,long receivedAt){
            String body=Mecp.messageText(text),from=sender;
            if(body==null)return;
            if(meshcore&&channel>=0&&!text.startsWith("MECP/")){int prefix=text.indexOf(": ");if(prefix>0)from=text.substring(0,prefix);}
            Mecp message=Mecp.parse(body);
            if(message==null||!message.hasPosition)return;
            try{
                long time=receivedAt>0?receivedAt*1000:System.currentTimeMillis();
                if(time<System.currentTimeMillis()-MECP_MARK_MS)return;
                String radio=meshcore?"mc":"mt";
                String identity=new JSONArray().put(radio).put(ownId).put(channel).put(from).put(message.text).toString();
                String name=from;NodeEntry contact=channel<0||!meshcore?knownNodes.get(from):null;
                if(contact!=null&&!contact.name.isEmpty())name=contact.name;
                JSONObject item=new JSONObject().put("id","mecp-"+java.util.UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8)))
                        .put("kind","mark").put("title","MECP").put("description",message.text).put("mecp",message.text)
                        .put("geometry",new JSONObject().put("type","Point").put("coordinates",new JSONArray().put(message.longitude).put(message.latitude)))
                        .put("from",name+(meshcore?" · MeshCore":" · Meshtastic")).put("sender",from).put("expires",time+MECP_MARK_MS)
                        .put("radio",radio).put("device",ownId).put("channel",channel).put("enabled",true).put("created",time).put("edited",time);
                mapData.put(item,true);sendMapData();
            }catch(JSONException error){debug("Invalid MECP mark ignored");}
        }
        /** mx:<share id> removes a mark or shape that the same sender shared earlier; others' items are untouched. */
        private void saveIncomingDelete(int channel,String sender,String text) {
            String share=MeshCoreMarker.deleted(text,meshcore&&channel>=0);
            if(share==null||!trustedForUpdates(channel))return;
            String from=sender;
            if(meshcore&&channel>=0&&!text.startsWith("mx:")){int prefix=text.indexOf(": ");if(prefix>0)from=text.substring(0,prefix);}
            String radio=meshcore?"mc":"mt",id=sharedItemId(radio,ownId,from,share);
            try{
                JSONArray items=mapData.items();
                for(int i=0;i<items.length();i++){JSONObject item=items.getJSONObject(i);
                    if(id.equals(item.getString("id"))&&radio.equals(item.optString("radio"))){mapData.delete(id);sendMapData();return;}}
            }catch(JSONException error){debug("Shared map delete ignored");}
        }
        private void saveIncomingMarker(int channel,String sender,String text,long receivedAt) {
            if(!meshcore)return;
            MeshCoreMarker marker=MeshCoreMarker.parse(sender,text,channel>=0);
            if(marker==null)return;
            try {
                long time=receivedAt>0?receivedAt*1000:System.currentTimeMillis();
                if(!MapLocationHistory.recent(time,System.currentTimeMillis()))return;
                String trackSender=channel<0?sender:marker.title.matches("Location @[0-9a-fA-F]{12}")?marker.title.substring(10).toLowerCase(java.util.Locale.ROOT):"";
                boolean tracking=!trackSender.isEmpty()&&(marker.title.equals("Location")||marker.title.matches("Location @[0-9a-fA-F]{12}"));
                String identity=new JSONArray().put(ownId).put(channel).put(marker.sender)
                        .put(marker.latitude).put(marker.longitude).put(marker.title).toString();
                if(tracking)identity=new JSONArray().put(ownId).put(channel).put(trackSender).toString();
                String id="mc-"+java.util.UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8));
                // With a share id, a later message from the same sender updates this mark.
                if(!tracking&&!marker.share.isEmpty()&&trustedForUpdates(channel))id=sharedItemId("mc",ownId,marker.sender,marker.share);
                if(!tracking&&channel>=0&&tacticalMuted(channel))return;
                String name=marker.sender;
                NodeEntry contact=channel<0?knownNodes.get(name):null;
                if(contact!=null&&!contact.name.isEmpty())name=contact.name;
                JSONObject point=new JSONObject().put("type","Point")
                        .put("coordinates",new JSONArray().put(marker.longitude).put(marker.latitude));
                JSONObject item=new JSONObject().put("id",id).put("kind","mark").put("title",tracking?"Location":marker.title)
                        .put("description",marker.note).put("from",name+" · MeshCore").put("sender",marker.sender).put("symbol",marker.symbol).put("geometry",point)
                        .put("share",marker.share).put("expires",marker.expires)
                        .put("radio","mc").put("device",ownId).put("channel",channel).put("created",time).put("edited",time);
                if(tracking)mapData.sharedLocation("mc",ownId,id,trackSender,name,channel,marker.latitude,marker.longitude,time);
                mapData.put(item,true);
                sendMapData();
            }catch(JSONException error){debug("Invalid MeshCore marker ignored");}
        }
        @Override public void waypoint(String sender,long waypointId,String name,String description,double latitude,double longitude,boolean deleted) {
            waypoint(sender,waypointId,name,description,latitude,longitude,deleted,System.currentTimeMillis()/1000,-1);
        }
        @Override public void waypoint(String sender,long waypointId,String name,String description,double latitude,double longitude,boolean deleted,long receivedAt,int channel) {
            waypoint(sender,waypointId,name,description,latitude,longitude,deleted,receivedAt,channel,0,0);
        }
        @Override public void waypoint(String sender,long waypointId,String name,String description,double latitude,double longitude,boolean deleted,long receivedAt,int channel,int icon,long expire) {
            waypoint(sender,waypointId,name,description,latitude,longitude,deleted,receivedAt,channel,icon,expire,channel<0);
        }
        @Override public void waypoint(String sender,long waypointId,String name,String description,double latitude,double longitude,boolean deleted,long receivedAt,int channel,int icon,long expire,boolean direct) {
            int currentGeneration=generation;
            main.post(()->{
                if(generation!=currentGeneration||meshcore||ownId.isEmpty())return;
                String itemId="mt-"+sender.replace("!","")+"-"+Long.toHexString(waypointId);
                // On a public channel a waypoint id can be reused by anyone: keep each version, ignore deletes.
                // Location sharing keeps one item per sender so its track stays whole.
                if(!direct&&!trustedForUpdates(channel)){
                    if(deleted)return;
                    if(!name.trim().equals("Location")){
                        String identity=name+"\n"+description+"\n"+latitude+"\n"+longitude+"\n"+icon+"\n"+expire;
                        itemId+="-"+java.util.UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8)).toString().substring(0,8);
                    }
                }
                if(deleted){mapData.delete(itemId);sendMapData();return;}
                try{
                    long time=receivedAt>0?receivedAt*1000:System.currentTimeMillis();
                    if(!MapLocationHistory.recent(time,System.currentTimeMillis()))return;
                    if(name.trim().equals("Location")){
                        NodeEntry contact=knownNodes.get(sender);String label=contact==null||contact.name.isEmpty()?sender:contact.name;
                        mapData.sharedLocation("mt",ownId,itemId,sender,label,channel,latitude,longitude,time);
                    }
                    if(!direct&&!name.trim().equals("Location")&&tacticalMuted(channel))return;
                    NodeEntry from=knownNodes.get(sender);
                    JSONObject item=new JSONObject().put("id",itemId).put("kind","mark")
                            .put("title",name.trim().isEmpty()?"Waypoint from "+sender:name.trim())
                            .put("description",MeshCoreMarker.fromWaypoint(MeshtasticProtocol.waypointSymbol(icon),description)[1].trim())
                            .put("symbol",MeshCoreMarker.fromWaypoint(MeshtasticProtocol.waypointSymbol(icon),description)[0])
                            .put("from",(from==null||from.name.isEmpty()?sender:from.name)+" · Meshtastic").put("sender",sender)
                            .put("expires",expire>1?expire*1000:0)
                            .put("geometry",new JSONObject().put("type","Point").put("coordinates",new JSONArray().put(longitude).put(latitude)))
                            .put("radio","mt").put("device",ownId).put("channel",direct?-1:channel).put("enabled",true)
                            .put("created",time).put("edited",time);
                    mapData.put(item,true);sendMapData();
                    // The mark also shows as a line in that channel's (or contact's) chat; shared locations do not.
                    if(!name.trim().equals("Location")){
                        String[] parts=MeshCoreMarker.fromWaypoint(MeshtasticProtocol.waypointSymbol(icon),description);
                        String line=MeshCoreMarker.encode(latitude,longitude,(name.trim().isEmpty()?"Waypoint":name.trim()).replace('|',' '),parts[0],parts[1].trim().replace('|',' '));
                        saveMtIncoming(direct?-1:channel,sender,direct?sender:"",line,receivedAt,-1,0,0,false);
                    }
                }catch(JSONException error){debug("Invalid radio waypoint ignored");}
            });
        }
        @Override public void nodeShortName(String id,String shortName){shortNames.put(id,shortName);}
        @Override public boolean tacticalMuted(int channel){return channel>=0&&MainActivity.this.tacticalMuted(meshcore?"mc":"mt",ownId,channel);}
        final AtakFountain.Receiver fountainReceiver=new AtakFountain.Receiver();
        final Map<Integer,FountainSend> fountainSends=new java.util.HashMap<>();
        /** A long CoT event for ATAK sent in several packets; more are sent only when an ATAK receiver asks for them. */
        final class FountainSend {
            final byte[] typed;final int id,k,channel,gen;final String peer;int next,bursts;
            final Runnable forget=this::forget;
            FountainSend(byte[] typed,int channel,String peer){
                this.typed=typed;this.channel=channel;this.peer=peer==null?"":peer;gen=generation;
                id=AtakFountain.newTransferId(ownId);k=AtakFountain.blocks(typed.length);
            }
            void forget(){fountainSends.remove(id);}
            int start(){fountainSends.put(id,this);int count=AtakFountain.firstSend(k);burst(count);return count;}
            void burst(int count){
                bursts++;main.removeCallbacks(forget);
                for(int i=0;i<count;i++){int index=next++;main.postDelayed(()->packet(index),i*AtakFountain.PACE_MS);}
                main.postDelayed(forget,count*AtakFountain.PACE_MS+AtakFountain.KEEP_MS);
            }
            void packet(int index){
                if(generation!=gen||!connected||protocol==null||fountainSends.get(id)!=this)return;
                try{send(((MeshtasticProtocol)protocol).dataCommand(CotMarker.PORT,AtakFountain.packet(typed,id,index),channel,peer));}
                catch(Exception error){debug("ATAK part not sent: "+error.getMessage());}
            }
            void ack(byte[] ack){
                if(ack[6]==AtakFountain.COMPLETE&&java.util.Arrays.equals(java.util.Arrays.copyOfRange(ack,11,19),AtakFountain.hash(typed))){
                    main.removeCallbacks(forget);fountainSends.remove(id);return;
                }
                int needed=ack[6]==AtakFountain.NEED_MORE?AtakFountain.needed(ack):Math.max(1,k/4);
                if(bursts<AtakFountain.MAX_BURSTS&&needed>0)burst(Math.min(needed,2*k));
            }
        }
        /** Sends typed data (type byte first) to ATAK in parts; returns the number of packets sent first. */
        int sendFountain(byte[] typed,int channel,String peer){return new FountainSend(typed,channel,peer).start();}
        /** Parts of a long CoT event from ATAK, or an ATAK answer to our own parts. */
        @Override public void fountainPacket(String sender,byte[] packet,long receivedAt,int channel,boolean direct) {
            int currentGeneration=generation;
            main.post(()->{
                if(generation!=currentGeneration||meshcore||ownId.isEmpty()||protocol==null)return;
                if(AtakFountain.isAck(packet)){
                    FountainSend own=fountainSends.get(AtakFountain.transferId(packet));
                    if(own!=null)own.ack(packet);
                    return;
                }
                byte[] data=fountainReceiver.accept(sender,packet,System.currentTimeMillis());
                if(data==null||data.length<2)return;
                // Confirm to the sender, twice as the ATAK plugin does, so it stops sending parts.
                byte[] ack=AtakFountain.ack(AtakFountain.transferId(packet),AtakFountain.COMPLETE,AtakFountain.blocks(data.length),0,AtakFountain.hash(data));
                Runnable confirm=()->{
                    if(generation!=currentGeneration||!connected||protocol==null)return;
                    try{send(((MeshtasticProtocol)protocol).dataCommand(CotMarker.PORT,ack,channel,""));}
                    catch(Exception error){debug("ATAK confirmation not sent: "+error.getMessage());}
                };
                confirm.run();main.postDelayed(confirm,1500);
                if(data[0]!=AtakFountain.TYPE_COT&&data[0]!='0')return;
                CotMarker.Event cot=CotMarker.parse(java.util.Arrays.copyOfRange(data,1,data.length));
                if(cot!=null)cotEvent(sender,cot,receivedAt,channel,direct);
            });
        }
        /** A mark from ATAK (CoT on port 257): updates and deletes only on a private channel or DM, as for other shared items. */
        @Override public void cotEvent(String sender,CotMarker.Event event,long receivedAt,int channel,boolean direct) {
            int currentGeneration=generation;
            main.post(()->{
                if(generation!=currentGeneration||meshcore||ownId.isEmpty())return;
                boolean trusted=direct||trustedForUpdates(channel);
                String radio="mt";
                try{
                    if(!event.deleteUid.isEmpty()){
                        if(!trusted)return;
                        String id="cot-"+java.util.UUID.nameUUIDFromBytes((radio+"\n"+ownId+"\n"+sender+"\n"+event.deleteUid).getBytes(StandardCharsets.UTF_8));
                        JSONArray items=mapData.items();
                        for(int i=0;i<items.length();i++)if(id.equals(items.getJSONObject(i).getString("id"))){mapData.delete(id);sendMapData();return;}
                        return;
                    }
                    String[] typed=CotMarker.symbol(event.type,event.note);
                    String symbol=typed[0],note=typed[1];
                    if(symbol==null||!direct&&tacticalMuted(channel))return;
                    long time=receivedAt>0?receivedAt*1000:System.currentTimeMillis();
                    if(!MapLocationHistory.recent(time,System.currentTimeMillis()))return;
                    String key=radio+"\n"+ownId+"\n"+sender+"\n"+event.uid;
                    if(!trusted)key+="\n"+event.title+"\n"+event.note+"\n"+event.latitude+"\n"+event.longitude+"\n"+event.type;
                    String id="cot-"+java.util.UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
                    NodeEntry from=knownNodes.get(sender);
                    long expires=event.stale>time&&event.stale<time+400L*24*3600*1000?event.stale:0;
                    String title=event.title.length()>100?event.title.substring(0,100):event.title;
                    JSONObject item=new JSONObject().put("id",id).put("kind","mark").put("title",title)
                            .put("description",note.length()>500?note.substring(0,500):note).put("symbol",symbol)
                            .put("from",(from==null||from.name.isEmpty()?sender:from.name)+" · Meshtastic (ATAK)").put("sender",sender).put("expires",expires)
                            .put("geometry",new JSONObject().put("type","Point").put("coordinates",new JSONArray().put(event.longitude).put(event.latitude)))
                            .put("radio",radio).put("device",ownId).put("channel",direct?-1:channel).put("enabled",true).put("created",time).put("edited",time);
                    mapData.put(item,true);sendMapData();
                }catch(JSONException error){debug("Invalid ATAK mark ignored");}
            });
        }
        /** An ATAK user on the mesh (Meshtastic ATAK plugin): one map mark per sender, kept 30 minutes after the last report. */
        @Override public void takPosition(String sender,String callsign,double latitude,double longitude,int team,long receivedAt,int channel) {
            int currentGeneration=generation;
            main.post(()->{
                if(generation!=currentGeneration||meshcore||ownId.isEmpty())return;
                try{
                    long time=receivedAt>0?receivedAt*1000:System.currentTimeMillis();
                    if(!MapLocationHistory.recent(time,System.currentTimeMillis()))return;
                    if(channel>=0&&tacticalMuted(channel))return;
                    String identity="tak\n"+ownId+"\n"+sender;
                    String id="tak-"+java.util.UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8));
                    mapData.sharedLocation("mt",ownId,id,sender,callsign,channel,latitude,longitude,time);
                    JSONObject item=new JSONObject().put("id",id).put("kind","mark").put("title",callsign).put("description","ATAK")
                            .put("symbol","friendly").put("from",callsign+" · Meshtastic (ATAK)").put("sender",sender).put("expires",time+30*60000L)
                            .put("geometry",new JSONObject().put("type","Point").put("coordinates",new JSONArray().put(longitude).put(latitude)))
                            .put("radio","mt").put("device",ownId).put("channel",channel).put("enabled",true).put("created",time).put("edited",time);
                    mapData.put(item,true);sendMapData();
                }catch(JSONException error){debug("Invalid ATAK position ignored");}
            });
        }
        @Override public void ownPosition(double latitude, double longitude) {
            int currentGeneration = generation;
            main.post(() -> {
                if (generation != currentGeneration) return;
                if (!MapData.valid(latitude,longitude)) return;
                NodePosition position=nodePositions.get(ownId);
                ownLatitude=position!=null&&position.valid()?position.latitude:latitude;
                ownLongitude=position!=null&&position.valid()?position.longitude:longitude;
                if(!ownId.isEmpty()){
                    String radio=meshcore?"mc":"mt",device=ownId,title=ownName;
                    NodeEntry own=knownNodes.get(ownId);String role=own==null?(meshcore?"Companion":""):own.role;
                    NodePosition saved=position!=null&&position.valid()?position:NodePosition.unknown(ownLatitude,ownLongitude);
                    storeUpdate(()->persistPosition(radio,device,device,title,role,saved,false,currentGeneration));
                }
                publishRadioUpdate();if(meshcore||!loading||installingNodes)requestRadioMapUpdate();
            });
        }
        @Override public void actionResult(String text) {
            int currentGeneration = generation;
            main.post(() -> {
                if (generation != currentGeneration) return;
                updateStatus(text.startsWith(MeshCoreStatus.TITLE+": ")?ui("Repeater status received"):text.startsWith(MeshCoreStatus.ROOM_TITLE+": ")?ui("Room server status received"):text);
                if (pageReady) web.evaluateJavascript("window.onNodeActionResult(" + JSONObject.quote(text) + ","+JSONObject.quote(key)+")", null);
            });
        }
        @Override public void sendResult(boolean accepted, String detail) {
            int currentGeneration = generation;
            main.post(() -> {
                if (generation != currentGeneration) return;
                ChatEntry entry = pendingSends.poll();
                if (entry != null) {
                    entry.delivery = accepted ? "sent" : "failed";
                    chatStore.setDelivery(entry.id, entry.delivery);
                }
                if (!accepted) updateStatus(detail);
                publish();
            });
        }
        @Override public void channel(int index, String name) {
            int currentGeneration = generation;
            main.post(() -> {
                if (generation != currentGeneration) return;
                channelNames.put(index, name.isEmpty() ? "Channel " + index : name);
                if (!ownId.isEmpty()) {
                    String radio=meshcore?"mc":"mt",device=ownId,title=channelNames.get(index);
                    storeUpdate(()->chatStore.saveChannel(radio,device,index,title));
                }
                if (selected == this) refreshChannels(index);
                publishRadioUpdate();
            });
        }
        @Override public void channelRemoved(int index){
            int attempt=generation;main.post(()->{if(generation!=attempt)return;
                channelNames.remove(index);
                String radio=meshcore?"mc":"mt",device=ownId;
                storeUpdate(()->chatStore.removeChannel(radio,device,index));
                if(selected==this)refreshChannels(-1);publishRadioUpdate();
            });
        }
        String channelSetupMessage="";
        @Override public void channelSetupResult(String message) {
            int attempt=generation;
            main.post(()->{if(generation!=attempt)return;channelSetupMessage=message;sendNodeManagement(meshcore?"mc":"mt",ownId,"");});
        }
    }

    private static String displayTime(long seconds) {
        if(seconds<=0)return "Time unavailable";
        Date date=new Date(seconds*1000);
        return DateFormat.getDateInstance(DateFormat.MEDIUM).format(date)+" "+new java.text.SimpleDateFormat("HH:mm",java.util.Locale.getDefault()).format(date);
    }
    private static final class ChatEntry {
        boolean reaction;
        int receivedChannel=-1;
        long id = -1, packetId=0, replyId=0;
        final String sender, text, time;
        final long receivedAt;
        final boolean own;
        String delivery;
        String paths="[]";
        boolean unread;
        String via="";
        int hops=-1, heardRepeats=-1;
        ChatEntry(String sender, String text, boolean own) {
            this(sender,text,own,System.currentTimeMillis()/1000);
        }
        ChatEntry(String sender, String text, boolean own, long receivedAt) {
            this.sender = sender; this.text = text; this.own = own;
            this.delivery = own ? "queued" : "";
            this.receivedAt = receivedAt;
            this.time = displayTime(receivedAt);
        }
        ChatEntry(ChatStore.Message saved) {
            reaction=saved.reaction;id = saved.id; packetId=saved.packetId;replyId=saved.replyId; sender = saved.sender; text = saved.text; time = displayTime(saved.receivedAt);
            receivedAt = saved.receivedAt; own = saved.own; delivery = saved.delivery; unread=saved.unread; hops=saved.hops; heardRepeats=saved.heardRepeats;paths=saved.paths;via=saved.via;
        }
    }

    private static final class NodeEntry {
        final String id, name, role, model;
        final int channel, hops;
        final double latitude, longitude;
        NodeEntry(String id, String name, String role, String model, int channel, int hops, double latitude, double longitude) {
            this.id = id; this.name = name; this.role = role; this.model = model;
            this.channel = channel; this.hops = hops; this.latitude = latitude; this.longitude = longitude;
        }
    }

    private static final class ChannelChoice {
        final int index;
        final String name;
        ChannelChoice(int index, String name) { this.index = index; this.name = name; }
        @Override public String toString() { return name + "  ·  " + index; }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if(mapPackPickerOpen){
            state.putStringArray("mapPackSelection",new String[]{pendingMapPackKind,pendingMapPackSchema,pendingMapPackTitle,pendingMapPackSource,pendingMapPackDate});
        }
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String[] selection=savedInstanceState==null?null:savedInstanceState.getStringArray("mapPackSelection");
        if(selection!=null&&selection.length==5){
            pendingMapPackKind=selection[0];pendingMapPackSchema=selection[1];pendingMapPackTitle=selection[2];
            pendingMapPackSource=selection[3];pendingMapPackDate=selection[4];mapPackPickerOpen=true;
        }
        debugLog=new DebugLog(getFilesDir());
        String appVersion="unknown";
        try{appVersion=getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception ignored){}
        debug("App start version="+appVersion+" Android="+Build.VERSION.RELEASE+" model="+Build.MODEL);
        debugLog.captureCrashes();
        if (Build.VERSION.SDK_INT >= 33) getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::navigateBack);
        sessions.put(mt.key,mt); sessions.put(mc.key,mc);
        RadioConnectionService.owner=new java.lang.ref.WeakReference<>(this);
        chatStore = new ChatStore(this);
        contactActions=new ContactActions(this,(event,value)->contactEvent(event,value));
        mapData = new MapData(chatStore,true);
        mapData.nodeKeep=this::nodesKeptPastRetention;
        mapData.neverHeard=this::importedNode;
        radioWorker.execute(this::fillReceptionSettings);
        mapSnapshotWorker.execute(()->{try{mapData.prune();}catch(Exception e){debug("Map retention deferred");}});
        main.postDelayed(mapRetentionRunner,60000);
        satelliteCredentials = new SatelliteCredentials(this);
        mapPacks = new MapPacks(this);
        chatStore.markInterruptedSends();
        try{String pending=chatStore.pendingSettings();if(pending!=null){mergeSettings(new JSONObject(pending));chatStore.clearPendingSettings();}}catch(Exception error){debug("Backup settings recovery pending");}
        try {sendChain=new SendChain(getFilesDir());}catch(Exception error){debug("Cannot restore sending chain: "+error.getClass().getSimpleName());}
        initPersistentJobs();
        initMtPings();
        initNodeCopies();
        main.postDelayed(chainRunner,1000);
        main.postDelayed(splitRunner,100);
        // Android 15+ draws apps edge to edge. Keep the entire web viewport inside
        // the system bars so its fixed header, composer, and bottom tabs remain usable.
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        else getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        getWindow().setStatusBarColor(0xff0d1117);
        getWindow().setNavigationBarColor(0xff0d1117);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(usbPermissionReceiver, new IntentFilter(USB_PERMISSION), Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(usbPermissionReceiver, new IntentFilter(USB_PERMISSION));
        if(Build.VERSION.SDK_INT>=33)registerReceiver(bluetoothStateReceiver,new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),Context.RECEIVER_EXPORTED);
        else registerReceiver(bluetoothStateReceiver,new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED));
        WebViewAssetLoader assets = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this)).build();
        if((getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE)!=0)WebView.setWebContentsDebuggingEnabled(true);
        web = new WebView(this);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setUserAgentString(settings.getUserAgentString()+" SV8TTL-LoRa-Dash/0.1");
        settings.setDomStorageEnabled(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onJsConfirm(WebView view, String url, String message, JsResult result) {
                new AlertDialog.Builder(MainActivity.this).setMessage(message)
                        .setPositiveButton(ui("OK"), (dialog, which) -> result.confirm())
                        .setNegativeButton(ui("Cancel"), (dialog, which) -> result.cancel())
                        .setOnCancelListener(dialog -> result.cancel()).show();
                return true;
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri uri=request.getUrl();
                if("appassets.androidplatform.net".equals(uri.getHost())&&uri.getPath()!=null&&uri.getPath().startsWith("/packs/"))
                    return mapPacks.serveSlice(uri.getPath(),uri.getQueryParameter("offset"),uri.getQueryParameter("length"));
                if("appassets.androidplatform.net".equals(uri.getHost())&&uri.getPath()!=null&&uri.getPath().startsWith("/satellite/"))
                    return mapPacks.serveSatellite(uri.getPath());
                return assets.shouldInterceptRequest(request.getUrl());
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri target = request.getUrl();
                if (APP_URL.equals(target.toString())) return false;
                String scheme = target.getScheme();
                if ("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme)) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, target)); }
                    catch (ActivityNotFoundException error) { android.util.Log.w("OverMesh", "No browser for link", error); }
                }
                return true;
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, android.webkit.WebResourceError error) {
                Uri resource=request.getUrl();
                // Keep queries, fragments and external paths (which can contain secrets) out of exports.
                String location=resource.getScheme()+"://"+resource.getHost();
                if("appassets.androidplatform.net".equals(resource.getHost())) location+=resource.getPath();
                debug("WebView load error code="+error.getErrorCode()+" mainFrame="+request.isForMainFrame()+" resource="+location);
            }
            @Override public void onPageFinished(WebView view, String url) {
                debug("WebView page finished app="+APP_URL.equals(url));
                pageReady = APP_URL.equals(url); publish();
                openNotificationTarget();
                if(pageReady&&!closing&&!startupCheckStarted){
                    startupCheckStarted=true;
                    offerStartupUpdate=true;
                    checkForUpdates();
                }
                if(pageReady&&!mapPackStatus.isEmpty())mapPackImportStatus(mapPackStatus,mapPackStatusBusy,mapPackStatusPercent);
                if(pageReady&&!closing){sendMecpPacks();checkMecpPacks(false);}
                if(pageReady&&!closing)sendContacts(); // Chat shows linked contact names from the start.
            }
        });
        web.addJavascriptInterface(new Bridge(), "AndroidBridge");
        FrameLayout safeArea = new FrameLayout(this);
        safeArea.setBackgroundColor(0xff0d1117);
        safeArea.addView(web, new FrameLayout.LayoutParams(-1, -1));
        safeArea.setOnApplyWindowInsetsListener((view, insets) -> {
            int left, top, right, bottom;
            if (Build.VERSION.SDK_INT >= 30) {
                Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                Insets keyboard = insets.getInsets(WindowInsets.Type.ime());
                left = bars.left; top = bars.top; right = bars.right;
                bottom = Math.max(bars.bottom, keyboard.bottom);
            } else {
                left = insets.getSystemWindowInsetLeft();
                top = insets.getSystemWindowInsetTop();
                right = insets.getSystemWindowInsetRight();
                bottom = insets.getSystemWindowInsetBottom();
            }
            view.setPadding(left, top, right, bottom);
            return insets;
        });
        setContentView(safeArea);
        safeArea.requestApplyInsets();
        web.loadUrl(APP_URL);
    }

    @Override public void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        // The Activity is no longer recreated for these changes (see AndroidManifest.xml), so follow
        // the phone's font size here as a newly created WebView would.
        if(web!=null)web.getSettings().setTextZoom(Math.round(config.fontScale*100));
    }

    private void navigateBack() {
        if (pageReady && web != null) web.evaluateJavascript("window.navigateBack()", null);
    }
    @Override public void onBackPressed() { navigateBack(); }

    private JSONObject notificationSilences() {
        try{return new JSONObject(getPreferences(0).getString("notification_silences","{}"));}
        catch(JSONException error){return new JSONObject();}
    }
    private boolean silenceActive(JSONObject rules,String key) {
        JSONObject rule=rules.optJSONObject(key);if(rule==null)return false;
        long until=rule.optLong("until",0);return until==-1||until>System.currentTimeMillis();
    }
    private boolean notificationsSilenced(String radio,String node) {
        JSONObject rules=notificationSilences();
        if(silenceActive(rules,"all")||silenceActive(rules,"node:"+radio+":"+node.toLowerCase(java.util.Locale.ROOT)))return true;
        if(node.isEmpty())return false;
        boolean hasContact=false;java.util.Iterator<String> keys=rules.keys();
        while(keys.hasNext()){String key=keys.next();if(key.startsWith("contact:")&&silenceActive(rules,key)){hasContact=true;break;}}
        if(!hasContact)return false;
        try{JSONArray people=ContactsStore.all(chatStore);
            for(int i=0;i<people.length();i++){JSONObject person=people.getJSONObject(i);
                if(person.optLong("deletedAt",0)>0||!silenceActive(rules,"contact:"+person.optString("id")))continue;
                JSONArray nodes=person.optJSONArray("nodes");if(nodes==null)continue;
                for(int j=0;j<nodes.length();j++){JSONObject assigned=nodes.getJSONObject(j);
                    if(radio.equals(assigned.optString("radio"))&&node.equalsIgnoreCase(assigned.optString("id")))return true;}
            }
        }catch(Exception error){debug("Could not resolve notification contact");}
        return false;
    }

    private boolean backgroundMessagesAllowed() {
        return getPreferences(0).getBoolean("background_message_notifications",false) && MessageNotifications.allowed(this);
    }
    private String notificationSender(RadioSession session,String sender,String text){
        if(!session.meshcore||!"MeshCore".equals(sender))return sender;
        int longest=-1,matches=0;String match="";
        for(NodeEntry entry:session.knownNodes.values())if(!entry.name.isEmpty()&&text.startsWith(entry.name+": ")){
            if(entry.name.length()>longest){longest=entry.name.length();matches=1;match=entry.id;}
            else if(entry.name.length()==longest)matches++;
        }
        if(matches>0)return matches==1?match:"";
        int separator=text.indexOf(": ");
        return separator>0?"heard-name:"+text.substring(0,separator):"";
    }
    private String reactionNotice(String emoji,String original){
        String quoted=original.length()>60?original.substring(0,57)+"…":original;
        return emoji+" "+ui("reacted to your message:")+" "+quoted;
    }
    private void showMessageNotification(RadioSession s, String sender, String text) {
        if (visible || closing || notificationsSilenced(s.meshcore?"mc":"mt",notificationSender(s,sender,text)) || !backgroundMessagesAllowed()) return;
        NodeEntry contact = s.knownNodes.get(sender);
        String name = contact != null && !contact.name.isEmpty() ? contact.name : sender;
        MessageNotifications.show(this,(s.meshcore ? "MC" : "MT") + " · " + s.ownName + " · " + name,Mentions.plain(notificationText(text),s.meshcore,id->{
            if(id.equalsIgnoreCase(s.ownId))return s.ownName;
            NodeEntry mentioned=s.knownNodes.get(id);return mentioned==null?null:mentioned.name;
        }));
    }
    /** Map shape parts read as a short line instead of encoded points. */
    private String notificationText(String text){
        String body=text;int prefix=text.indexOf(": ");
        if(MeshCoreMarker.deleted(text,true)!=null)return ui("Removed a shared map item");
        MapShapeShare.Part part=MapShapeShare.parse(body);
        if(part==null&&prefix>0){body=text.substring(prefix+2);part=MapShapeShare.parse(body);}
        if(part==null){
            // A mark (MeshCore text, or the chat line of a Meshtastic waypoint) reads as its name.
            java.util.regex.Matcher mark=java.util.regex.Pattern.compile("^(?:(.+?): )?m:-?[0-9.]+,-?[0-9.]+\\|([^|\\r\\n]+)\\|poi").matcher(text);
            if(mark.find())return (mark.group(1)==null?"":mark.group(1)+": ")+"📍 "+ui("Mark")+" «"+mark.group(2)+"»";
            return text;
        }
        return (body==text?"":text.substring(0,prefix+2))+ui("Map shape")+" · "+part.index+"/"+part.count;
    }

    private final class Bridge {
        @JavascriptInterface public void setNotificationSilence(String scope,String target,String label,int minutes){main.post(()->{
            if(!scope.equals("all")&&!scope.equals("contact")&&!scope.equals("node"))return;
            if(minutes<0||minutes>525600||(!scope.equals("all")&&target.isEmpty()))return;
            try{JSONObject rules=notificationSilences();String key=scope.equals("all")?"all":scope+":"+(scope.equals("node")?target.toLowerCase(java.util.Locale.ROOT):target);
                rules.put(key,new JSONObject().put("label",label).put("until",minutes==0?-1:System.currentTimeMillis()+minutes*60000L));
                getPreferences(0).edit().putString("notification_silences",rules.toString()).apply();
                pendingTones.clear();main.removeCallbacks(advanceSoundQueue);if(activeTone!=null){activeTone.stop();activeTone=null;}
                MessageNotifications.cancel(MainActivity.this);
                getSystemService(android.app.NotificationManager.class).cancel(203);
                publish();
            }catch(JSONException error){nodeActionResult(ui("Could not save notification silence"));}
        });}
        @JavascriptInterface public void clearNotificationSilence(String key){main.post(()->{
            JSONObject rules=notificationSilences();rules.remove(key);getPreferences(0).edit().putString("notification_silences",rules.toString()).apply();publish();
        });}
        @JavascriptInterface public boolean usageRecording() {return getPreferences(0).getBoolean("record_mt_usage",false);}
        @JavascriptInterface public void recordUsage(boolean enabled) {getPreferences(0).edit().putBoolean("record_mt_usage",enabled).putLong("usage_recording_epoch",System.currentTimeMillis()).apply();}
        @JavascriptInterface public String usageDevices() {return chatStore.usageDevices().toString();}
        @JavascriptInterface public String usageHistory(String device,long start,long end,boolean graph,int page) {
            return chatStore.usageHistory(device,start,end,graph,page).toString();
        }
        @JavascriptInterface public void deleteUsage(String device,long start,long end) {
            main.post(()->{
                int[] deleted=new int[1];
                storeRadioUpdate(()->deleted[0]=chatStore.getWritableDatabase().delete("mt_usage",
                        "device=? AND time BETWEEN ? AND ?",new String[]{device,String.valueOf(start),String.valueOf(end)}));
                flushRadioStorage(()->{
                    if(pageReady && !closing)web.evaluateJavascript("usageDeleted("+deleted[0]+")",null);
                });
            });
        }
        @JavascriptInterface public void showActionNotice(String title,String text) {
            main.post(() -> {
                if(visible && !closing && !isFinishing())
                    new AlertDialog.Builder(MainActivity.this).setTitle(title).setMessage(text).setPositiveButton(ui("OK"),null).show();
            });
        }
        @JavascriptInterface public void openSavedChat(String radio,String id,int channel){main.post(()->{
            ChatStore.KnownRadio known=chatStore.getRadio(radio,id);if(known==null)return;
            RadioSession target=null;for(RadioSession s:sessions.values())if(s.matches(radio,id)){target=s;if(s.connected)break;}
            if(target==null){target=new RadioSession(known.name,radio.equals("mc"));target.ownId=id;target.ownName=known.name;sessions.put(target.key,target);loadSessionHistory(target);}
            chatLeft=target;publish();if(pageReady)web.evaluateJavascript("window.openSavedChatView("+channel+")",null);
        });}
        /** device: one of the user's own MT radios, or empty for all of them. */
        @JavascriptInterface public void clearSignalHistory(String device,String peer,boolean statistics) {
            main.post(()->{
                if(!validSignalScope(device,peer))return;
                flushRadioStorage(()->{
                    for(String id:device.isEmpty()?chatStore.signalReceivers(peer):java.util.Collections.singletonList(device))chatStore.clearSignalFields(id,peer,statistics);
                    signalHistory(device,peer);
                });
            });
        }
        /** The saved readings of one node, as heard by one of the user's own MT radios or (empty device) by all of them. */
        @JavascriptInterface public void signalHistory(String device,String peer) {
            main.post(()->{
                if(!validSignalScope(device,peer))return;
                flushRadioStorage(null);
                radioWorker.execute(()->{
                    try {
                        List<String> receivers=chatStore.signalReceivers(peer);
                        JSONArray rows=new JSONArray();
                        for(String id:device.isEmpty()?receivers:java.util.Collections.singletonList(device)){
                            JSONArray own=chatStore.signals(id,peer);
                            for(int i=0;i<own.length();i++)rows.put(own.getJSONObject(i).put("device",id));
                        }
                        main.post(()->sendSignalHistory(device,peer,receivers,rows));
                    } catch(Exception error) {main.post(()->nodeActionResult(ui("Could not read saved readings")));}
                });
            });
        }
        @JavascriptInterface public void traceHistory(String radio,String device,String peer,long start,long end){main.post(()->{
            if(validTraceScope(radio,device,peer))sendTraceHistory(radio,device,peer,start,end,-1);
        });}
        /** Deletes the saved traceroutes sent from start through end: of one node by one radio or (empty device) all radios, or (empty radio) of all nodes. */
        @JavascriptInterface public void deleteTraces(String radio,String device,String peer,long start,long end){main.post(()->{
            if(!validTraceScope(radio,device,peer)||end<start)return;
            int[] deleted=new int[1];
            storeRadioUpdate(()->deleted[0]=chatStore.deleteTraces(radio,device,peer,start,end));
            flushRadioStorage(()->sendTraceHistory(radio,device,peer,start,end,deleted[0]));
        });}
        @JavascriptInterface public void deleteTrace(long id,String radio,String device,String peer,long start,long end){main.post(()->{
            if(!validTraceScope(radio,device,peer))return;
            int[] deleted=new int[1];
            storeRadioUpdate(()->deleted[0]=chatStore.deleteTrace(id));
            flushRadioStorage(()->sendTraceHistory(radio,device,peer,start,end,deleted[0]));
        });}
        @JavascriptInterface public void nodeCopyOpen(String radio,String id){main.post(()->{if(NodeCopyBook.validNode(radio,id))pushNodeCopy(radio,id);});}
        /** devices: JSON array of the user's own radio IDs that should get the node, now or when they next connect. */
        @JavascriptInterface public void nodeCopyStart(String radio,String id,String devices){main.post(()->{
            if(nodeCopies==null||!NodeCopyBook.validNode(radio,id))return;
            try{
                java.util.Set<String> chosen=new java.util.HashSet<>();JSONArray list=new JSONArray(devices);for(int i=0;i<list.length();i++)chosen.add(list.getString(i));
                java.util.Set<String> own=new java.util.HashSet<>();for(ChatStore.KnownRadio known:chatStore.radios())if(known.radio.equals(radio))own.add(known.id);
                for(RadioSession s:sessions.values())if(s.meshcore==radio.equals("mc")&&!s.ownId.isEmpty())own.add(s.ownId);
                for(String device:own)if(chosen.contains(device)&&!device.equalsIgnoreCase(id))nodeCopies.request(radio,device,id);
                for(RadioSession s:sessions.values())s.copyPumpAt=0;
            }catch(JSONException ignored){return;}
            pushNodeCopy(radio,id);
        });}
        @JavascriptInterface public void nodeCopyCancel(String radio,String id,String device){main.post(()->{
            if(nodeCopies==null||device==null||!NodeCopyBook.validNode(radio,id))return;
            nodeCopies.clear(radio,device,id);pushNodeCopy(radio,id);
        });}
        /** The MT radio whose ping log this is: the session's own ID, or the saved radio ID while it is not connected. */
        private String mtPingRadio(String key,String radio){
            RadioSession s=session(key);
            if(s!=null&&!s.meshcore&&!s.ownId.isEmpty())return s.ownId;
            return s==null||!s.meshcore?(MtPingBook.validNode(radio)?radio:""):"";
        }
        @JavascriptInterface public void mtPingOpen(String key,String peer,String radio){main.post(()->{
            String own=mtPingRadio(key,radio);if(own.isEmpty()||!MtPingBook.validNode(peer))return;
            pushMtPing(own,peer,"");
        });}
        /** The pings of one node from all of the user's MT radios. */
        @JavascriptInterface public void mtPingOpenAll(String peer){main.post(()->{if(MtPingBook.validNode(peer))pushAllMtPings(peer);});}
        @JavascriptInterface public void mtPingNow(String key,String peer){main.post(()->{
            RadioSession s=session(key);if(s==null||s.meshcore||s.ownId.isEmpty()||!MtPingBook.validNode(peer))return;
            if(!s.connected||s.loading||s.protocol==null){pushMtPing(s.ownId,peer,"Connect the radio and wait for it to finish loading.");return;}
            if(copyBlocks(s)){pushMtPing(s.ownId,peer,"");return;}
            try{sendMtPing(s,peer,false);}catch(JSONException ignored){}
        });}
        @JavascriptInterface public void mtPingSchedule(String key,String peer,double at,String radio){main.post(()->{
            String own=mtPingRadio(key,radio);if(own.isEmpty()||mtPings==null)return;
            try{mtPings.schedule(own,peer,(long)at,System.currentTimeMillis());saveMtPings();pushMtPing(own,peer,"Ping scheduled.");}
            catch(IllegalArgumentException|JSONException error){pushMtPing(own,peer,error.getMessage());}
        });}
        @JavascriptInterface public void mtPingCancel(String key,String peer,String id,String radio){main.post(()->{
            String own=mtPingRadio(key,radio);if(own.isEmpty()||mtPings==null)return;
            if(mtPings.cancel(id))saveMtPings();pushMtPing(own,peer,"");
        });}
        @JavascriptInterface public void mtPingClear(String key,String peer,String radio){main.post(()->{
            String own=mtPingRadio(key,radio);if(own.isEmpty()||mtPings==null)return;
            mtPings.clearLog(own,peer);saveMtPings();pushMtPing(own,peer,"");publish();
        });}
        /** The newest answered or failed ping for the node's "Last ping" line, or "". */
        @JavascriptInterface public String mtPingLast(String radio,String peer){
            JSONObject last=mtPings==null||radio==null||peer==null?null:mtPings.last(radio,peer);return last==null?"":last.toString();
        }
        @JavascriptInterface public void setRequestTimeout(String kind,int seconds){main.post(()->{
            if(!RequestTimeouts.KINDS.contains(kind)||seconds<RequestTimeouts.MIN||seconds>RequestTimeouts.MAX){nodeActionResult(ui("Choose a timeout from 5 to 600 seconds"));return;}
            getPreferences(0).edit().putInt(RequestTimeouts.key(kind),seconds).apply();publish();
        });}
        @JavascriptInterface public void saveMemberConfig(String json){main.post(()->{
            try {
                if(new JSONObject(getPreferences(0).getString("member_config","{}")).optBoolean("enabled"))return;
                JSONObject config=new JSONObject(json);
                config.getBoolean("enabled");config.getJSONArray("contacts");config.getJSONObject("channels");
                getPreferences(0).edit().putString("member_config",config.toString()).apply();publish();
            }catch(JSONException error){nodeActionResult(ui("Could not save member settings"));}
        });}
        @JavascriptInterface public void disableMemberMode(){main.post(()->{
            try{
                JSONObject config=new JSONObject(getPreferences(0).getString("member_config","{}"));
                config.put("enabled",false);
                getPreferences(0).edit().putString("member_config",config.toString()).apply();
                publish();
            }catch(JSONException error){nodeActionResult(ui("Could not disable member mode"));}
        });}
        @JavascriptInterface public void setMemberLanguage(String language){main.post(()->{
            String selected="el".equals(language)?"el":"en";
            getPreferences(0).edit().putString("member_language",selected).putString("app_language",selected).apply();publish();
        });}
        @JavascriptInterface public void setAppLanguage(String language){setMemberLanguage(language);}
        // Geofences hidden on the map. Kept in settings because the WebView has no web storage.
        @JavascriptInterface public String mapHiddenFences(){return getPreferences(0).getString("map_hidden_fences","[]");}
        @JavascriptInterface public void setMapHiddenFences(String json){
            try {
                JSONArray ids=new JSONArray(json==null?"[]":json),kept=new JSONArray();
                for(int i=0;i<ids.length()&&kept.length()<1000;i++){String id=ids.optString(i,"");if(!id.isEmpty()&&id.length()<200)kept.put(id);}
                getPreferences(0).edit().putString("map_hidden_fences",kept.toString()).apply();
            }catch(JSONException ignored){debug("Ignored invalid hidden geofence list");}
        }
        @JavascriptInterface public void persistentComposer(boolean busy){main.post(()->persistentComposing=busy);}
        @JavascriptInterface public void startPersistent(String destination,String text,boolean location,int minutes,int expiryMinutes,int retries){main.post(()->{
            try{
                if(persistentJobs==null)throw new IllegalArgumentException("Persistent storage unavailable");
                JSONObject target=new JSONObject(destination);RadioSession s=chainRadio(target);
                if(s==null||s.protocol==null)throw new IllegalArgumentException("Connect the original radio first");
                validatePersistentTarget(target,s,true);
                String value=text.trim();
                if(!location&&(value.isEmpty()||value.indexOf('\0')>=0||value.getBytes(StandardCharsets.UTF_8).length>s.protocol.textLimit(!target.optString("peer").isEmpty())))
                    throw new IllegalArgumentException("Persistent message must fit one radio packet (maximum "+s.protocol.textLimit(!target.optString("peer").isEmpty())+" UTF-8 bytes)");
                if(location&&checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED){
                    requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},PERSISTENT_LOCATION_PERMISSION);
                    throw new IllegalArgumentException("Allow precise location, then press Start again");
                }
                if(location&&!resumed)throw new IllegalArgumentException("Open the app to start location sharing");
                persistentJobs.add(target,value,location,minutes*60000L,expiryMinutes*60000L,retries);
                persistentComposing=false;contactEvent("onPersistentStarted",true);
            }catch(Exception e){contactEvent("onPersistentError",e.getMessage()==null?"Destination unavailable":e.getMessage());}
        });}
        @JavascriptInterface public void persistentAction(String id,String action){main.post(()->{
            try{
                if(persistentJobs==null)return;
                if("resume".equals(action)&&!resumed)throw new IllegalArgumentException("Open the app to resume");
                persistentJobs.action(id,action);
            }catch(Exception e){contactEvent("onPersistentError",e.getMessage());}
        });}
        @JavascriptInterface public void sendMemberLocation(String destinations,double lat,double lon){
            main.post(()->queueMemberMessage(destinations,"",new double[]{lat,lon}));
        }
        @JavascriptInterface public void sendMemberMessage(String destinations,String text){main.post(()->queueMemberMessage(destinations,text));}
        @JavascriptInterface public void connectAllAvailable(){main.post(MainActivity.this::connectAllAvailable);}
        @JavascriptInterface public void sendingChain(){main.post(()->showChain());}
        @JavascriptInterface public void newMultiSend(){main.post(()->chooseMultiSend());}
        @JavascriptInterface public void setMultiSendEnabled(boolean enabled){main.post(()->{
            getPreferences(0).edit().putBoolean("multi_send_enabled",enabled).apply();
            try{if(!enabled&&sendChain!=null){sendChain.data.put("paused",true);sendChain.save();}}catch(Exception error){chainError(error);}publish();
        });}
        @JavascriptInterface public void setChannelObservationSeconds(int seconds){main.post(()->{if(seconds>=1&&seconds<=300)getPreferences(0).edit().putInt("mc_channel_observation_seconds",seconds).apply();publish();});}
        @JavascriptInterface public void setMessageSplitEnabled(boolean enabled){main.post(()->{getPreferences(0).edit().putBoolean("message_split_enabled",enabled).apply();publish();});}
        @JavascriptInterface public void setMessageSplitIntervalSeconds(int seconds){main.post(()->{if(seconds>=1&&seconds<=300)getPreferences(0).edit().putInt("message_split_interval_seconds",seconds).apply();publish();});}
        @JavascriptInterface public void savePresetMessages(String json){main.post(()->{
            try {
                JSONArray messages=new JSONArray(json);
                if(messages.length()>50)throw new IllegalArgumentException("Maximum 50 messages");
                for(int i=0;i<messages.length();i++) {
                    Object entry=messages.get(i);
                    String value=entry instanceof JSONObject?((JSONObject)entry).getString("text"):(String)entry;
                    String title=entry instanceof JSONObject?((JSONObject)entry).getString("title"):"Message "+(i+1);
                    if(value.trim().isEmpty()||value.length()>4096||title.trim().isEmpty()||title.length()>200)throw new IllegalArgumentException("Template name or message length is invalid");
                }
                if(!getPreferences(0).edit().putString("preset_messages",messages.toString()).commit())throw new IOException("Could not save messages");
                publish();
                if(web!=null)web.evaluateJavascript("window.onPresetMessagesSaved(true,'Preset messages saved')",null);
            } catch(Exception error) {
                if(web!=null)web.evaluateJavascript("window.onPresetMessagesSaved(false,"+JSONObject.quote(error.getMessage())+")",null);
            }
        });}
        @JavascriptInterface public void setSettlingSeconds(int seconds){main.post(()->{if(seconds>=1&&seconds<=30)getPreferences(0).edit().putInt("send_settling_seconds",seconds).apply();publish();});}
        @JavascriptInterface public void setMeshCoreAttempts(int direct,int flood) {
            main.post(()->{
                if(direct<1||direct>10||flood<1||flood>10){nodeActionResult(ui("Choose 1–10 attempts for each route type"));return;}
                getPreferences(0).edit().putInt("mc_direct_attempts",direct).putInt("mc_flood_attempts",flood).apply();
                for(RadioSession s:sessions.values())configureAttempts(s);publish();
            });
        }
        @JavascriptInterface public void loadOlder(String key,String peer,int channel,long beforeId) {
            main.post(()->{
                RadioSession s=sessions.get(key);if(s==null||s.ownId.isEmpty()||beforeId<=0)return;
                String request=peer+":"+channel;
                if(!s.historyRequests.add(request))return;
                String identity=s.ownId;int revision=s.historyRevision;
                historyWorker.execute(()->{
                    try {
                        List<ChatStore.Message> rows=chatStore.page(s.meshcore?"mc":"mt",identity,peer,channel,beforeId);
                        main.post(()->{
                            s.historyRequests.remove(request);
                            if(closing||revision!=s.historyRevision||!identity.equals(s.ownId))return;
                            mergeHistory(s,rows);s.loadedOlder.merge(peer.isEmpty()?"c:"+channel:"d:"+peer,rows.size(),Integer::sum);publish();
                            if(pageReady)web.evaluateJavascript("window.onHistoryPage("+JSONObject.quote(key)+","+JSONObject.quote(peer)+","+channel+","+rows.size()+")",null);
                        });
                    } catch(RuntimeException error) {main.post(()->{s.historyRequests.remove(request);nodeActionResult(ui("Could not load older messages"));if(pageReady&&!closing)web.evaluateJavascript("window.onHistoryPage("+JSONObject.quote(key)+","+JSONObject.quote(peer)+","+channel+",-1)",null);});}
                });
            });
        }
        @JavascriptInterface public void copyText(String text) { main.post(() -> MainActivity.this.copyText(text)); }
        @JavascriptInterface public void loadLogItems() {main.post(()->sendLogItems());}
        @JavascriptInterface public void loadContacts() {main.post(()->{contactsLoaded=true;sendContacts();sendContactNodes();sendLogItems();});}
        @JavascriptInterface public void contactsActive(boolean active) {main.post(()->contactsLoaded=active);}
        @JavascriptInterface public void saveContacts(String json) {main.post(()->{
            try{ContactsStore.merge(chatStore,new JSONArray(json),false);sendContacts();publish();sendContactNodes();contactEvent("onContactsSaved",true);}
            catch(Exception e){contactEvent("onContactError",e.getMessage());}
        });}
        @JavascriptInterface public void contactsView(String json) {main.post(()->{
            try{if(json.length()<5000){new JSONObject(json);getPreferences(0).edit().putString("contacts_view",json).apply();}}catch(Exception ignored){}
        });}
        @JavascriptInterface public void pickAndroidContact(String id) {main.post(()->contactActions.pickContact(id));}
        @JavascriptInterface public void pickContactPhoto(String token) {main.post(()->contactActions.pickPhoto(token));}
        @JavascriptInterface public void contactCommunicate(String kind,String value) {main.post(()->contactActions.communicate(kind,value));}
        @JavascriptInterface public void shareContact(String text,String photo) {main.post(()->contactActions.share(text,photo));}
        @JavascriptInterface public void exportContacts(String json) {main.post(()->contactActions.exportContacts(json));}
        @JavascriptInterface public void importContacts() {main.post(()->contactActions.importContacts());}
        @JavascriptInterface public void setGeofenceNodeExcluded(String radio,String node,boolean excluded){main.post(()->MainActivity.this.setGeofenceNodeExcluded(radio,node,excluded));}
        @JavascriptInterface public void deleteGeofenceAlert(String id){main.post(()->{mapData.deleteAlert(id);sendMapData();});}
        @JavascriptInterface public void mapActive(boolean active) {main.post(()->mapActive=active);}
        @JavascriptInterface public void loadMap() {main.post(()->sendMapData());}
        @JavascriptInterface public void loadSatelliteAccount(){main.post(()->sendSatelliteAccount());}
        @JavascriptInterface public void openCopernicusAccount(){main.post(()->openMapHelp("https://dataspace.copernicus.eu/"));}
        @JavascriptInterface public void openCopernicusCredentialsHelp(){main.post(()->openMapHelp("https://documentation.dataspace.copernicus.eu/APIs/SentinelHub/Overview/Authentication.html"));}
        @JavascriptInterface public void logOffSatelliteAccount(){main.post(()->{
            satelliteDownloadCancelled=true;satelliteCredentials.setLoggedOff(true);sendSatelliteAccount();
            nodeActionResult(ui("Logged off Copernicus in this app"));
        });}
        @JavascriptInterface public void useRememberedSatelliteAccount(){main.post(()->{
            if(satelliteCredentials.load()==null){nodeActionResult(ui("No Copernicus credentials are remembered"));return;}
            satelliteCredentials.setLoggedOff(false);sendSatelliteAccount();
        });}
        @JavascriptInterface public void forgetSatelliteAccount(){main.post(()->{
            satelliteDownloadCancelled=true;satelliteCredentials.forget();sendSatelliteAccount();
            nodeActionResult(ui("Copernicus credentials forgotten on this phone"));
        });}
        @JavascriptInterface public void estimateSatellite(String bounds){main.post(()->{
            try{JSONArray b=new JSONArray(bounds);CopernicusMaps.Plan p=CopernicusMaps.plan(b.getDouble(0),b.getDouble(1),b.getDouble(2),b.getDouble(3));
                web.evaluateJavascript("window.onSatelliteEstimate("+p.json()+")",null);
            }catch(Exception error){nodeActionResult(ui("Satellite area: ")+error.getMessage());}
        });}
        @JavascriptInterface public void downloadSatellite(String bounds,String from,String to,String title,String clientId,String clientSecret,boolean remember){main.post(()->{
            if(satelliteDownloadRunning){nodeActionResult(ui("A satellite download is already running"));return;}
            String actualId=clientId.trim(),actualSecret=clientSecret;
            if(actualId.isEmpty()&&actualSecret.isEmpty()){
                SatelliteCredentials.Account saved=satelliteCredentials.loggedOff()?null:satelliteCredentials.load();
                if(saved!=null){actualId=saved.id;actualSecret=saved.secret;}
            }
            if(actualId.isEmpty()||actualSecret.isEmpty()){nodeActionResult(ui("Enter both Copernicus credentials or log in with the remembered account"));return;}
            final String downloadId=actualId,downloadSecret=actualSecret;
            final CopernicusMaps.Plan plan;try{JSONArray b=new JSONArray(bounds);plan=CopernicusMaps.plan(b.getDouble(0),b.getDouble(1),b.getDouble(2),b.getDouble(3));
                if(plan.tiles.size()*300000L>mapPacks.freeSpace())throw new IllegalArgumentException("Not enough free phone space for the estimated satellite download");
            }catch(Exception error){nodeActionResult(ui("Satellite area: ")+error.getMessage());return;}
            satelliteDownloadRunning=true;satelliteDownloadCancelled=false;
            nodeActionResult(ui("Downloading ")+plan.tiles.size()+ui(" Copernicus tiles. Keep the app open."));
            historyWorker.execute(()->{File pack=null;try{
                pack=CopernicusMaps.download(getCacheDir(),plan,from,to,downloadId,downloadSecret,(done,total)->{
                    if(satelliteDownloadCancelled)throw new IllegalStateException("Cancelled by user");
                    if(done==1&&remember)try{satelliteCredentials.remember(downloadId,downloadSecret);main.post(()->sendSatelliteAccount());}
                    catch(Exception error){main.post(()->nodeActionResult(ui("Download continues, but the account could not be remembered")));}
                    if(done==1||done==total||done%25==0)main.post(()->{if(pageReady&&!closing)web.evaluateJavascript("window.onSatelliteProgress("+done+","+total+")",null);});
                });
                mapPacks.installCopernicus(pack,title,plan,from,to);
                main.post(()->{if(!closing){sendMapData();nodeActionResult(ui("Copernicus satellite area installed for offline use"));}});
            }catch(Exception error){main.post(()->{if(!closing)nodeActionResult(ui("Satellite download failed: ")+error.getMessage());});}
            finally{if(pack!=null)pack.delete();main.post(()->satelliteDownloadRunning=false);}});
        });}
        @JavascriptInterface public void cancelSatelliteDownload(){satelliteDownloadCancelled=true;}
        @JavascriptInterface public void fetchMarkPosition(int token){main.post(()->requestMarkLocation(token));}
        @JavascriptInterface public void cancelMarkPosition(int token){main.post(()->{if(markLocationToken==token)clearMarkLocation();});}
        @JavascriptInterface public void saveMapItem(String json){main.post(()->{
            try{mapData.put(new JSONObject(json),false);sendMapData();}
            catch(Exception error){nodeActionResult(ui("Could not save map item: ")+error.getMessage());}
        });}
        @JavascriptInterface public void breakSharedRoute(String json){main.post(()->{
            try{mapData.breakSharedRoute(new JSONObject(json));sendMapData();}catch(Exception e){nodeActionResult(ui("Could not break route: ")+e.getMessage());}
        });}
        @JavascriptInterface public void deleteSharedRoute(String json){main.post(()->{
            try{mapData.deleteSharedRoute(new JSONObject(json));sendMapData();}catch(Exception e){nodeActionResult("Could not delete route: "+e.getMessage());}
        });}
        @JavascriptInterface public void deleteMapItem(String id){main.post(()->{mapData.delete(id);sendMapData();});}
        @JavascriptInterface public void toggleMapItem(String id,boolean enabled){main.post(()->{
            try{JSONArray items=mapData.items();for(int i=0;i<items.length();i++){JSONObject item=items.getJSONObject(i);if(id.equals(item.getString("id"))){item.put("enabled",enabled).put("edited",System.currentTimeMillis());mapData.put(item,false);sendMapData();return;}}}
            catch(Exception error){nodeActionResult(ui("Could not update map item: ")+error.getMessage());}
        });}
        @JavascriptInterface public void importMapPack(String kind,String schema,String title,String sourceName,String captureDate){main.post(()->{
            if(!kind.equals("street")&&!kind.equals("satellite"))return;
            if(mapPackPickerOpen||mapPackImportActive)return;
            pendingMapPackKind=kind;pendingMapPackSchema=schema;pendingMapPackTitle=title;pendingMapPackSource=sourceName;pendingMapPackDate=captureDate;
            mapPackPickerOpen=true;mapPackImportStatus("",false);
            Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            try{startActivityForResult(intent,IMPORT_MAP_PACK);}catch(ActivityNotFoundException error){mapPackPickerOpen=false;clearPendingMapPack();mapPackImportStatus("Android file picker is unavailable.");}
        });}
        @JavascriptInterface public void downloadMapPack(String url,String title,String kind,String schema,String sourceName,String captureDate){main.post(()->{
            if(!url.startsWith("https://")){nodeActionResult(ui("Use an HTTPS map pack address"));return;}
            mapPackImportStatus("Downloading map pack… Keep the app open until it finishes.",true);
            historyWorker.execute(()->{try{JSONObject pack=mapPacks.download(url,title,kind,schema,sourceName,captureDate);main.post(()->mapPackInstalled(pack));}
                catch(Exception error){main.post(()->mapPackImportStatus("Map download failed: "+error.getMessage()));}});
        });}
        @JavascriptInterface public void removeMapPack(String id){main.post(()->{
            try{mapPacks.remove(id);if(id.equals(getPreferences(0).getString("active_map_pack_id","")))getPreferences(0).edit().remove("active_map_pack_id").apply();sendMapData();}
            catch(Exception error){nodeActionResult(ui("Could not remove map pack: ")+error.getMessage());}
        });}
        @JavascriptInterface public void setMapDisplayStyle(String style){main.post(()->{
            if(style.equals("full")||style.equals("dark"))getPreferences(0).edit().putString("map_display_style",style).apply();
        });}
        @JavascriptInterface public void selectMapPack(String id){main.post(()->{
            JSONArray packs=mapPacks.list();for(int i=0;i<packs.length();i++){
                JSONObject pack=packs.optJSONObject(i);
                if(pack!=null&&id.equals(pack.optString("id"))){getPreferences(0).edit().putString("active_map_pack_id",id).apply();return;}
            }
            nodeActionResult(ui("Offline map is no longer installed"));sendMapData();
        });}
        @JavascriptInterface public void mapNodeAction(String key,String id,String action){main.post(()->MainActivity.this.nodeAction(session(key),id,action,""));}
        @JavascriptInterface public void senseMesh(String key,int channel){main.post(()->requestMapSense(key,channel));}
        @JavascriptInterface public void sendMapMark(String id,String key,int channel,String peer,int expiryMinutes){main.post(()->MainActivity.this.sendMapMark(id,key,channel,peer,expiryMinutes));}
        @JavascriptInterface public void sendMapShape(String id,String key,int channel,String peer,int expiryMinutes){main.post(()->MainActivity.this.sendMapShape(id,key,channel,peer,expiryMinutes));}
        @JavascriptInterface public void deleteMapItemEverywhere(String id){main.post(()->MainActivity.this.deleteMapItemEverywhere(id));}
        @JavascriptInterface public void exportMapItem(String id){main.post(()->{
            pendingMapExportId=id;
            Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/geo+json")
                    .putExtra(Intent.EXTRA_TITLE,"SV8TTL-map-item.geojson");startActivityForResult(intent,EXPORT_MAP_ITEM);
        });}
        @JavascriptInterface public void importMapItem(){main.post(()->{
            Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");startActivityForResult(intent,IMPORT_MAP_ITEM);
        });}
        @JavascriptInterface public void saveLogItem(String json) {main.post(()->{
            try {chatStore.putLogItem(new JSONObject(json),false);sendLogItems();}
            catch(Exception error){nodeActionResult(ui("Could not save Log item: ")+error.getMessage());}
        });}
        @JavascriptInterface public void deleteLogItems(String json) {main.post(()->{
            try {chatStore.deleteLogItems(new JSONArray(json));sendLogItems();}
            catch(Exception error){nodeActionResult(ui("Could not delete Log items: ")+error.getMessage());}
        });}
        @JavascriptInterface public int messagePartCount(String text,int limit) {
            try{return MessageChunks.split(text,limit).size();}
            catch(IllegalArgumentException error){return -1;}
        }
        @JavascriptInterface public void messageAction(String key,long id,String action) {
            main.post(() -> MainActivity.this.messageAction(key,id,action));
        }
        @JavascriptInterface public void sendAdvert(String key,String action) {
            main.post(() -> {
                RadioSession s=sessions.get(key);
                if(s==null||!s.connected||!s.meshcore||s.loading) {nodeActionResult(ui("Choose a connected, fully loaded MC device"));return;}
                if(copyBlocks(s))return;
                try {
                    byte[] command=s.protocol.advert(action); long token=s.protocol.lastRequestId(); int generation=s.generation;
                    s.send(command); showAdvertResult(s,action.equals("copy")?"Requesting advert link…":"Sending advert…",false);
                    main.postDelayed(() -> {if(s.generation==generation&&s.protocol.requestPending(token)) {
                        s.protocol.expireRequest(token);showAdvertResult(s,"No response from radio to the advert request",false);
                    }},15000);
                } catch(IllegalArgumentException error) {nodeActionResult(error.getMessage());}
            });
        }
        @JavascriptInterface public void setTextSize(String kind,int step) {
            main.post(() -> {
                if(!kind.equals("composer")&&!kind.equals("side_mc")&&!kind.equals("side_mt")) return;
                getPreferences(0).edit().putInt(kind+"_font_step",Math.max(0,Math.min(6,step))).apply(); publish();
            });
        }
        @JavascriptInterface public void closeApp() { main.post(() -> leaveCopy(null,"Close app",MainActivity.this::finishAndRemoveTask)); }
        @JavascriptInterface public void exportChannelCsv(String key, int channel) {
            main.post(() -> MainActivity.this.exportChannelCsv(key, channel));
        }
        @JavascriptInterface public void getBackupChannels(String key) {
            main.post(() -> {
                RadioSession s = sessions.get(key);
                if (!pageReady) return;
                JSONArray channels = new JSONArray();
                try {
                    if (s != null && s.connected) for (Map.Entry<Integer,String> c : s.channelNames.entrySet())
                        channels.put(new JSONObject().put("index",c.getKey()).put("name",c.getValue()));
                    web.evaluateJavascript("window.onBackupChannels("+JSONObject.quote(key)+","+channels+")", null);
                } catch (JSONException e) { nodeActionResult(ui("Could not load channel names")); }
            });
        }
        @JavascriptInterface public void connectBle(String id) {
            main.post(() -> { RadioSession s=newConnectionSession(id); if (s != null) MainActivity.this.connectBle(s); });
        }
        @JavascriptInterface public void connectUsb(String id) {
            main.post(() -> { RadioSession s=newConnectionSession(id); if (s != null) MainActivity.this.connectUsb(s); });
        }
        @JavascriptInterface public void connectTcp(String id) {
            main.post(() -> { RadioSession s=newConnectionSession(id); if(s!=null) showTcpConnection(s); });
        }
        @JavascriptInterface public void disconnect(String id) {
            main.post(() -> { RadioSession s = session(id); if (s != null) leaveCopy(s,"Disconnect",()->MainActivity.this.disconnect(s)); });
        }
        @JavascriptInterface public void stopScanning(String id) {
            main.post(() -> { RadioSession s = session(id); if (s != null) MainActivity.this.stopScanning(s, "Scan stopped"); });
        }
        @JavascriptInterface public void sendMessage(String id, int channel, String text) {
            main.post(() -> MainActivity.this.sendMessage(session(id), channel, text));
        }
        @JavascriptInterface public void nodeAction(String radio, String id, String action, String text) {
            main.post(() -> MainActivity.this.nodeAction(session(radio), id, action, text));
        }
        @JavascriptInterface public void roomLogin(String radio,String id,String password,boolean remember,boolean auto){
            main.post(()->{
                RadioSession s=session(radio);if(s==null)return;
                // null means "use the password saved on this phone".
                String value=password!=null?password:getPreferences(0).getString(roomPref("room_password:",s,id),"");
                MainActivity.this.roomLogin(s,id,value,remember,auto);
            });
        }
        @JavascriptInterface public void copyRadioChannels(String radio,String id){main.post(()->chooseChannelCopyTarget(radio,id));}
        @JavascriptInterface public void favoriteOwnRadio(String key){main.post(()->{RadioSession s=session(key);if(s==null)return;
            String pref="own_favorite:"+s.ownId;getPreferences(0).edit().putBoolean(pref,!getPreferences(0).getBoolean(pref,false)).apply();publish();});}
        @JavascriptInterface public void getLoRaProfiles(){main.post(()->sendLoRaProfiles());}
        @JavascriptInterface public void copyRadio(){main.post(()->openRadioCopy(false));}
        @JavascriptInterface public void transferRadioContacts(){main.post(()->openRadioCopy(true));}
        @JavascriptInterface public void importContactNode(){main.post(()->nodeContacts().openImport());}
        @JavascriptInterface public void radioConnectivity(){main.post(()->chooseConnectivityRadio());}
        @JavascriptInterface public void saveLoRaProfile(String radio,String device,String name){main.post(()->startLoRaProfile(radio,device,name,"",false));}
        @JavascriptInterface public void loadLoRaProfile(String id,boolean check){main.post(()->confirmLoRaProfile(id,check));}
        @JavascriptInterface public void deleteLoRaProfile(String id){main.post(()->{
            try{JSONArray kept=new JSONArray(),all=loraProfiles();for(int i=0;i<all.length();i++)if(!all.getJSONObject(i).getString("id").equals(id))kept.put(all.get(i));
                if(!getPreferences(0).edit().putString("lora_profiles_v1",kept.toString()).commit())throw new IllegalArgumentException("Could not delete profile.");sendLoRaProfiles();
            }catch(Exception error){nodeActionResult(error.getMessage());}
        });}
        @JavascriptInterface public void getNodeManagement(String radio,String id){main.post(()->sendNodeManagement(radio,id,""));}
        @JavascriptInterface public void getIgnoredNodes(){main.post(()->sendIgnoredNodes(""));}
        @JavascriptInterface public void setNodeIgnored(String device,String id,boolean ignored){main.post(()->setNodeIgnoredOnRadio(managedRadio("mt",device),id,ignored));}
        @JavascriptInterface public String generateChannelKey(boolean meshcore){
            byte[] key=new byte[meshcore?16:32];new java.security.SecureRandom().nextBytes(key);
            if(!meshcore)return java.util.Base64.getEncoder().encodeToString(key);
            StringBuilder result=new StringBuilder();for(byte b:key)result.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return result.toString();
        }
        @JavascriptInterface public void removeRadioChannel(String radio,String id,int index,String expectedName){main.post(()->{
            RadioSession s=managedRadio(radio,id);
            if(copyBlocks(s)){sendNodeManagement(radio,id,"");return;}
            try{
                if(new JSONObject(getPreferences(0).getString("member_config","{}")).optBoolean("enabled"))throw new IllegalArgumentException("Node management is unavailable in member mode");
                if(s==null||!s.connected||s.loading||s.protocol==null)throw new IllegalArgumentException("Connect this radio and wait for its channels");
                if((s.protocol.connectivityAdmin().blocked()||s.protocol.loraAdmin().blocked()))throw new IllegalArgumentException("Wait for the settings operation, or reconnect to check it.");
                byte[] frame=s.protocol.channelAdmin().remove(index,expectedName);
                s.channelSetupMessage="Removing channel… waiting for radio verification.";s.send(frame);sendNodeManagement(radio,id,"");
            }catch(IllegalArgumentException|JSONException error){sendNodeManagement(radio,id,error.getMessage());}
        });}
        @JavascriptInterface public void addRadioChannel(String radio,String id,String name,String mode,String secret){
            main.post(()->{
                RadioSession s=managedRadio(radio,id);
                if(copyBlocks(s)){sendNodeManagement(radio,id,"");return;}
                try {
                    if(new JSONObject(getPreferences(0).getString("member_config","{}")).optBoolean("enabled"))throw new IllegalArgumentException("Node management is unavailable in member mode");
                    if(s==null||!s.connected||s.loading||s.protocol==null)throw new IllegalArgumentException("Connect this radio and wait for its channels to finish loading");
                    byte[] frame=s.protocol.addChannel(name.trim(),mode,secret.trim());
                    s.channelSetupMessage="Adding channel… waiting for radio verification.";s.send(frame);
                    sendNodeManagement(radio,id,"");
                }catch(IllegalArgumentException|JSONException error){if(s!=null)s.channelSetupMessage=error.getMessage();sendNodeManagement(radio,id,error.getMessage());}
            });
        }
        @JavascriptInterface public void forgetNode(String key,String id,String name) {
            main.post(()->flushRadioStorage(()->{
                if(closing)return;
                RadioSession source=session(key);
                if(source==null||id==null||id.isEmpty())return;
                String radio=source.meshcore?"mc":"mt";
                for(RadioSession s:sessions.values())if(s.meshcore==source.meshcore&&id.equals(s.ownId)){
                    nodeActionResult(ui("Cannot forget your own connected device here"));return;
                }
                String senderName="";
                if(source.meshcore){
                    NodeEntry entry=source.knownNodes.get(id);
                    senderName=id.startsWith("heard-name:")?id.substring(11):entry==null?"":entry.name;
                    for(RadioSession s:sessions.values())if(s.meshcore)for(NodeEntry n:s.knownNodes.values())
                        if(!n.id.equals(id)&&n.name.equals(senderName)){senderName="";break;}
                }
                try {
                    chatStore.forgetNode(radio,id,senderName);
                    ContactsStore.forgetNode(chatStore,radio,id);
                    if(nodeCopies!=null)nodeCopies.forget(radio,id);
                    SharedPreferences.Editor editor=getPreferences(0).edit().remove("node_name_"+radio+":"+id);
                    if(!senderName.isEmpty())editor.remove("node_name_"+radio+":heard-name:"+senderName);
                    for(String setting:getPreferences(0).getAll().keySet())
                        if((setting.startsWith("contact_name:"+radio+":")||setting.startsWith(radio+":")
                            ||setting.startsWith("radio_favorite:"+radio+":")||setting.startsWith("favorite_pending:"+radio+":")
                            ||setting.startsWith("favorite_intent:"+radio+":")||setting.startsWith("favorite_seen:"+radio+":")
                            ||setting.startsWith("favorite_migrated:"+radio+":"))&&setting.endsWith(":"+id))editor.remove(setting);
                    editor.apply();
                    for(RadioSession s:sessions.values())if(s.meshcore==source.meshcore){
                        s.knownNodes.remove(id);
                        s.radioFavorites.remove(id);
                        if(s.protocol!=null)s.protocol.forgetNode(id);
                        if(id.equals(s.traceTarget)){s.lastTrace=null;s.pendingTrace=0;s.traceTarget="";}
                        s.pendingMtTraces.entrySet().removeIf(pending->{if(!id.equals(pending.getValue()))return false;if(s.protocol!=null)s.protocol.expireRequest(pending.getKey());return true;});
                        if(id.equals(s.signalTarget)){s.pendingSignal=0;s.signalTarget="";s.signalStatus="";}
                        s.readThrough.remove("d:"+id);
                        loadSessionHistory(s);
                    }
                    publish();sendMapData();sendContacts();nodeActionResult(ui("Node forgotten on this phone"));
                }catch(Exception error){nodeActionResult(ui("Could not forget node: ")+error.getMessage());}
            }));
        }
        @JavascriptInterface public void setNodeName(String radio,String id,String name) {
            main.post(()->{
                if((!"mc".equals(radio)&&!"mt".equals(radio))||id==null||id.isEmpty()||name==null)return;
                String value=name.trim();
                if(value.length()>80){nodeActionResult(ui("Use up to 80 characters for the name"));return;}
                String key="node_name_"+radio+":"+id;
                SharedPreferences.Editor editor=getPreferences(0).edit();
                if(value.isEmpty())editor.remove(key);else editor.putString(key,value);
                if(!editor.commit()){nodeActionResult(ui("Could not save node name"));return;}
                publish();
            });
        }
        @JavascriptInterface public void connectKnown(String radio, String id) {
            main.post(() -> MainActivity.this.connectKnown(radio,id));
        }
        @JavascriptInterface public void exportDebugLog() {
            main.post(()->{
                debug("Debug log export requested");
                startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("text/plain").putExtra(Intent.EXTRA_TITLE,"SV8TTL-LoRa-Dash-debug-"+System.currentTimeMillis()+".txt"),EXPORT_DEBUG_LOG);
            });
        }
        @JavascriptInterface public void disconnectAll() {
            main.post(()->leaveCopy(null,"Disconnect",()->{
                connectingAvailable=false;availableRun++;availableUsb.clear();availableBle.clear();availableTcp.clear();
                pendingKnownConnections.clear();
                pendingBleActions.clear();
                if(scanningSession!=null)MainActivity.this.stopScanning(scanningSession,"Scan cancelled");
                awaitingUsb=null;awaitingUsbSession=null;
                for(RadioSession s:new ArrayList<>(sessions.values())) if(s.connected||s.loading||s.scanning) MainActivity.this.disconnect(s);
                publish();
            }));
        }
        @JavascriptInterface public void disconnectKnown(String radio,String id) {
            main.post(() -> leaveCopy(connectedSession(radio,id),"Disconnect",() -> {
                pendingKnownConnections.remove(radio+":"+id);
                pendingBleActions.remove("known:"+radio+":"+id);
                for(RadioSession s:new ArrayList<>(sessions.values())) if(s.matches(radio,id) && (s.connected||s.loading||s.scanning)) {
                    pendingBleActions.remove("device:"+s.key);
                    if(awaitingUsbSession==s){awaitingUsb=null;awaitingUsbSession=null;}
                    MainActivity.this.disconnect(s);
                }
                publish();
            }));
        }
        @JavascriptInterface public void viewSaved(String radio, String id) {
            main.post(() -> MainActivity.this.viewSaved(radio,id));
        }
        @JavascriptInterface public void messageSearchSenders(String radio,String id,String peer,int channel,String scope){
            messageSearchWorker.execute(()->{try{
                if(!validSearchScope(radio,id,peer,channel))return;
                JSONArray choices=new JSONArray();for(ChatStore.SearchSenders sender:chatStore.searchSenders(radio,id,peer,channel))
                    choices.put(new JSONObject().put("key",sender.key()).put("name",sender.own?"Me":sender.sender)
                            .put("displayName",sender.own?"Me":storedContactName(radio,id,sender.sender)).put("count",sender.count));
                main.post(()->{if(pageReady&&!closing)web.evaluateJavascript("window.onMessageSearchSenders("+JSONObject.quote(scope)+","+choices+")",null);});
            }catch(Exception error){debug("Could not list message senders");}});
        }
        @JavascriptInterface public void searchStoredMessages(String radio,String id,String peer,int channel,String query,String senderKeys,long beforeTime,long beforeId,String scope,int request){
            messageSearchWorker.execute(()->{try{
                if(!validSearchScope(radio,id,peer,channel))return;
                if(query.length()>200)throw new IllegalArgumentException("Search is too long");
                JSONArray chosen=new JSONArray(senderKeys);if(chosen.length()>1000)throw new IllegalArgumentException("Too many senders");
                java.util.Set<String> keys=new java.util.HashSet<>();for(int i=0;i<chosen.length();i++)keys.add(chosen.getString(i));
                ChatStore.SearchPage page=chatStore.searchMessages(radio,id,peer,channel,query,keys,beforeTime,beforeId);
                JSONArray messages=new JSONArray();for(ChatStore.Message m:page.messages){ChatStore.SearchIdentity identity=ChatStore.searchIdentity(m.radio,m.own,m.sender,m.text);
                    messages.put(new JSONObject()
                        .put("id",m.id).put("sender",m.sender).put("text",m.text).put("time",displayTime(m.receivedAt))
                        .put("receivedAt",m.receivedAt).put("own",m.own).put("delivery",m.delivery).put("peer",m.peer)
                        .put("channel",m.channel).put("hops",m.hops).put("via",m.via).put("packetId",m.packetId).put("replyId",m.replyId)
                        .put("senderName",m.own?"Me":storedContactName(radio,id,identity.sender))
                        .put("displaySender",m.own?"Me":storedContactName(radio,id,identity.sender)).put("displayText",identity.body));}
                long cursorTime=page.messages.isEmpty()?0:page.messages.get(page.messages.size()-1).receivedAt;
                long cursorId=page.messages.isEmpty()?0:page.messages.get(page.messages.size()-1).id;
                JSONObject result=new JSONObject().put("scope",scope).put("request",request).put("messages",messages)
                        .put("more",page.more).put("beforeTime",cursorTime).put("beforeId",cursorId);
                main.post(()->{if(pageReady&&!closing)web.evaluateJavascript("window.onMessageSearchPage("+result+")",null);});
            }catch(Exception error){main.post(()->{if(pageReady&&!closing)web.evaluateJavascript("window.onMessageSearchError("+JSONObject.quote(scope)+","+request+","+JSONObject.quote(error.getMessage()==null?"Search failed":error.getMessage())+")",null);});}});
        }
        @JavascriptInterface public void removeKnown(String radio, String id) {
            main.post(() -> MainActivity.this.removeKnown(radio,id));
        }
        @JavascriptInterface public void eraseOlder(String radio, String id, int days) {
            main.post(() -> MainActivity.this.eraseOlder(radio,id,days));
        }
        @JavascriptInterface public void exportNode(String radio, String id, String format) {
            main.post(() -> MainActivity.this.exportNode(radio,id,format));
        }
        @JavascriptInterface public void importNode() {
            main.post(MainActivity.this::importNode);
        }
        @JavascriptInterface public void chooseNodeExport() {main.post(MainActivity.this::chooseNodeExport);}
        @JavascriptInterface public void destinationSets() {main.post(MainActivity.this::showDestinationSets);}
        @JavascriptInterface public void exportAppBackup() {
            main.post(MainActivity.this::exportAppBackup);
        }
        @JavascriptInterface public void importAppBackup() {
            main.post(MainActivity.this::importAppBackup);
        }
        @JavascriptInterface public void markRead(String radio) {
            main.post(() -> { RadioSession s=session(radio); if(s!=null){s.unread=false;publish();} });
        }
        @JavascriptInterface public void markDirectRead(String radio,String peer,long through) {
            main.post(() -> MainActivity.this.markDirectRead(radio,peer,through));
        }
        @JavascriptInterface public void markChannelRead(String radio,int channel,long through) {
            main.post(() -> MainActivity.this.markChannelRead(radio,channel,through));
        }
        @JavascriptInterface public void clearDirect(String radio,String peer) {
            main.post(() -> MainActivity.this.clearDirect(radio,peer));
        }
        @JavascriptInterface public void eraseDirectOlder(String radio,String peer,int days) {
            main.post(() -> MainActivity.this.eraseDirectOlder(radio,peer,days));
        }
        @JavascriptInterface public void exportDirectCsv(String radio,String peer) {
            main.post(() -> MainActivity.this.exportDirectCsv(radio,peer));
        }
        @JavascriptInterface public void setNewNodeAlerts(boolean enabled) {
            main.post(()->{
                getPreferences(0).edit().putBoolean("new_node_alerts",enabled).apply();
                if(enabled && Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED && !notificationPermissionPending){
                    notificationPermissionPending=true;
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},INITIAL_NOTIFICATION_PERMISSION);
                }
                publish();
            });
        }
        /** minutes 0 = muted until unmuted. */
        @JavascriptInterface public void setTacticalMute(String radio,String device,int channel,String label,int minutes){main.post(()->{
            if(!(radio.equals("mc")||radio.equals("mt"))||device.isEmpty()||channel<0||channel>255||minutes<0||minutes>525600)return;
            try{JSONObject rules=tacticalMutes(),now=new JSONObject();long time=System.currentTimeMillis();
                // Drop finished timed mutes while saving.
                for(java.util.Iterator<String> it=rules.keys();it.hasNext();){String k=it.next();JSONObject r=rules.optJSONObject(k);if(r!=null&&(r.optLong("until",0)==-1||r.optLong("until",0)>time))now.put(k,r);}
                now.put(radio+":"+device+":"+channel,new JSONObject().put("label",label.length()>120?label.substring(0,120):label).put("until",minutes==0?-1:time+minutes*60000L));
                getPreferences(0).edit().putString("tactical_mutes",now.toString()).apply();publish();
            }catch(JSONException error){nodeActionResult(ui("Could not mute the channel"));}
        });}
        @JavascriptInterface public void clearTacticalMute(String key){main.post(()->{
            JSONObject rules=tacticalMutes();rules.remove(key);getPreferences(0).edit().putString("tactical_mutes",rules.toString()).apply();publish();
        });}
        /** Deletes several map items on this phone only (Tactical mode clean-up). */
        @JavascriptInterface public void deleteMapItems(String ids){main.post(()->{
            try{JSONArray list=new JSONArray(ids);for(int i=0;i<list.length()&&i<5000;i++)mapData.delete(list.getString(i));sendMapData();}
            catch(JSONException error){debug("Invalid map item list");}
        });}
        /** Tactical screen night colours (red), kept in app settings because the WebView has no web storage. */
        @JavascriptInterface public void setTacticalNight(boolean on) {
            main.post(() -> {getPreferences(0).edit().putBoolean("tactical_night",on).apply();publish();});
        }
        /** Tactical screen shared-location lines: off shows only each person's latest point. */
        @JavascriptInterface public void setTacticalTracks(boolean on) {
            main.post(() -> {getPreferences(0).edit().putBoolean("tactical_tracks",on).apply();publish();});
        }
        /** Language of MECP code texts in chat and on the map: "" follows the app language. */
        @JavascriptInterface public void setMecpLanguage(String language) {
            String value=language==null?"":language.trim();
            if(!value.isEmpty()&&!value.matches("[a-z]{2,3}(-[a-z0-9]{2,4})?"))return;
            main.post(() -> {getPreferences(0).edit().putString("mecp_language",value).apply();publish();});
        }
        @JavascriptInterface public void setTacticalMode(boolean enabled) {
            main.post(() -> {getPreferences(0).edit().putBoolean("tactical_mode",enabled).apply();publish();sendMapData();});
        }
        @JavascriptInterface public void setBluetoothEnableChoice(String choice) {
            main.post(() -> {setBluetoothEnableChoiceValue(choice);publish();});
        }
        @JavascriptInterface public void setBackgroundMessageNotifications(boolean enabled) {
            main.post(() -> {
                getPreferences(0).edit().putBoolean("background_message_notifications",enabled).apply();
                if(!enabled)MessageNotifications.cancel(MainActivity.this);
                else {
                    MessageNotifications.createChannel(MainActivity.this);
                    if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED&&!notificationPermissionPending){
                        notificationPermissionPending=true;
                        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},MESSAGE_NOTIFICATION_PERMISSION);
                    }
                }
                publish();
            });
        }
        @JavascriptInterface public void openMessageNotificationSettings() {
            main.post(() -> {
                MessageNotifications.createChannel(MainActivity.this);
                Intent intent=new Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName())
                        .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID,MessageNotifications.CHANNEL);
                try {startActivity(intent);}catch(ActivityNotFoundException unavailable){nodeActionResult(ui("Android notification settings unavailable"));}
            });
        }
        @JavascriptInterface public void setAudioEnabled(boolean enabled) {
            main.post(() -> {
                getPreferences(0).edit().putBoolean("message_audio",enabled).apply();
                publish();
            });
        }
        @JavascriptInterface public void setGeofenceAudioEnabled(boolean enabled) {
            main.post(()->{getPreferences(0).edit().putBoolean("geofence_audio",enabled).apply();publish();});
        }
        @JavascriptInterface public void setDisconnectAudioEnabled(boolean enabled) {
            main.post(()->{getPreferences(0).edit().putBoolean("disconnect_audio",enabled).apply();debug("Disconnect audio enabled="+enabled);publish();});
        }
        @JavascriptInterface public void diagnostic(String category,String detail) {
            if(category==null||detail==null)return;
            if(!category.matches("ui|js-error|js-rejection"))return;
            debug("Web "+category+" "+detail.replaceAll("[^a-zA-Z0-9_:. /-]","?").substring(0,Math.min(detail.length(),160)));
        }
        @JavascriptInterface public void pickSound(String kind) {
            main.post(() -> MainActivity.this.pickSound(kind));
        }
        @JavascriptInterface public void setSoundMode(String mode) {
            main.post(() -> { if("shared".equals(mode)||"separate".equals(mode))
                getPreferences(0).edit().putString("sound_mode",mode).apply(); publish(); });
        }
        @JavascriptInterface public void setSoundRepeats(String kind,int count) {
            main.post(() -> { if(validSoundKind(kind) && count>=1 && count<=3)
                getPreferences(0).edit().putInt("sound_repeats_"+kind,count).apply(); publish(); });
        }
        @JavascriptInterface public void setChatFontStep(int step) {
            main.post(() -> {
                getPreferences(0).edit().putInt("chat_font_step",Math.max(0,Math.min(6,step))).apply();
                publish();
            });
        }
        @JavascriptInterface public void finishComposing() {
            main.post(()->{if(web!=null){((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(web.getWindowToken(),0);}});
        }
        @JavascriptInterface public void react(String key,long messageId,String number) {
            main.post(()->sendReaction(key,messageId,number));
        }
        @JavascriptInterface public void sendChannelReply(String key,int channel,String text,long replyId) {
            main.post(()->MainActivity.this.sendMessage(session(key),channel,text,replyId));
        }
        @JavascriptInterface public void about() {
            main.post(()->{
                try {
                    StringBuilder notices=new StringBuilder();
                    for(String file:getAssets().list("licenses")) {
                        try(java.io.InputStream input=getAssets().open("licenses/"+file)) { notices.append(file).append("\n\n").append(readNotice(input)).append("\n\n"); }
                    }
                    String version=getPackageManager().getPackageInfo(getPackageName(),0).versionName;
                    web.evaluateJavascript("window.onAbout("+JSONObject.quote(version)+","+JSONObject.quote(notices.toString())+")",null);
                } catch(Exception error) {nodeActionResult(ui("Could not load app notices"));}
            });
        }
        @JavascriptInterface public void checkMecpCodes() {main.post(()->checkMecpPacks(true));}
        @JavascriptInterface public void checkForUpdates() {main.post(()->{offerStartupUpdate=false;MainActivity.this.checkForUpdates();});}
        @JavascriptInterface public void downloadUpdate() {main.post(MainActivity.this::downloadUpdate);}
        @JavascriptInterface public void selectChatDevice(String side,String radio,String key) {
            main.post(()->{
                if(!side.equals("left")&&!side.equals("right"))return;
                RadioSession target;
                if(key.isEmpty()) target=new RadioSession("No device",false);
                else {
                    target=sessions.get(key);
                    if(key.startsWith("saved:")) {
                        String id=key.substring(6);
                        ChatStore.KnownRadio known=chatStore.getRadio(radio,id);if(known==null)return;
                        for(RadioSession candidate:sessions.values())if(candidate.ownId.equals(id)&&radio.equals(candidate.meshcore?"mc":"mt")){target=candidate;if(candidate.connected)break;}
                        if(target==null){target=new RadioSession(known.name,radio.equals("mc"));target.ownId=id;target.ownName=known.name;sessions.put(target.key,target);loadSessionHistory(target);}
                    }
                    if(target==null||!radio.equals(target.meshcore?"mc":"mt"))return;
                }
                if(side.equals("left")){chatLeft=target;chatLeftChosen=true;}else{chatRight=target;chatRightChosen=true;}
                publish();
            });
        }
        @JavascriptInterface public void deleteConversation(String key,String peer) {
            main.post(()->{
                RadioSession s=session(key);if(s==null||s.ownId.isEmpty()||peer==null)return;
                String radio=s.meshcore?"mc":"mt";
                List<ChatEntry> entries=s.directs.get(peer);
                if(entries!=null)for(ChatEntry entry:new ArrayList<>(entries)){
                    for(Map.Entry<Long,ChatEntry> tracked:s.trackedMessages.entrySet())if(tracked.getValue().id==entry.id&&s.protocol!=null)s.protocol.expireRequest(tracked.getKey());
                    s.trackedMessages.values().removeIf(tracked->tracked.id==entry.id);
                }
                chatStore.clearDirect(s.meshcore?"mc":"mt",s.ownId,peer);
                for(RadioSession other:sessions.values())if(other.meshcore==s.meshcore&&other.ownId.equals(s.ownId))loadSessionHistory(other);
                publish();
            });
        }
        @JavascriptInterface public void selectDevice(String radio,String key) {
            main.post(() -> {
                RadioSession s=sessions.get(key);
                if(key.startsWith("saved:")) {
                    String id=key.substring(6);ChatStore.KnownRadio known=chatStore.getRadio(radio,id);if(known==null)return;
                    for(RadioSession candidate:sessions.values()) if(candidate.ownId.equals(id)&&radio.equals(candidate.meshcore?"mc":"mt")) {s=candidate;if(candidate.connected)break;}
                    if(s==null) {s=new RadioSession(known.name,radio.equals("mc"));s.ownId=id;s.ownName=known.name;sessions.put(s.key,s);loadSessionHistory(s);}
                }
                if(s==null || !radio.equals(s.meshcore?"mc":"mt")) return;
                if(s.meshcore) selectedMc=s; else selectedMt=s;
                getPreferences(0).edit().putString("nodes_selected_"+radio,s.ownId).apply();
                publish();
            });
        }
        @JavascriptInterface public void refresh() { main.post(MainActivity.this::publish); }
    }

    private RadioSession session(String id) {
        if ("left".equals(id)) return chatLeft;
        if ("right".equals(id)) return chatRight;
        if ("mt".equals(id)) return selectedMt;
        if ("mc".equals(id)) return selectedMc;
        return sessions.get(id);
    }
    private JSONArray loraProfiles() throws JSONException {return new JSONArray(getPreferences(0).getString("lora_profiles_v1","[]"));}
    private JSONObject loraProfile(String id) throws JSONException {
        JSONArray all=loraProfiles();for(int i=0;i<all.length();i++)if(all.getJSONObject(i).getString("id").equals(id))return all.getJSONObject(i);
        throw new IllegalArgumentException("Saved settings profile no longer exists.");
    }
    private void checkConnectivityAccess(RadioSession session){
        try{if(new JSONObject(getPreferences(0).getString("member_config","{}")).optBoolean("enabled"))throw new IllegalArgumentException("Radio settings are unavailable in member mode.");}
        catch(JSONException error){throw new IllegalArgumentException("Could not check member settings.");}
        if(session==null||!session.connected||session.loading||session.protocol==null||session.ownId.isEmpty())throw new IllegalArgumentException("Connect this radio and wait for loading to finish.");
        if(copying(session))throw new IllegalArgumentException("Copy Radio is using this radio now. Try again when the copy has finished.");
        // pendingPaths is not a command: it keeps routes of received messages, sometimes for good.
        if(!session.pendingSends.isEmpty()||!session.outgoingWrites.isEmpty())throw new IllegalArgumentException("A message is still being sent.");
        if(session.pendingTrace!=0)throw new IllegalArgumentException("A traceroute is still waiting for its reply.");
        if(session.pendingSignal!=0||!session.nodeReplyTimers.isEmpty())throw new IllegalArgumentException("A request to a node is still waiting for its reply.");
    }
    private void chooseConnectivityRadio(){
        List<RadioSession> radios=new ArrayList<>();List<String> labels=new ArrayList<>();
        for(RadioSession s:sessions.values())if(s.connected&&!s.loading&&!s.ownId.isEmpty()){
            radios.add(s);labels.add((s.ownName.isEmpty()?s.name:s.ownName)+" · "+(s.meshcore?"MC":"MT")+" · "+s.ownId);
        }
        if(radios.isEmpty()){nodeActionResult(ui("Connect this radio and wait for loading to finish."));return;}
        new AlertDialog.Builder(this).setTitle(ui("Radio Wi-Fi / Bluetooth")).setItems(labels.toArray(new String[0]),(dialog,which)->startConnectivity(radios.get(which),null))
            .setNegativeButton(ui("Cancel"),null).show();
    }
    private void startConnectivity(RadioSession session,ConnectivityAdmin.Change change){
        try{
            checkConnectivityAccess(session);
            byte[] frame=session.protocol.connectivitySettings(session.ble!=null,change);
            session.connectivityReadRequested=change==null;
            if(session.connectivityProgress!=null)session.connectivityProgress.dismiss();
            session.connectivityProgress=new AlertDialog.Builder(this).setTitle(ui("Radio Wi-Fi / Bluetooth"))
                .setMessage(ui(change==null?"Reading connectivity settings…":"Applying connectivity settings. The radio may reboot or disconnect. Reconnect and read settings to verify."))
                .setPositiveButton(ui("Close"),null).show();
            session.send(frame);
        }catch(IllegalArgumentException error){new AlertDialog.Builder(this).setTitle(ui("Radio Wi-Fi / Bluetooth")).setMessage(ui(error.getMessage())).setPositiveButton(ui("OK"),null).show();}
    }
    private void showConnectivityEditor(RadioSession session,ConnectivityAdmin.State state,String message){
        final int generation=session.generation;
        LinearLayout form=vertical();form.setPadding(dp(20),dp(8),dp(20),dp(8));
        TextView info=new TextView(this);info.setText(ui(message)+"\n\n"+ui("Wi-Fi configured:")+" "+ui(state.wifiEnabled?"On":"Off")+"\n"+ui("Bluetooth available:")+" "+ui(state.bleSupported?"Yes":"Not confirmed"));form.addView(info);
        android.widget.RadioGroup modes=new android.widget.RadioGroup(this);form.addView(modes);
        android.widget.RadioButton wifi=new android.widget.RadioButton(this);wifi.setId(View.generateViewId());wifi.setText(ui("Use Wi-Fi"));wifi.setEnabled(state.wifiSupported);modes.addView(wifi);
        android.widget.RadioButton ble=new android.widget.RadioButton(this);ble.setId(View.generateViewId());ble.setText(ui("Use Bluetooth"));ble.setEnabled(state.bleSupported&&(!session.meshcore||state.wifiSupported));modes.addView(ble);
        modes.check(state.wifiEnabled&&state.wifiSupported?wifi.getId():ble.isEnabled()?ble.getId():wifi.getId());
        TextView ssidLabel=new TextView(this);ssidLabel.setText(ui("Wi-Fi name (SSID)"));form.addView(ssidLabel);
        EditText ssid=new EditText(this);ssid.setSingleLine(true);ssid.setText(state.ssid);ssid.setSaveEnabled(false);form.addView(ssid);
        android.widget.CheckBox keep=new android.widget.CheckBox(this);keep.setText(ui("Keep the radio's saved password"));keep.setChecked(!state.ssid.isEmpty());form.addView(keep);
        TextView passwordLabel=new TextView(this);passwordLabel.setText(ui("New password (empty for an open network)"));form.addView(passwordLabel);
        EditText password=new EditText(this);password.setSingleLine(true);password.setSaveEnabled(false);
        password.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);form.addView(password);
        TextView help=new TextView(this);help.setText(ui(session.meshcore?
            "On supported MeshCore firmware, Bluetooth remains available. Use Bluetooth turns Wi-Fi off after reboot.":
            "Use Wi-Fi disables radio Bluetooth. Use Bluetooth disables radio Wi-Fi and Ethernet. The radio may reboot; the current connection may end."));form.addView(help);
        Runnable enabled=()->{boolean selected=wifi.isChecked();ssid.setEnabled(selected);keep.setEnabled(selected);password.setEnabled(selected&&!keep.isChecked());};
        modes.setOnCheckedChangeListener((group,id)->enabled.run());keep.setOnCheckedChangeListener((button,checked)->enabled.run());enabled.run();
        ScrollView scroll=new ScrollView(this);scroll.addView(form);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle((session.ownName.isEmpty()?session.name:session.ownName)+" · "+ui("Radio Wi-Fi / Bluetooth"))
            .setView(scroll).setNegativeButton(ui("Cancel"),null).setPositiveButton(ui("Apply and reconnect"),null).create();
        dialog.setOnDismissListener(ignored->password.setText(""));
        dialog.setOnShowListener(ignored->{
            dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view->{
                try{
                    if(session.generation!=generation)throw new IllegalArgumentException("Connection changed. Read settings again.");
                    checkConnectivityAccess(session);
                    ConnectivityAdmin.Change change=new ConnectivityAdmin.Change(wifi.isChecked(),ssid.getText().toString(),password.getText().toString(),!keep.isChecked());
                    String target=change.wifi?ui("Use Wi-Fi")+" · "+change.ssid:ui("Use Bluetooth");
                    new AlertDialog.Builder(this).setTitle(ui("Apply connectivity change?"))
                        .setMessage(session.ownName+"\n"+target+"\n\n"+help.getText()+"\n\n"+ui("Make sure you can reach this radio over the new connection or a supported USB connection. The app will not automatically resend interrupted messages.")
                            +(change.wifi&&change.replacePassword&&change.password.isEmpty()?"\n\n"+ui("This selects an open Wi-Fi network without a password."):""))
                        .setNegativeButton(ui("Cancel"),null).setPositiveButton(ui("Apply and reconnect"),(confirm,which)->{
                            if(session.generation!=generation){nodeActionResult(ui("Connection changed. Read settings again."));return;}
                            dialog.dismiss();startConnectivity(session,change);
                        }).show();
                }catch(IllegalArgumentException error){ssid.setError(ui(error.getMessage()));}
            });
        });dialog.show();
    }
    private void sendLoRaProfiles(){
        if(!pageReady||closing)return;
        try{
            JSONArray radios=new JSONArray(),profiles=new JSONArray();
            for(RadioSession s:sessions.values())if(s.connected&&!s.ownId.isEmpty())radios.put(new JSONObject()
                .put("radio",s.meshcore?"mc":"mt").put("device",s.ownId).put("name",s.ownName)
                .put("ready",!s.loading&&s.protocol!=null&&!(s.protocol.connectivityAdmin().blocked()||s.protocol.loraAdmin().blocked()))
                .put("message",s.loading?"Wait for radio loading to finish.":s.loraMessage));
            JSONArray all=loraProfiles();for(int i=0;i<all.length();i++){
                JSONObject p=new JSONObject(all.getJSONObject(i).toString());p.remove("data");profiles.put(p);
            }
            web.evaluateJavascript("window.onLoRaProfiles("+new JSONObject().put("radios",radios).put("profiles",profiles)+")",null);
        }catch(Exception error){nodeActionResult("Could not read saved LoRa settings: "+error.getMessage());}
    }
    private void startLoRaProfile(String radio,String device,String name,String profileId,boolean check){
        RadioSession s=managedRadio(radio,device);
        if(copyBlocks(s)){sendLoRaProfiles();return;}
        try{
            if(new JSONObject(getPreferences(0).getString("member_config","{}")).optBoolean("enabled"))throw new IllegalArgumentException("Radio settings are unavailable in member mode.");
            if(s==null||s.loading||s.protocol==null)throw new IllegalArgumentException("Connect this radio and wait for loading to finish.");
            byte[] data=null;
            if(profileId.isEmpty()){
                name=name.trim();if(name.isEmpty()||name.length()>80)throw new IllegalArgumentException("Enter a profile name of 1–80 characters.");
                if(loraProfiles().length()>=100)throw new IllegalArgumentException("Delete an old profile before saving another (maximum 100).");
            }else{
                JSONObject profile=loraProfile(profileId);
                if(!profile.getString("radio").equals(radio)||!profile.getString("device").equals(device))throw new IllegalArgumentException("This profile belongs to a different radio.");
                data=java.util.Base64.getDecoder().decode(profile.getString("data"));
            }
            byte[] frame=s.protocol.loraSettings(data,check);
            s.loraSaveName=profileId.isEmpty()?name:"";
            s.loraMessage=profileId.isEmpty()?"Reading current settings from radio…":check?"Checking saved settings against radio…":"Applying saved settings… waiting for radio verification. MT may reboot; reconnect and check if interrupted.";
            s.send(frame);sendLoRaProfiles();
        }catch(Exception error){if(s!=null)s.loraMessage=error.getMessage();nodeActionResult(error.getMessage());sendLoRaProfiles();}
    }
    private void confirmLoRaProfile(String id,boolean check){
        try{
            JSONObject p=loraProfile(id);String radio=p.getString("radio"),device=p.getString("device");
            if(check){startLoRaProfile(radio,device,"",id,true);return;}
            new AlertDialog.Builder(this).setTitle(ui("Load saved settings"))
                .setMessage(p.getString("name")+"\n"+p.optString("deviceName",device)+" · "+radio.toUpperCase(java.util.Locale.ROOT)+" · "+device+"\n\n"+p.getString("summary")
                    +"\n\n"+ui("Replace this radio's LoRa settings with this profile? MT restores the complete LoRa configuration. Channels and keys are not included. The radio may reboot; reconnect and use Check saved settings if verification is interrupted."))
                .setNegativeButton(ui("Cancel"),null).setPositiveButton(ui("Load settings"),(dialog,which)->startLoRaProfile(radio,device,"",id,false)).show();
        }catch(Exception error){nodeActionResult(error.getMessage());}
    }
    private RadioSession managedRadio(String radio,String id){
        for(RadioSession s:sessions.values())if(s.connected&&s.ownId.equals(id)&&radio.equals(s.meshcore?"mc":"mt"))return s;
        return null;
    }
    private void chooseChannelCopyTarget(String radio,String id){
        try{if(new JSONObject(getPreferences(0).getString("member_config","{}")).optBoolean("enabled"))return;}catch(JSONException invalid){return;}
        RadioSession source=managedRadio(radio,id);
        if(source==null||source.loading||source.protocol==null){nodeActionResult(ui("Connect this radio and wait for loading to finish"));return;}
        if(source.channelNames.isEmpty()){nodeActionResult(ui("No channels reported by this radio yet"));return;}
        List<RadioSession> targets=new ArrayList<>();
        for(RadioSession s:sessions.values())if(s!=source&&s.connected&&!s.loading&&s.protocol!=null&&s.meshcore==source.meshcore)targets.add(s);
        if(targets.isEmpty()){nodeActionResult(ui("Connect a second radio of the same network first"));return;}
        String[] labels=new String[targets.size()];for(int j=0;j<labels.length;j++)labels[j]=targets.get(j).ownName;
        new AlertDialog.Builder(this).setTitle(ui("Destination radio")).setItems(labels,(dd,t)->chooseChannelToCopy(source,targets.get(t))).setNegativeButton(ui("Cancel"),null).show();
    }
    private void chooseChannelToCopy(RadioSession source,RadioSession target){
        List<Integer> slots=new ArrayList<>(source.channelNames.keySet());String[] labels=new String[slots.size()];
        for(int i=0;i<labels.length;i++)labels[i]=source.channelNames.get(slots.get(i));
        new AlertDialog.Builder(this).setTitle(ui("Choose channel to copy")).setItems(labels,(d,n)->{
            int slot=slots.get(n);String title=source.channelNames.get(slot);byte[] secret=source.protocol.channelAdmin().secrets.get(slot);
            if(secret==null){nodeActionResult(ui("Channel key not reported. Reconnect the source radio first"));return;}
            final ChannelCopyPlan plan;
            try{plan=new ChannelCopyPlan(source.protocol.channelAdmin(),target.protocol.channelAdmin(),slot,title,source.generation,target.generation);}
            catch(IllegalArgumentException error){nodeActionResult(error.getMessage());return;}
            new AlertDialog.Builder(this).setTitle(ui("Copy ")+title+"?").setMessage(source.ownName+" → "+target.ownName+ui(". Only a reported empty slot will be used. Existing names are skipped; the primary channel and radio settings stay unchanged."))
                .setNegativeButton(ui("Cancel"),null).setPositiveButton(ui("Copy"),(dialog,which)->{
                    if(copyBlocks(target))return;
                    try{
                        if((target.protocol.connectivityAdmin().blocked()||target.protocol.loraAdmin().blocked()))throw new IllegalArgumentException("Wait for the settings operation, or reconnect to check it.");
                        target.send(plan.prepare(source.protocol.channelAdmin(),target.protocol.channelAdmin(),source.connected&&!source.loading,target.connected&&!target.loading,source.generation,target.generation,source.channelNames.get(slot)));nodeActionResult(ui("Copy submitted. Check destination channel management for radio verification."));
                    }catch(IllegalArgumentException error){nodeActionResult(error.getMessage());}
                }).show();
        }).setNegativeButton(ui("Cancel"),null).show();
    }
    private void sendNodeManagement(String radio,String id,String error){
        if(!pageReady||closing)return;
        try {
            RadioSession s=managedRadio(radio,id);
            boolean ready=s!=null&&!s.loading&&s.protocol!=null;
            ChannelAdmin admin=ready?s.protocol.channelAdmin():null;
            JSONArray channels=new JSONArray();
            if(ready)for(Map.Entry<Integer,String> channel:s.channelNames.entrySet())channels.put(new JSONObject().put("index",channel.getKey()).put("name",channel.getValue()));
            JSONObject data=new JSONObject().put("radio",radio).put("id",id).put("ready",ready)
                .put("channels",channels).put("freeSlot",admin==null?-1:admin.freeSlot()).put("busy",admin!=null&&admin.active())
                .put("blocked",admin!=null&&admin.blocked()).put("message",!error.isEmpty()?error:s==null?"Connect this radio to manage its channels.":s.loading?"Wait for radio loading to finish.":s.channelSetupMessage);
            web.evaluateJavascript("window.onNodeManagement("+data+")",null);
        }catch(JSONException ignored){nodeActionResult(ui("Could not load node management"));}
    }
    private void setNodeIgnoredOnRadio(RadioSession s,String id,boolean value){
        if(copyBlocks(s)){sendIgnoredNodes("");return;}
        String message;
        try{
            if(s==null||s.meshcore||!s.connected||s.loading||s.protocol==null||s.ownId.isEmpty())throw new IllegalArgumentException("Connect the Meshtastic radio and wait for loading to finish.");
            if(id==null||!id.matches("![0-9a-fA-F]{8}")||id.equalsIgnoreCase(s.ownId))throw new IllegalArgumentException("Choose another Meshtastic node.");
            if(!s.ignoreInFlight.isEmpty())throw new IllegalArgumentException("Wait for the current Ignore update to finish.");
            if(value&&!s.radioIgnored.containsKey(id))throw new IllegalArgumentException("Wait for this node to load from the radio.");
            byte[] frame=s.protocol.setIgnored(id,value);s.ignoreInFlight=id;s.send(frame);
            message=value?"Ignoring node… waiting for radio confirmation.":"Unignoring node… waiting for radio confirmation.";
        }catch(IllegalArgumentException error){message=error.getMessage();}
        nodeActionResult(message,s==null?null:s.key);publish();sendIgnoredNodes(message);
    }
    private void sendIgnoredNodes(String message){
        if(!pageReady||closing)return;
        try{
            Map<String,String> devices=new TreeMap<>();
            for(ChatStore.KnownRadio radio:chatStore.radios())if(radio.radio.equals("mt"))devices.put(radio.id,radio.name);
            for(RadioSession s:sessions.values())if(!s.meshcore&&!s.ownId.isEmpty())devices.put(s.ownId,s.ownName);
            JSONArray radios=new JSONArray();SharedPreferences prefs=getPreferences(0);
            for(Map.Entry<String,String> device:devices.entrySet()){
                RadioSession s=managedRadio("mt",device.getKey());boolean ready=s!=null&&!s.loading&&s.protocol!=null;
                java.util.Set<String> ids=new java.util.TreeSet<>();String prefix="mt_ignored:"+device.getKey()+":";
                if(ready){for(Map.Entry<String,Boolean> item:s.radioIgnored.entrySet())if(item.getValue())ids.add(item.getKey());}
                else for(Map.Entry<String,?> item:prefs.getAll().entrySet())if(item.getKey().startsWith(prefix)&&Boolean.TRUE.equals(item.getValue()))ids.add(item.getKey().substring(prefix.length()));
                JSONArray nodes=new JSONArray();
                for(String id:ids){NodeEntry entry=ready?s.knownNodes.get(id):null;
                    nodes.put(new JSONObject().put("id",id).put("name",entry==null?prefs.getString("contact_name:mt:"+device.getKey()+":"+id,id):entry.name));}
                radios.put(new JSONObject().put("id",device.getKey()).put("name",device.getValue()).put("ready",ready)
                    .put("loading",s!=null&&s.loading).put("busy",ready&&(s.protocol.favoriteAdmin().blocked()||s.protocol.channelAdmin().blocked()||!s.ignoreInFlight.isEmpty()))
                    .put("nodes",nodes));
            }
            web.evaluateJavascript("window.onIgnoredNodes?.("+new JSONObject().put("radios",radios).put("message",message)+")",null);
        }catch(JSONException error){nodeActionResult(ui("Could not load ignored nodes."));}
    }
    private RadioSession newConnectionSession(String radio) {
        if(!"mt".equals(radio) && !"mc".equals(radio)) return null;
        RadioSession current=session(radio);
        if(current!=null && !current.connected && !current.loading && current.ownId.isEmpty()) return current;
        RadioSession next=new RadioSession("mc".equals(radio)?"MeshCore":"Meshtastic","mc".equals(radio));
        sessions.put(next.key,next);
        if(next.meshcore) selectedMc=next; else selectedMt=next;
        return next;
    }

    private boolean validSoundKind(String kind) {
        return "mc".equals(kind)||"mt".equals(kind)||"dm".equals(kind)||"shared".equals(kind)||"disconnect".equals(kind)||"geofence".equals(kind);
    }
    private void pickSound(String kind) {
        if(!validSoundKind(kind)) return;
        pickingSound=kind;
        Intent picker=new Intent(RingtoneManager.ACTION_RINGTONE_PICKER);
        picker.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE,RingtoneManager.TYPE_NOTIFICATION);
        picker.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT,false);
        String saved=getPreferences(0).getString("sound_uri_"+kind,"");
        picker.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                saved.isEmpty()?RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION):Uri.parse(saved));
        try { startActivityForResult(picker,PICK_SOUND); }
        catch(ActivityNotFoundException error) { nodeActionResult(ui("System sound picker unavailable")); }
    }
    private boolean soundAllowed(String kind) {
        if (closing || notificationsSilenced("","")) return false;
        if ("disconnect".equals(kind)) return getPreferences(0).getBoolean("disconnect_audio",true);
        // Sounds follow their own switches while the app runs, on screen or not; previews have their own switch.
        if ("geofence".equals(kind)) return getPreferences(0).getBoolean("geofence_audio",false);
        return getPreferences(0).getBoolean("message_audio",true);
    }
    private void enqueueSound(String kind) { enqueueSound(kind,false); }
    private void enqueueSound(String kind,boolean once) {
        if (!soundAllowed(kind)) return;
        String setting=kind;
        if (!"disconnect".equals(kind) && !"geofence".equals(kind)
                && "shared".equals(getPreferences(0).getString("sound_mode","separate"))) setting="shared";
        int repeats=once?1:getPreferences(0).getInt("sound_repeats_"+setting,1);
        boolean idle=activeTone==null && pendingTones.isEmpty();
        for (int i=0;i<Math.max(1,Math.min(3,repeats));i++) pendingTones.addLast(setting);
        if (idle) playNextSound();
    }
    private void playNextSound() {
        if (closing) return;
        try {
            if (activeTone!=null && activeTone.isPlaying()) {
                main.postDelayed(advanceSoundQueue,200);
                return;
            }
        } catch (RuntimeException error) { debug("Cannot check sound playback: "+error); }
        activeTone=null;
        while (!pendingTones.isEmpty()) {
            String setting=pendingTones.removeFirst();
            if (!soundAllowed(setting)) continue;
            String saved=getPreferences(0).getString("sound_uri_"+setting,"");
            Uri uri=saved.isEmpty()?RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION):Uri.parse(saved);
            try {
                Ringtone tone=RingtoneManager.getRingtone(this,uri);
                if (tone==null) { debug("No notification tone available for "+setting); continue; }
                tone.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
                tone.play();
                activeTone=tone;
                main.postDelayed(advanceSoundQueue,1100);
                return;
            } catch (RuntimeException error) { debug("Sound playback failed for "+setting+": "+error); }
        }
    }

    private void connectKnown(String radio,String id) {
        pendingKnownConnections.put(radio+":"+id,()->startKnownConnection(radio,id));
        scheduleKnownConnections();publish();
    }
    private void scheduleKnownConnections() {
        if(closing||knownConnectionTickPending||pendingKnownConnections.isEmpty())return;
        knownConnectionTickPending=true;
        main.postDelayed(()->{
            knownConnectionTickPending=false;
            if(closing){pendingKnownConnections.clear();return;}
            boolean busy=connectingAvailable||awaitingUsbSession!=null||!pendingBleActions.isEmpty();
            for(RadioSession s:sessions.values())busy|=s.loading;
            if(!busy&&!pendingKnownConnections.isEmpty()) {
                // Finish one radio's handshake and initial sync before starting another.
                String key=pendingKnownConnections.keySet().iterator().next();
                Runnable action=pendingKnownConnections.remove(key);
                action.run();publish();
            }
            scheduleKnownConnections();
        },500);
    }
    private void startKnownConnection(String radio,String id) {
        ChatStore.KnownRadio item=chatStore.getRadio(radio,id);if(item==null)return;
        for(RadioSession existing:sessions.values()) if((existing.connected||existing.loading)&&existing.matches(radio,id))return;
        if(KnownRadioTransport.bluetooth(item.address)){queueBle("known:"+radio+":"+id,false,()->connectKnownReady(radio,id));return;}
        connectKnownReady(radio,id);
    }
    /** Starts connecting a saved radio; returns the session doing it, or null when nothing was started. */
    private RadioSession connectKnownReady(String radio, String id) {
        ChatStore.KnownRadio item=chatStore.getRadio(radio,id);
        if (item==null) return null;
        for(RadioSession existing:sessions.values()) if(existing.connected && id.equals(existing.ownId) &&
                radio.equals(existing.meshcore?"mc":"mt")) {
            if(existing.meshcore) selectedMc=existing; else selectedMt=existing;
            publish(); return null;
        }
        RadioSession s=null;
        for(RadioSession candidate:sessions.values()) if(!candidate.connected&&id.equals(candidate.ownId)&&radio.equals(candidate.meshcore?"mc":"mt")) {s=candidate;break;}
        if(s==null) s=newConnectionSession(radio);
        s.requestedRadio=radio;s.requestedId=id;
        if(s.meshcore)selectedMc=s;else selectedMt=s;
        if (item.address.isEmpty()) { connectUsb(s); return s; }
        if(item.address.startsWith("tcp://")) {
            try{connectTcp(s,TcpEndpoint.parse(item.address));}
            catch(IllegalArgumentException error){s.updateStatus("Invalid saved TCP endpoint");}
            return s;
        }
        BluetoothManager manager=(BluetoothManager)getSystemService(BLUETOOTH_SERVICE);
        BluetoothAdapter adapter=manager==null?null:manager.getAdapter();
        if(adapter==null) { s.updateStatus("Bluetooth unavailable"); return s; }
        if(Build.VERSION.SDK_INT>=31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED) {
            s.updateStatus("Grant Bluetooth permission first"); return s;
        }
        try { connectDevice(s,adapter.getRemoteDevice(item.address)); }
        catch(IllegalArgumentException error) { s.updateStatus("Saved Bluetooth address is invalid"); }
        return s;
    }

    /** Whether this Meshtastic connection uses the address saved for that radio: a firmware update can give a radio a new ID. */
    private boolean sameDevice(RadioSession s,String radio,String id) {
        ChatStore.KnownRadio saved=s.meshcore||!"mt".equals(radio)||s.bleAddress.isEmpty()?null:chatStore.getRadio("mt",id);
        return saved!=null&&s.bleAddress.equalsIgnoreCase(saved.address);
    }
    private boolean renumberAsking;
    /** A radio saved under another ID at the same address is most likely this one, updated from Meshtastic 2.7 to 2.8. */
    private void offerRenumber(RadioSession s) {
        if(closing||isFinishing()||renumberAsking||s.meshcore||!s.connected||s.loading||!s.syncSucceeded||s.ownId.isEmpty()||copying(s))return;
        String to=s.ownId;
        for(ChatStore.KnownRadio old:chatStore.radios()) {
            String separate="radio_separate:"+old.id+":"+to;
            if(!RadioRenumber.valid(old.id,to)||!sameDevice(s,old.radio,old.id)||getPreferences(0).getBoolean(separate,false))continue;
            boolean inUse=false;for(RadioSession other:sessions.values())if(other!=s&&(other.connected||other.loading)&&other.matches("mt",old.id))inUse=true;
            if(inUse)continue;
            renumberAsking=true;
            new AlertDialog.Builder(this).setTitle(ui("Same radio, new number?"))
                .setMessage(ui("Connected now")+": "+(s.ownName.isEmpty()?to:s.ownName)+" · "+to+"\n"+ui("Saved on this phone")+": "+(old.name.isEmpty()?old.id:old.name)+" · "+old.id+"\n\n"+
                    ui("Both have the same connection address. Updating Meshtastic from 2.7 to 2.8 gives a radio a new number.")+"\n\n"+
                    ui("If this is the same radio, its saved chats, history and settings can move to the new number. Anything already saved under the new number stays too. This cannot be undone."))
                .setPositiveButton(ui("Move them"),(dialog,which)->renumberRadio(s,old.id,to))
                .setNeutralButton(ui("Different radio"),(dialog,which)->getPreferences(0).edit().putBoolean(separate,true).apply())
                .setNegativeButton(ui("Not now"),null)
                .setOnDismissListener(dialog->renumberAsking=false).show();
            return;
        }
    }
    private void renumberRadio(RadioSession s,String from,String to) {
        try {
            for(RadioSession other:sessions.values())if((other.connected||other.loading)&&other.matches("mt",from))throw new IllegalStateException("Disconnect the radio with the old number first.");
            // Settings first: should anything fail, the old radio is still listed and the move can simply be repeated.
            SharedPreferences.Editor edit=getPreferences(0).edit();
            for(Map.Entry<String,Object> change:RadioRenumber.settings(getPreferences(0).getAll(),from,to).entrySet())
                if(change.getValue()==null)edit.remove(change.getKey());else SettingsBackup.put(edit,change.getKey(),change.getValue());
            if(!edit.commit())throw new IOException("Could not save settings");
            if(mtPings!=null){mtPings.renumber(from,to);saveMtPings();}
            if(nodeCopies!=null)nodeCopies.renumber("mt",from,to);
            if(persistentJobs!=null&&RadioRenumber.destinations(persistentJobs.jobs,from,to))persistentJobs.persist();
            if(sendChain!=null&&RadioRenumber.destinations(sendChain.items(),from,to))sendChain.save();
        } catch(Exception error){renumberFailed(error);return;}
        flushRadioStorage(()->radioWorker.execute(()->{
            try{chatStore.renumberRadio(from,to);}
            catch(Exception error){main.post(()->renumberFailed(error));return;}
            main.post(()->{
                if(closing)return;
                debug(s.key+" moved saved radio "+from+" to "+to);
                // Views opened for the old number show the same radio under its new one.
                for(RadioSession old:new ArrayList<>(sessions.values()))if(old!=s&&!old.meshcore&&from.equals(old.ownId)&&!old.connected&&!old.loading){
                    if(selectedMt==old)selectedMt=s;
                    if(chatLeft==old)chatLeft=s;
                    if(chatRight==old)chatRight=s;
                    old.ownId="";old.ownName="";old.chats.clear();old.directs.clear();old.knownNodes.clear();old.channelNames.clear();
                }
                for(RadioSession current:sessions.values())if(!current.meshcore&&to.equals(current.ownId))loadSessionHistory(current);
                publish();requestRadioMapUpdate();if(contactsLoaded)sendContacts();
                nodeActionResult(ui("The saved chats and history now belong to the radio's new number."));
                offerRenumber(s);
            });
        }));
    }
    private void renumberFailed(Exception error) {
        debug("Could not move saved radio: "+error.getClass().getSimpleName());
        if(!closing)new AlertDialog.Builder(this).setTitle(ui("Same radio, new number?")).setMessage(ui("The saved data could not be moved. Nothing was deleted. The app will ask again the next time this radio connects.")).setPositiveButton(ui("OK"),null).show();
    }

    private boolean validSearchScope(String radio,String id,String peer,int channel){
        return ("mc".equals(radio)||"mt".equals(radio))&&id!=null&&!id.isEmpty()&&id.length()<160
                &&peer!=null&&peer.length()<160&&(peer.isEmpty()?channel>=0:channel==-1)
                &&chatStore.getRadio(radio,id)!=null;
    }
    private String storedContactName(String radio,String device,String sender) {
        String name=getPreferences(0).getString("contact_name:"+radio+":"+device+":"+sender,sender);
        return name==null||name.trim().isEmpty()?sender:name;
    }

    private void viewSaved(String radio,String id) {
        if(chatStore.getRadio(radio,id)==null || !pageReady) return;
        int revision=++savedViewRevision;
        historyWorker.execute(()->{
        try {
            JSONObject data=new JSONObject().put("radio",radio).put("id",id);
            JSONArray channels=new JSONArray(), messages=new JSONArray();
            for(ChatStore.SavedChannel c:chatStore.channels(radio,id))
                channels.put(new JSONObject().put("index",c.index).put("name",c.name));
            for(ChatStore.Message m:chatStore.recent(radio,id)) {
                ChatStore.SearchIdentity identity=ChatStore.searchIdentity(m.radio,m.own,m.sender,m.text);
                messages.put(new JSONObject().put("channel",m.channel).put("peer",m.peer).put("packetId",m.packetId).put("replyId",m.replyId).put("reaction",m.reaction)
                        .put("sender",m.sender).put("text",m.text).put("time",displayTime(m.receivedAt))
                        .put("displaySender",m.own?"Me":storedContactName(radio,id,identity.sender)).put("displayText",identity.body)
                        .put("receivedAt",m.receivedAt).put("own",m.own).put("delivery",m.delivery).put("hops",m.hops).put("heardRepeats",m.heardRepeats).put("paths",new JSONArray(m.paths)).put("via",m.via));
            }
            data.put("channels",channels).put("messages",messages);
            main.post(()->{if(pageReady&&!closing&&revision==savedViewRevision)web.evaluateJavascript("window.onSavedNode("+data.toString()+")",null);});
        } catch(JSONException error) { android.util.Log.e("OverMesh","Saved history error",error); }
        });
    }

    private void removeKnown(String radio,String id) {
        ChatStore.KnownRadio item=chatStore.getRadio(radio,id);
        if(item==null||copyBlocks(connectedSession(radio,id))) return;
        new AlertDialog.Builder(this).setTitle(ui("Remove ")+item.name+"?")
                .setMessage(ui("This removes its saved messages and channel names from this phone."))
                .setNegativeButton(ui("Cancel"),null)
                .setPositiveButton(ui("Remove"),(dialog,which)->{
                    for(RadioSession s:new ArrayList<>(sessions.values())) if(id.equals(s.ownId) &&
                            radio.equals(s.meshcore?"mc":"mt")) disconnect(s);
                    chatStore.deleteRadio(radio,id);
                    publish();
                    if(pageReady) web.evaluateJavascript("window.onSavedNodeRemoved()",null);
                }).show();
    }

    private void eraseOlder(String radio,String id,int days) {
        if(chatStore.getRadio(radio,id)==null || days<1) return;
        long cutoff=System.currentTimeMillis()/1000L-days*86400L;
        new AlertDialog.Builder(this).setTitle(ui("Erase messages older than ")+days+" days?")
                .setMessage(ui("Only messages for this node will be erased."))
                .setNegativeButton(ui("Cancel"),null)
                .setPositiveButton(ui("Erase"),(dialog,which)->{
                    int count=chatStore.eraseOlderThan(radio,id,cutoff);
                    for(RadioSession s:sessions.values()) if(id.equals(s.ownId) &&
                            radio.equals(s.meshcore?"mc":"mt")) loadSessionHistory(s);
                    viewSaved(radio,id); publish();
                    nodeActionResult(ui("Erased ")+count+" messages");
                }).show();
    }

    private void loadSessionHistory(RadioSession s) {
        s.chats.clear(); s.directs.clear();
        s.historyRequests.clear(); s.loadedOlder.clear();
        int revision=++s.historyRevision;String identity=s.ownId;
        historyWorker.execute(()->{
            try {
                List<ChatStore.Message> rows=chatStore.recent(s.meshcore?"mc":"mt",identity);
                main.post(()->{if(!closing&&revision==s.historyRevision&&identity.equals(s.ownId)){mergeHistory(s,rows);publish();}});
            } catch(RuntimeException error){main.post(()->nodeActionResult(ui("Could not load message history")));}
        });
    }
    // Long sessions on busy channels would otherwise keep every message in memory and resend it
    // to the page on each update. The oldest beyond the cap stay in the database only.
    private void trimChatMemory(RadioSession s) {
        java.util.Comparator<ChatEntry> order=java.util.Comparator.comparingLong((ChatEntry e)->e.receivedAt).thenComparingLong(e->e.id);
        java.util.function.Predicate<ChatEntry> keep=e->s.trackedMessages.containsValue(e);
        for(Map.Entry<Integer,List<ChatEntry>> chat:s.chats.entrySet())
            if(ChatMemory.trim(chat.getValue(),ChatMemory.cap(s.loadedOlder,"c:"+chat.getKey()),order,keep)>0)historyTrimmed(s,"",chat.getKey());
        for(Map.Entry<String,List<ChatEntry>> chat:s.directs.entrySet())
            if(ChatMemory.trim(chat.getValue(),ChatMemory.cap(s.loadedOlder,"d:"+chat.getKey()),order,keep)>0)historyTrimmed(s,chat.getKey(),-1);
    }
    private void historyTrimmed(RadioSession s,String peer,int channel) {
        // The page may have hidden "Load older" after reaching the start; trimmed messages make it useful again.
        if(pageReady&&web!=null)web.evaluateJavascript("window.onHistoryTrimmed&&window.onHistoryTrimmed("+JSONObject.quote(s.key)+","+JSONObject.quote(peer)+","+channel+")",null);
    }
    private void mergeHistory(RadioSession s,List<ChatStore.Message> rows) {
        for(ChatStore.Message saved:rows) {
            List<ChatEntry> history=saved.peer.isEmpty()?s.chats.computeIfAbsent(saved.channel,ignored->new ArrayList<>()):s.directs.computeIfAbsent(saved.peer,ignored->new ArrayList<>());
            if(history.stream().anyMatch(item->item.id==saved.id))continue;
            ChatEntry entry=new ChatEntry(saved);
            String conversation=saved.peer.isEmpty()?"c:"+saved.channel:"d:"+saved.peer;
            for(ChatEntry pending:s.trackedMessages.values()) if(pending.id==saved.id) {
                entry=pending; entry.unread=saved.unread; break;
            }
            if(saved.id<=s.readThrough.getOrDefault(conversation,0L))entry.unread=false;
            history.add(entry);
        }
        java.util.Comparator<ChatEntry> order=java.util.Comparator.comparingLong((ChatEntry e)->e.receivedAt).thenComparingLong(e->e.id);
        for(List<ChatEntry> history:s.chats.values())history.sort(order);
        for(List<ChatEntry> history:s.directs.values())history.sort(order);
    }
    private void markDirectRead(String radio,String peer,long through) {
        RadioSession s=session(radio);
        // A WebView left on a chat keeps rendering while the app is in the background; that is not reading.
        if(s==null || s.ownId.isEmpty() || peer==null || !visible) return;
        chatStore.markDirectRead(s.meshcore?"mc":"mt",s.ownId,peer,through);
        s.readThrough.put("d:"+peer,Math.max(through,s.readThrough.getOrDefault("d:"+peer,0L)));
        List<ChatEntry> history=s.directs.get(peer);
        if(history!=null) for(ChatEntry entry:history) if(entry.id<=through)entry.unread=false;
        publish();
    }
    private void markChannelRead(String radio,int channel,long through) {
        RadioSession s=session(radio);
        if(s==null || s.ownId.isEmpty() || !visible) return;
        chatStore.markChannelRead(s.meshcore?"mc":"mt",s.ownId,channel,through);
        s.readThrough.put("c:"+channel,Math.max(through,s.readThrough.getOrDefault("c:"+channel,0L)));
        List<ChatEntry> history=s.chats.get(channel);
        if(history!=null) for(ChatEntry entry:history) if(entry.id<=through)entry.unread=false;
        publish();
    }
    private void clearDirect(String radio,String peer) {
        RadioSession s=session(radio);
        if(s==null || s.ownId.isEmpty() || peer==null) return;
        new AlertDialog.Builder(this).setTitle(ui("Clear DM history?"))
                .setMessage(ui("Delete all direct messages with ")+peer+ui(" on this node?"))
                .setNegativeButton(ui("Cancel"),null).setPositiveButton(ui("Clear"),(dialog,which)->{
                    chatStore.clearDirect(s.meshcore?"mc":"mt",s.ownId,peer);
                    loadSessionHistory(s); publish();
                }).show();
    }
    private void eraseDirectOlder(String radio,String peer,int days) {
        RadioSession s=session(radio);
        if(s==null || s.ownId.isEmpty() || peer==null || days<1) return;
        long cutoff=System.currentTimeMillis()/1000L-days*86400L;
        new AlertDialog.Builder(this).setTitle(ui("Erase older DMs?"))
                .setMessage(ui("Delete messages with ")+peer+" older than "+days+" days?")
                .setNegativeButton(ui("Cancel"),null).setPositiveButton(ui("Erase"),(dialog,which)->{
                    chatStore.eraseDirectOlderThan(s.meshcore?"mc":"mt",s.ownId,peer,cutoff);
                    loadSessionHistory(s); publish();
                }).show();
    }
    private void exportChannelCsv(String key, int channel) {
        RadioSession s=sessions.get(key);
        if(s==null || !s.connected || s.ownId.isEmpty() || !s.channelNames.containsKey(channel)) {
            nodeActionResult(ui("Choose a connected device and a reported channel")); return;
        }
        transferRadio=s.meshcore?"mc":"mt"; transferNode=s.ownId; transferChannel=channel;
        Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/csv").putExtra(Intent.EXTRA_TITLE,"SV8TTL-LoRa-Dash-"+transferRadio+"-"+
                        s.ownId.replaceAll("[^a-zA-Z0-9]", "")+"-channel-"+channel+".csv");
        startActivityForResult(intent,EXPORT_CHANNEL_CSV);
    }
    private void exportDirectCsv(String radio,String peer) {
        RadioSession s=session(radio);
        if(s==null || s.ownId.isEmpty() || peer==null) return;
        transferRadio=s.meshcore?"mc":"mt"; transferNode=s.ownId; transferPeer=peer;
        Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/csv").putExtra(Intent.EXTRA_TITLE,
                        "SV8TTL-LoRa-Dash-DM-"+radio+"-"+peer.replaceAll("[^a-zA-Z0-9]","")+".csv");
        startActivityForResult(intent,EXPORT_DM_CSV);
    }

    private void exportNode(String radio,String id,String format) {
        ChatStore.KnownRadio item=chatStore.getRadio(radio,id);
        if(item==null || (!"json".equals(format) && !"csv".equals(format))) return;
        transferRadio=radio; transferNode=id;
        Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("csv".equals(format)?"text/csv":"application/json")
                .putExtra(Intent.EXTRA_TITLE,"SV8TTL-LoRa-Dash-"+radio+"-"+id.replaceAll("[^a-zA-Z0-9]","")+
                        ("csv".equals(format)?".csv":".json"));
        startActivityForResult(intent,"csv".equals(format)?EXPORT_CSV:EXPORT_JSON);
    }
    private void importNode() {
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json");
        startActivityForResult(intent,IMPORT_JSON);
    }
    private void chooseNodeExport() {
        List<ChatStore.KnownRadio> radios=new ArrayList<>(chatStore.radios());List<String> names=new ArrayList<>();
        for(ChatStore.KnownRadio radio:radios)names.add(radio.name+" · "+radio.radio+" · "+radio.id);
        if(radios.isEmpty()){nodeActionResult(ui("No saved nodes to export"));return;}
        new AlertDialog.Builder(this).setTitle(ui("Export node backup")).setItems(names.toArray(new String[0]),(d,w)->{
            ChatStore.KnownRadio radio=radios.get(w);exportNode(radio.radio,radio.id,"json");
        }).setNegativeButton(ui("Cancel"),null).show();
    }
    private void exportAppBackup() {
        Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/zip")
                .putExtra(Intent.EXTRA_TITLE,"SV8TTL-LoRa-Dash-full-backup.zip");
        startActivityForResult(intent,EXPORT_APP_JSON);
    }
    private void importAppBackup() {
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*");
        startActivityForResult(intent,IMPORT_APP_JSON);
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data) {
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==NodeContactUi.SCAN_REQUEST){nodeContacts().result(requestCode,resultCode,data);return;}
        if(contactActions!=null&&contactActions.result(requestCode,resultCode,data))return;
        if(requestCode==ENABLE_BLUETOOTH) {
            if(resultCode==RESULT_OK&&!bluetoothEnabled()){
                waitingForBluetoothOn=true;
                main.postDelayed(bluetoothActivationTimeout,15000);
            }else finishBluetoothActivation();
            return;
        }
        if(requestCode==PICK_SOUND) {
            if(resultCode==RESULT_OK && data!=null && pickingSound!=null) {
                Uri chosen;
                if(Build.VERSION.SDK_INT>=33) chosen=data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI,Uri.class);
                else chosen=data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
                if(chosen!=null) getPreferences(0).edit().putString("sound_uri_"+pickingSound,chosen.toString()).apply();
                publish();
            }
            pickingSound=null; return;
        }
        if(requestCode==IMPORT_MAP_PACK&&(resultCode!=RESULT_OK||data==null||data.getData()==null)){
            mapPackPickerOpen=false;clearPendingMapPack();mapPackImportStatus(resultCode==RESULT_CANCELED?"Map import cancelled.":"No readable map file was returned. Please choose the file again.",false);return;
        }
        if(resultCode!=RESULT_OK || data==null || data.getData()==null) return;
        if(requestCode==IMPORT_MAP_PACK){
            mapPackPickerOpen=false;
            final Uri uri=data.getData();final String kind=pendingMapPackKind,schema=pendingMapPackSchema,title=pendingMapPackTitle,sourceName=pendingMapPackSource,captureDate=pendingMapPackDate;clearPendingMapPack();
            if(kind==null){mapPackImportStatus("Map selection expired. Please choose the file again.");return;}
            mapPackImportActive=true;
            mapPackImportStatus("Opening selected map file…",true);
            mapImportWorker.execute(()->{try{
                long total=mapPackSourceSize(uri);
                try(InputStream raw=getContentResolver().openInputStream(uri)){
                if(raw==null)throw new IOException("Cannot read map pack");
                mapPackImportStatusOnMain("Copying map to phone…",true);
                String label=title==null||title.trim().isEmpty()?"Offline "+(kind.equals("street")?"detailed map":"satellite view"):title;
                JSONObject pack=mapPacks.add(mapPackProgressStream(raw,total),label,kind,schema,sourceName,captureDate);
                main.post(()->{mapPackImportActive=false;mapPackInstalled(pack);});
                }
            }catch(Exception error){main.post(()->{mapPackImportActive=false;mapPackImportStatus("Map import failed: "+error.getMessage());});}});return;
        }
        if(requestCode==EXPORT_MAP_ITEM||requestCode==IMPORT_MAP_ITEM){transferMapItem(requestCode,data.getData());return;}
        if(requestCode==EXPORT_APP_JSON||requestCode==EXPORT_JSON||requestCode==IMPORT_APP_JSON||requestCode==IMPORT_JSON) {
            transferHistory(requestCode,data.getData());return;
        }
        try {
            if(requestCode==EXPORT_DEBUG_LOG) {
                try(OutputStream out=getContentResolver().openOutputStream(data.getData())) {
                    if(out==null)throw new IOException("Cannot open destination");
                    debugLog.export(out);
                }
                nodeActionResult(ui("Debug log exported"));return;
            }
            if(requestCode==EXPORT_CHANNEL_CSV || requestCode==EXPORT_CSV || requestCode==EXPORT_DM_CSV) {
                byte[] bytes=(requestCode==EXPORT_DM_CSV?dmCsv(transferRadio,transferNode,transferPeer):
                        nodeCsv(transferRadio,transferNode,requestCode==EXPORT_CHANNEL_CSV?transferChannel:null)).getBytes(StandardCharsets.UTF_8);
                try(OutputStream out=getContentResolver().openOutputStream(data.getData())) {
                    if(out==null)throw new IOException("Cannot open destination");out.write(bytes);
                }
                nodeActionResult(ui("Exported node history as CSV"));
            }
        } catch(Exception error) {
            new AlertDialog.Builder(this).setTitle(ui("File transfer failed"))
                    .setMessage(error.getMessage()).setPositiveButton(ui("OK"),null).show();
        }
    }
    private void transferHistory(int requestCode,Uri uri) {
        if(historyTransferRunning){nodeActionResult(ui("Wait for the current history transfer to finish"));return;}
        final String radio=transferRadio,id=transferNode;
        final boolean exporting=requestCode==EXPORT_APP_JSON||requestCode==EXPORT_JSON;
        final boolean full=requestCode==EXPORT_APP_JSON||requestCode==IMPORT_APP_JSON;
        JSONObject settings=new JSONObject();
        try{for(Map.Entry<String,?> e:getPreferences(0).getAll().entrySet())if(!SettingsBackup.deviceOnly(e.getKey()))settings.put(e.getKey(),e.getValue());if(full&&!settings.has("preset_messages"))settings.put("preset_messages",new JSONArray().put(new JSONObject().put("title","Status Update").put("text","Status:\nLocation:\nNext update:")).toString());}catch(JSONException error){nodeActionResult(error.getMessage());return;}
        historyTransferRunning=true;
        nodeActionResult(exporting?(full?"Preparing and checking full backup… Keep the app open.":"Exporting history…"):
                full?ui("Checking backup archive before importing…"):ui("Validating and importing history…"));
        notificationText="";updateRunningNotification();
        historyWorker.execute(()->{
            try {
                if(exporting) {
                    if(full)exportVerifiedFullBackup(uri,settings);
                    else try(OutputStream stream=getContentResolver().openOutputStream(uri,"wt")) {
                        if(stream==null)throw new IOException("Cannot open destination");
                        HistoryBackup.export(new java.io.OutputStreamWriter(stream,StandardCharsets.UTF_8),chatStore,radio,id,null);
                    }
                    main.post(()->{if(!closing)nodeActionResult(full?ui("Backup exported and verified. Sound selections are included; sound files are not embedded."):ui("Backup exported. Sound selections are included; sound files are not embedded."));});
                }else {
                    // Copy once to private staging so both streaming passes see the same bytes.
                    java.io.File staged=java.io.File.createTempFile("history-import-",".json",getCacheDir());
                    try {
                        try(InputStream input=getContentResolver().openInputStream(uri);OutputStream out=new java.io.FileOutputStream(staged)) {
                            if(input==null)throw new IOException("Cannot open backup");byte[] buffer=new byte[8192];int count;
                            while((count=input.read(buffer))!=-1)out.write(buffer,0,count);
                        }
                        java.util.zip.ZipFile archive=null;java.util.zip.ZipEntry historyEntry=null;
                        try(java.io.FileInputStream sniff=new java.io.FileInputStream(staged)){byte[] magic=new byte[4];if(sniff.read(magic)==4&&magic[0]=='P'&&magic[1]=='K'&&full){BackupArchive.validate(staged);archive=new java.util.zip.ZipFile(staged);historyEntry=archive.getEntry("history.json");}}
                        final java.util.zip.ZipFile backupArchive=archive;final java.util.zip.ZipEntry backupHistory=historyEntry;
                        HistoryBackup.ReaderSource source=()->new java.io.InputStreamReader(backupArchive==null?new java.io.FileInputStream(staged):backupArchive.getInputStream(backupHistory),StandardCharsets.UTF_8);
                        try{
                        if(backupArchive!=null)readBackupPacks(backupArchive);
                        HistoryBackup.Headers headers=HistoryBackup.read(source,full,null,null);
                        int[] added={0,0,0};android.database.sqlite.SQLiteDatabase db=chatStore.getWritableDatabase();db.beginTransaction();
                        try {
                            HistoryBackup.NodeMerger merge=node->{int[] counts=mergeNodeBackup(node);for(int i=0;i<3;i++)added[i]+=counts[i];};
                            for(JSONObject header:headers.nodes){validateNodeBackup(header);merge.merge(header);}
                            HistoryBackup.read(source,full,headers,merge);
                            if(full&&headers.log!=null)for(int i=0;i<headers.log.length();i++)chatStore.putLogItem(headers.log.getJSONObject(i),true);
                            if(full&&headers.map!=null)mapData.mergeBackup(headers.map);
                            if(full&&headers.contacts!=null)ContactsStore.merge(chatStore,headers.contacts,true);
                            if(full)chatStore.pendingSettings(headers.settings.toString());
                            db.setTransactionSuccessful();
                        }finally{db.endTransaction();}
                        if(backupArchive!=null&&full)importMapPacksFromArchive(backupArchive);
                        main.post(()->{
                            if(closing)return;
                            try {
                                if(full){mergeSettings(headers.settings);chatStore.clearPendingSettings();}
                                refreshImportedHistory();
                                new AlertDialog.Builder(this).setTitle(ui("Backup imported")).setMessage(ui("Added ")+added[0]+" radios, "+added[1]+" channels and "+added[2]+ui(" messages. Existing data was kept. Unavailable sound files must be selected again in Config.")).setPositiveButton(ui("OK"),null).show();
                            }catch(Exception error){nodeActionResult(ui("History imported; settings recovery is pending: ")+error.getMessage());}
                        });
                        }finally{if(backupArchive!=null)backupArchive.close();}
                    }finally{if(!staged.delete())debug("Import staging cleanup pending");}
                }
            }catch(Exception error){main.post(()->{if(!closing)new AlertDialog.Builder(this).setTitle(ui("File transfer failed")).setMessage(error.getMessage()).setPositiveButton(ui("OK"),null).show();});}
            finally{main.post(()->{historyTransferRunning=false;notificationText="";if(!closing)updateRunningNotification();});}
        });
    }
    private void exportVerifiedFullBackup(Uri uri,JSONObject settings)throws Exception {
        File prepared=File.createTempFile("full-backup-",".zip",getCacheDir());
        try {
            try(OutputStream output=new java.io.BufferedOutputStream(new java.io.FileOutputStream(prepared))){exportFullArchive(output,settings);}
            BackupArchive.validate(prepared);
            main.post(()->{if(!closing)nodeActionResult(ui("Saving and verifying the completed backup… Keep the app open."));});
            try(OutputStream output=getContentResolver().openOutputStream(uri,"wt")){
                if(output==null)throw new IOException("Cannot open backup destination");
                BackupArchive.copy(prepared,output);
            }
            // Check the actual document after close, not just bytes accepted by its writer.
            try(InputStream saved=getContentResolver().openInputStream(uri)){
                if(saved==null)throw new IOException("Backup written, but the saved document cannot be reopened for verification. Do not use it for migration until verified.");
                BackupArchive.verifyCopy(prepared,saved);
            }
        }finally{if(!prepared.delete())debug("Full backup staging cleanup pending");}
    }
    private void exportFullArchive(OutputStream destination,JSONObject settings) throws Exception {
        try(java.util.zip.ZipOutputStream zip=new java.util.zip.ZipOutputStream(destination)){
            zip.setLevel(java.util.zip.Deflater.NO_COMPRESSION);
            zip.putNextEntry(new java.util.zip.ZipEntry("history.json"));
            OutputStream nonClosing=BackupArchive.entryStream(zip);
            HistoryBackup.export(new java.io.OutputStreamWriter(nonClosing,StandardCharsets.UTF_8),chatStore,null,null,settings,mapData);
            zip.closeEntry();
            JSONArray packs=mapPacks.list();zip.putNextEntry(new java.util.zip.ZipEntry("packs.json"));zip.write(packs.toString().getBytes(StandardCharsets.UTF_8));zip.closeEntry();
            byte[] buffer=new byte[65536];for(int i=0;i<packs.length();i++){
                JSONObject p=packs.getJSONObject(i);String id=p.getString("id"),extension=p.optString("schema").equals("copernicus")?"satpack":"pmtiles";
                java.io.File file=mapPacks.file(id,extension);if(file==null||!file.isFile())throw new IOException("Map pack is missing: "+p.optString("title",id));
                zip.putNextEntry(new java.util.zip.ZipEntry("packs/"+id+"."+extension));try(InputStream input=new java.io.FileInputStream(file)){int n;while((n=input.read(buffer))!=-1)zip.write(buffer,0,n);}zip.closeEntry();
            }
        }
    }
    private JSONArray readBackupPacks(java.util.zip.ZipFile zip) throws Exception {
        java.util.zip.ZipEntry index=zip.getEntry("packs.json");if(index==null)return new JSONArray();if(index.getSize()>1000000)throw new IOException("Invalid map pack list");
        byte[] data;try(InputStream input=zip.getInputStream(index);java.io.ByteArrayOutputStream output=new java.io.ByteArrayOutputStream()){
            byte[] buffer=new byte[8192];int n;while((n=input.read(buffer))!=-1){if(output.size()+n>1000000)throw new IOException("Map pack list too large");output.write(buffer,0,n);}data=output.toByteArray();
        }
        JSONArray packs=new JSONArray(new String(data,StandardCharsets.UTF_8));if(packs.length()>100)throw new IOException("Too many map packs");
        for(int i=0;i<packs.length();i++){
            JSONObject p=packs.getJSONObject(i);String id=p.getString("id");if(!id.matches("[0-9a-f-]{36}"))throw new IOException("Invalid map pack ID");
            String extension=p.optString("schema").equals("copernicus")?"satpack":"pmtiles";
            java.util.zip.ZipEntry entry=zip.getEntry("packs/"+id+"."+extension);if(entry==null)throw new IOException("Map pack file missing");
        }
        return packs;
    }
    private void importMapPacksFromArchive(java.util.zip.ZipFile zip) throws Exception {
        JSONArray packs=readBackupPacks(zip);
        for(int i=0;i<packs.length();i++){
            JSONObject p=packs.getJSONObject(i);String id=p.getString("id"),extension=p.optString("schema").equals("copernicus")?"satpack":"pmtiles";
            java.util.zip.ZipEntry entry=zip.getEntry("packs/"+id+"."+extension);
            if(!mapPacks.hasBackupOrigin(id))try(InputStream input=zip.getInputStream(entry)){mapPacks.addBackup(input,p);}
        }
    }
    private void transferMapItem(int requestCode,Uri uri){
        try{
            if(requestCode==EXPORT_MAP_ITEM){
                JSONObject item=null;JSONArray items=mapData.items();for(int i=0;i<items.length();i++)if(pendingMapExportId.equals(items.getJSONObject(i).getString("id"))){item=items.getJSONObject(i);break;}
                if(item==null)throw new IOException("Map item no longer exists");
                JSONObject properties=new JSONObject().put("id",item.getString("id")).put("kind",item.getString("kind")).put("title",item.getString("title")).put("description",item.optString("description","")).put("enabled",false);
                JSONObject feature=new JSONObject().put("type","Feature").put("properties",properties).put("geometry",item.getJSONObject("geometry"));
                try(OutputStream output=getContentResolver().openOutputStream(uri,"wt")){if(output==null)throw new IOException("Cannot open destination");output.write(feature.toString(2).getBytes(StandardCharsets.UTF_8));}
                nodeActionResult(ui("Map item exported. Share the file by Bluetooth, USB or storage card."));
            }else{
                byte[] bytes;try(InputStream input=getContentResolver().openInputStream(uri);java.io.ByteArrayOutputStream output=new java.io.ByteArrayOutputStream()){
                    if(input==null)throw new IOException("Cannot open map item");byte[] buffer=new byte[8192];int n;while((n=input.read(buffer))!=-1){if(output.size()+n>120000)throw new IOException("Map item exceeds 120 KB");output.write(buffer,0,n);}bytes=output.toByteArray();
                }
                JSONObject feature=new JSONObject(new String(bytes,StandardCharsets.UTF_8));if(!"Feature".equals(feature.optString("type")))throw new IOException("Choose a GeoJSON map item");
                JSONObject p=feature.getJSONObject("properties");String kind=p.optString("kind");
                JSONObject item=new JSONObject().put("id",java.util.UUID.randomUUID().toString()).put("kind",kind).put("title",p.optString("title","Shared map item"))
                        .put("description",p.optString("description","")).put("geometry",feature.getJSONObject("geometry")).put("enabled",!kind.equals("geofence"));
                mapData.put(item,false);sendMapData();nodeActionResult(kind.equals("geofence")?ui("Geofence imported off. Review its area, then enable alerts."):ui("Map item imported from file."));
            }
        }catch(Exception error){nodeActionResult(ui("Map item transfer failed: ")+error.getMessage());}
    }
    private void validateNodeBackup(JSONObject json) throws JSONException {
        if(json.optInt("version")<1||json.optInt("version")>2) throw new JSONException("Unsupported node backup version");
        String radio=json.getString("radio"), id=json.getString("nodeId");
        if((!"mt".equals(radio) && !"mc".equals(radio)) || id.isEmpty())
            throw new JSONException("Invalid node identity");
        JSONArray channels=json.getJSONArray("channels"), messages=json.getJSONArray("messages");
        for(int i=0;i<channels.length();i++) {
            JSONObject channel=channels.getJSONObject(i);
            channel.getInt("index"); channel.getString("name");
        }
        for(int i=0;i<messages.length();i++) {
            JSONObject message=messages.getJSONObject(i);
            message.getInt("channel"); message.getString("sender"); message.getString("text");
        }
    }
    private int[] mergeNodeBackup(JSONObject json) throws JSONException {
        String radio=json.getString("radio"), id=json.getString("nodeId");
        JSONObject heard=json.optJSONObject("lastHeard");
        if(heard!=null) {Iterator<String> peers=heard.keys();while(peers.hasNext()){String peer=peers.next();JSONObject settings=json.optJSONObject("heardSettings");chatStore.heard(radio,id,peer,heard.getLong(peer),settings==null?"":settings.optString(peer));}}
        int radios=chatStore.importRadio(radio,id,json.optString("name",id),
                json.optString("address",""),json.optLong("lastSeen",System.currentTimeMillis()))?1:0;
        Map<Integer,String> existing=new TreeMap<>();
        for(ChatStore.SavedChannel item:chatStore.channels(radio,id)) existing.put(item.index,item.name);
        int channelsAdded=0, messagesAdded=0;
        JSONArray channels=json.getJSONArray("channels"), messages=json.getJSONArray("messages");
        for(int i=0;i<channels.length();i++) {
            JSONObject channel=channels.getJSONObject(i); int index=channel.getInt("index");
            if(!existing.containsKey(index)) {
                chatStore.saveChannel(radio,id,index,channel.getString("name"));
                existing.put(index,channel.getString("name")); channelsAdded++;
            }
        }
        for(int i=0;i<messages.length();i++) {
            JSONObject message=messages.getJSONObject(i);
            int channel=message.getInt("channel"); String peer=message.optString("peer","");
            String sender=message.getString("sender"), body=message.getString("text");
            long receivedAt=message.optLong("receivedAt",0); boolean own=message.optBoolean("own",false);
            long duplicate=chatStore.findImportedMessage(radio,id,channel,peer,sender,body,receivedAt,own,message.optBoolean("reaction",false),message.optLong("packetId",0));
            if(duplicate>=0) {
                JSONArray paths=message.optJSONArray("paths");
                chatStore.enrichMessage(duplicate,message.optLong("packetId",0)&0xffffffffL,message.optLong("replyId",0)&0xffffffffL,message.optInt("hops",-1),Math.max(-1,Math.min(1000000,message.optInt("heardRepeats",-1))),paths!=null&&paths.length()<=32?paths.toString():"[]");
                continue;
            }
            String delivery=message.optString("delivery","");
            if(own&&(delivery.equals("queued")||delivery.equals("sent_to_radio")||delivery.equals("accepted")||delivery.equals("relayed")||delivery.startsWith("sending:")||(radio.equals("mc")&&!peer.isEmpty()&&delivery.equals("sent_radio"))))delivery="unconfirmed: Imported without a final delivery result";
            long imported=chatStore.save(radio,id,channel,sender,body,message.optString("time",""),
                    receivedAt,own,delivery,peer);
            if(message.optBoolean("unread",false)) chatStore.setUnread(imported,true);
            chatStore.setHops(imported,message.optInt("hops",-1));
            chatStore.setReaction(imported,message.optBoolean("reaction",false));
            chatStore.setReferences(imported,message.optLong("packetId",0)&0xffffffffL,message.optLong("replyId",0)&0xffffffffL);
            JSONArray paths=message.optJSONArray("paths");if(paths!=null&&paths.length()<=32)chatStore.setPaths(imported,paths.toString());
            chatStore.setHeardRepeats(imported,Math.max(-1,Math.min(1000000,message.optInt("heardRepeats",-1))));
            if(message.optString("via","").equals("sf"))chatStore.setVia(imported,"sf");
            messagesAdded++;
        }
        return new int[]{radios,channelsAdded,messagesAdded};
    }
    private void refreshImportedHistory() {
        for(RadioSession session:sessions.values()) if(!session.ownId.isEmpty())
            loadSessionHistory(session);
        publish();
        sendLogItems();
        sendMapData();
        sendContacts();sendContactNodes();
        if(pageReady) web.evaluateJavascript("window.onAppBackupImported()",null);
    }
    private void sendLogItems() {
        if(!pageReady||closing||web==null)return;
        try {web.evaluateJavascript("window.onLogItems("+chatStore.logItems().toString()+")",null);}
        catch(Exception error){nodeActionResult(ui("Could not load Log items: ")+error.getMessage());}
    }
    private void contactEvent(String event,Object value) {
        if(pageReady&&!closing&&web!=null)web.evaluateJavascript("window."+event+"?.("+(value instanceof String?JSONObject.quote((String)value):String.valueOf(value))+")",null);
    }
    private void sendContacts() {
        reconcileContactFavorites();
        try{contactEvent("onContactsData",new JSONObject().put("items",ContactsStore.all(chatStore))
                .put("view",new JSONObject(getPreferences(0).getString("contacts_view","{}"))));}
        catch(Exception e){contactEvent("onContactError",e.getMessage());}
    }
    private String favoriteScope(RadioSession s,String id){return (s.meshcore?"mc:":"mt:")+s.ownId+":"+id;}
    private void reconcileContactFavorites(){
        try{
            SharedPreferences prefs=getPreferences(0);
            JSONObject after=ContactFavorites.snapshot(ContactsStore.all(chatStore));
            JSONObject before=new JSONObject(prefs.getString("favorite_contact_snapshot","{}"));
            Map<String,Boolean> changes=ContactFavorites.changes(before,after);
            SharedPreferences.Editor edit=prefs.edit().putString("favorite_contact_snapshot",after.toString());
            for(Map.Entry<String,Boolean> change:changes.entrySet())edit.putString("favorite_intent:"+change.getKey(),java.util.UUID.randomUUID()+":"+change.getValue());
            edit.apply();
            if(!changes.isEmpty())nodeActionResult(ui("Contact favorites queued for assigned nodes. Disconnected radios will update after reconnecting."));
        }catch(Exception error){contactEvent("onContactError","Could not queue contact favorites: "+error.getMessage());}
    }
    private boolean favoritePending(String radio,String device,String id){
        SharedPreferences p=getPreferences(0);String scope=radio+":"+device+":"+id;
        String intent=p.getString("favorite_intent:"+radio+":"+id,"");
        return p.contains("favorite_pending:"+scope)||(!intent.isEmpty()&&!intent.equals(p.getString("favorite_seen:"+scope,"")));
    }
    private boolean pumpFavorites(RadioSession s){
        if(!s.connected||s.loading||s.ownId.isEmpty()||s.protocol==null||(s.protocol.connectivityAdmin().blocked()||s.protocol.loraAdmin().blocked())||s.protocol.favoriteAdmin().blocked()||!s.favoriteInFlight.isEmpty())return false;
        long now=SystemClock.elapsedRealtime();if(now<s.favoritePumpAt)return false;s.favoritePumpAt=now+1000;
        SharedPreferences prefs=getPreferences(0);
        for(Map.Entry<String,Boolean> node:s.radioFavorites.entrySet()){
            String id=node.getKey(),scope=favoriteScope(s,id),pending="favorite_pending:"+scope;
            if(!s.knownNodes.containsKey(id))continue;
            String intent=prefs.getString("favorite_intent:"+(s.meshcore?"mc:":"mt:")+id,"");
            if(!intent.isEmpty()&&!intent.equals(prefs.getString("favorite_seen:"+scope,"")))prefs.edit().putString("favorite_seen:"+scope,intent).putString(pending,intent).apply();
            String token=prefs.getString(pending,"");if(token.isEmpty()||s.failedFavorites.contains(token))continue;
            boolean desired=token.endsWith(":true");
            if(node.getValue()==desired){prefs.edit().remove(pending).apply();publishRadioUpdateForFavorite();continue;}
            try{
                byte[] frame=s.protocol.setFavorite(id,desired);
                s.favoriteInFlight=id;s.favoriteToken=token;s.send(frame);return true;
            }catch(IllegalArgumentException busy){return false;}
        }
        return false;
    }
    /**
     * Antonis asked (2026-12-14) that nodes not heard for 30 days are also deleted from the radio's own list.
     * Same exceptions as the phone clean-up: favourites, own radios, nodes linked to a person; also MT ignored
     * nodes (removing them would drop the ignore) and nodes with no heard time. Checked every 15 minutes.
     */
    private boolean pumpRadioCleanup(RadioSession s){
        if(!s.connected||s.loading||s.ownId.isEmpty()||s.protocol==null||!s.removeInFlight.isEmpty()||!s.favoriteInFlight.isEmpty()||!s.ignoreInFlight.isEmpty()
            ||s.protocol.favoriteAdmin().blocked()||copying(s))return false;
        long now=SystemClock.elapsedRealtime();if(now<s.removeCheckAt)return false;
        String radio=s.meshcore?"mc":"mt",target=null;
        long cutoff=(System.currentTimeMillis()-MapLocationHistory.RETENTION)/1000;
        Map<String,Long> heard=chatStore.heardTimes(radio,s.ownId);
        MapLocationHistory.NodeKeep keep=nodesKeptPastRetention();
        if(keep!=null)for(String id:s.knownNodes.keySet()){
            long last=heard.getOrDefault(id,0L);
            if(last<=0||last>=cutoff||id.equals(s.ownId)||s.failedRemovals.contains(id))continue;
            if(Boolean.TRUE.equals(s.radioFavorites.get(id))||Boolean.TRUE.equals(s.radioIgnored.get(id)))continue;
            if(getPreferences(0).getBoolean("radio_favorite:"+radio+":"+s.ownId+":"+id,false)||keep.keep(radio,s.ownId,id))continue;
            if(s.meshcore?!(s.protocol instanceof MeshCoreProtocol&&((MeshCoreProtocol)s.protocol).hasContactKey(id)):!id.matches("![0-9a-fA-F]{8}"))continue;
            target=id;break;
        }
        if(target==null){s.removeCheckAt=now+15*60000;return false;}
        try{
            byte[] frame=s.protocol.removeFromRadio(target);
            s.removeInFlight=target;s.send(frame);return true;
        }catch(IllegalArgumentException busy){s.removeCheckAt=now+5000;return false;}
    }
    private void publishRadioUpdateForFavorite(){publish();sendContactNodes();}
    private void sendContactNodes() {
        if(!contactsLoaded||!pageReady||closing)return;
        try {
            Map<String,JSONObject> devices=new LinkedHashMap<>();
            for(ChatStore.KnownRadio saved:chatStore.radios())devices.put(saved.radio+":"+saved.id,new JSONObject()
                    .put("radio",saved.radio).put("ownId",saved.id).put("name",saved.name).put("key",saved.radio)
                    .put("connected",false).put("nodes",new JSONArray()));
            for(RadioSession s:sessions.values()){
                JSONObject device=sessionJson(s);device.remove("chats");device.remove("directs");
                devices.put((s.meshcore?"mc":"mt")+":"+s.ownId,device);
            }
            try(android.database.Cursor c=chatStore.getReadableDatabase().rawQuery("SELECT radio,device,id,name,role,lat,lon FROM map_nodes",null)){
                while(c.moveToNext()){
                    JSONObject d=devices.get(c.getString(0)+":"+c.getString(1));if(d==null)continue;
                    JSONArray nodes=d.getJSONArray("nodes");boolean found=false;for(int i=0;i<nodes.length();i++)if(nodes.getJSONObject(i).optString("id").equals(c.getString(2))){found=true;break;}
                    if(found)continue;
                    JSONObject n=new JSONObject().put("id",c.getString(2)).put("name",c.getString(3)).put("role",c.getString(4)).put("savedOnly",true)
                        .put("lastHeard",chatStore.lastHeard(c.getString(0),c.getString(1),c.getString(2)))
                        .put("favoritePending",favoritePending(c.getString(0),c.getString(1),c.getString(2)))
                        .put("favorite",getPreferences(0).getBoolean("radio_favorite:"+c.getString(0)+":"+c.getString(1)+":"+c.getString(2),false));
                    if(!c.isNull(5)&&!c.isNull(6))n.put("latitude",c.getDouble(5)).put("longitude",c.getDouble(6));nodes.put(n);
                }
            }
            contactEvent("onContactNodes",new JSONArray(devices.values()));
        }catch(Exception e){contactEvent("onContactError","Could not load assigned nodes: "+e.getMessage());}
    }
    private boolean mapActive,mapRefreshPending,mapSnapshotInFlight,mapSnapshotAgain;
    private final Runnable mapRetentionRunner=new Runnable(){public void run(){
        if(closing)return;
        if(mapActive)sendMapData();else mapSnapshotWorker.execute(()->{try{mapData.prune();}catch(Exception e){debug("Map retention deferred");}});
        main.postDelayed(this,60000);
    }};
    private final Runnable mapRefresher=()->{mapRefreshPending=false;if(mapActive)sendMapData();};
    private void requestRadioMapUpdate() {
        if(!mapActive||mapRefreshPending||closing)return;
        mapRefreshPending=true;main.postDelayed(mapRefresher,300);
    }
    private void sendMapData(){
        if(!pageReady||closing||web==null)return;
        if(mapSnapshotInFlight){mapSnapshotAgain=true;return;}
        mapSnapshotInFlight=true;
        String style=getPreferences(0).getString("map_display_style","full"),pack=getPreferences(0).getString("active_map_pack_id","");
        flushRadioStorage(()->{
            if(closing)return;
            mapSnapshotWorker.execute(()->{
                String json=null,errorText=null;
                try{json=mapData.snapshot().put("displayStyle",style).put("packs",mapPacks.list()).put("selectedPackId",pack).toString();}
                catch(Exception error){errorText=error.getMessage();}
                String result=json,failure=errorText;
                main.post(()->{
                    mapSnapshotInFlight=false;
                    if(closing)return;
                    if(result!=null&&pageReady&&web!=null)web.evaluateJavascript("window.onMapData("+result+")",null);
                    else if(failure!=null)nodeActionResult(ui("Could not load Map: ")+failure);
                    if(mapSnapshotAgain){mapSnapshotAgain=false;sendMapData();}
                });
            });
        });
    }
    private void mapPackImportStatus(String message){mapPackImportStatus(message,false);}
    private void mapPackImportStatus(String message,boolean busy){
        mapPackImportStatus(message,busy,-1);
    }
    private void mapPackImportStatus(String message,boolean busy,int percent){
        mapPackStatus=message;mapPackStatusBusy=busy;mapPackStatusPercent=percent;
        if(pageReady&&!closing&&web!=null)web.evaluateJavascript("window.onMapPackImportStatus("+JSONObject.quote(message)+","+busy+","+percent+")",null);
    }
    private void clearPendingMapPack(){pendingMapPackKind=null;pendingMapPackSchema=null;pendingMapPackTitle=null;pendingMapPackSource=null;pendingMapPackDate=null;}
    private void mapPackImportStatusOnMain(String message,boolean busy){main.post(()->mapPackImportStatus(message,busy));}
    private long mapPackSourceSize(Uri uri){
        try(Cursor cursor=getContentResolver().query(uri,new String[]{OpenableColumns.SIZE},null,null,null)){
            if(cursor!=null&&cursor.moveToFirst()&&!cursor.isNull(0))return cursor.getLong(0);
        }catch(Exception ignored){}
        return -1;
    }
    private InputStream mapPackProgressStream(InputStream source,long total){
        return new FilterInputStream(source){long copied=0,nextReport=1024*1024;
            private void report(int amount){
                copied+=amount;if(copied<nextReport)return;nextReport=copied+1024*1024;
                double done=copied/1048576.0;
                String message=total>0?String.format(java.util.Locale.ROOT,"Copying map: %.1f of %.1f MB (%d%%)",done,total/1048576.0,Math.min(100,copied*100/total)):
                        String.format(java.util.Locale.ROOT,"Copying map: %.1f MB",done);
                int percent=total>0?(int)Math.min(100,copied*100/total):-1;
                main.post(()->mapPackImportStatus(message,true,percent));
            }
            @Override public int read()throws IOException{int value=super.read();if(value>=0)report(1);return value;}
            @Override public int read(byte[] bytes,int offset,int length)throws IOException{int n=super.read(bytes,offset,length);if(n>0)report(n);else if(n<0)mapPackImportStatusOnMain("Checking and installing map…",true);return n;}
        };
    }
    private void mapPackInstalled(JSONObject pack){
        mapPackImportStatus("",false);
        getPreferences(0).edit().putString("active_map_pack_id",pack.optString("id")).apply();
        sendMapData();
        if(pageReady&&!closing&&web!=null)web.evaluateJavascript("window.onMapPackInstalled("+pack+")",null);
    }
    private volatile boolean satelliteDownloadRunning,satelliteDownloadCancelled;
    private void openMapHelp(String url){
        try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}
        catch(ActivityNotFoundException error){nodeActionResult(ui("No browser is available to open Copernicus"));}
    }
    private void sendSatelliteAccount(){
        if(!pageReady||closing||web==null)return;
        SatelliteCredentials.Account saved=satelliteCredentials.load();String id=saved==null?"":saved.id;
        String label=id.isEmpty()?"":id.length()<=8?id:"…"+id.substring(id.length()-8);
        boolean signedIn=saved!=null&&!satelliteCredentials.loggedOff();
        web.evaluateJavascript("window.onSatelliteAccount("+(saved!=null)+","+signedIn+","+JSONObject.quote(label)+")",null);
    }
    private long lastMapSense;
    private RadioSession mapSenseRadio;
    private byte[] mapSensePacket;
    private String mapSenseDestination;
    private final Runnable mapSenseTimeout=()->finishMapSense("Send unconfirmed","Timed out waiting for the radio write to complete.");

    private void showMapSenseResult(String title,String destination,String detail){
        String time=DateFormat.getDateTimeInstance().format(new Date());
        debug("Ask positions · "+title+" · "+destination+" · "+detail);
        if(!closing&&!isFinishing()&&!isDestroyed())
            new AlertDialog.Builder(this).setTitle(title).setMessage(destination+"\n"+time+"\n\n"+detail)
                    .setPositiveButton(ui("OK"),null).show();
    }
    private void finishMapSense(String title,String detail){
        main.removeCallbacks(mapSenseTimeout);
        mapSenseRadio=null;
        mapSensePacket=null;
        showMapSenseResult(title,mapSenseDestination,detail);
    }
    private void setGeofenceNodeExcluded(String radio,String node,boolean excluded){
        try{
            mapData.setGeofenceNodeExcluded(radio,node,excluded);
            publish();sendMapData();
        }catch(Exception error){nodeActionResult(ui("Could not change geofence alerts for this node"));}
    }
    /** The name the user sees for one of their own radios: their own nickname, else the radio's name, else its ID. */
    private String receiverName(String radio,String device){
        String nickname=getPreferences(0).getString("node_name_"+radio+":"+device,"").trim();
        if(!nickname.isEmpty())return nickname;
        ChatStore.KnownRadio known=chatStore.getRadio(radio,device);
        if(known!=null&&known.name!=null&&!known.name.trim().isEmpty())return known.name.trim();
        return device;
    }
    private void showMapGeofenceAlerts(String radio,String device,String id,String name,NodePosition position){
        try{String receiver=receiverName(radio,device);
            JSONArray alerts=mapData.geofenceChanges(radio,device,receiver.equals(device)?"":receiver,id,position);
            for(int i=0;i<alerts.length();i++){JSONObject alert=alerts.getJSONObject(i);
                // One alert per receiving radio: say which of the user's radios heard the node.
                String message=(name.isEmpty()?id:name)+" "+ui(alert.getString("event"))+" "+alert.getString("title")+ui(" · Heard by: ")+receiver;
                Runnable notify=()->{if(closing||notificationsSilenced(radio,id)||mapData.geofenceNodeExcluded(radio,id))return;
                    if(pageReady&&visible)web.evaluateJavascript("window.onMapAlert("+JSONObject.quote(message)+","+JSONObject.quote(radio)+","+JSONObject.quote(id)+")",null);
                    enqueueSound("geofence");
                    MessageNotifications.showGeofence(this,message,radio,id);
                };
                List<Runnable> committed=radioCommitCallbacks.get();
                if(committed!=null)committed.add(notify);else main.post(notify);
            }
        }catch(JSONException error){debug("Map geofence alert failed");}
    }
    private void requestMapSense(String key,int channel){
        RadioSession s=session(key);
        if(s==null||s.meshcore||!s.connected||s.loading||s.protocol==null||!s.channelNames.containsKey(channel)){
            nodeActionResult(ui("Choose a connected Meshtastic device and one of its reported channels"));return;
        }
        if(copyBlocks(s))return;
        long now=System.currentTimeMillis();if(now-lastMapSense<180000){nodeActionResult(ui("Wait three minutes between mesh-wide position requests"));return;}
        int generation=s.generation;
        String channelName=s.channelNames.get(channel);
        String destination=(s.ownName.isEmpty()?s.name:s.ownName)+" · "+channelName+" · Hop limit 3";
        new AlertDialog.Builder(this).setTitle(ui("Ask the mesh for positions?"))
                .setMessage(destination+ui("\n\nBroadcast one Meshtastic position request on this channel?"))
                .setNegativeButton(ui("Cancel"),null).setPositiveButton(ui("Send request"),(dialog,which)->{
                    if(s.generation!=generation||!s.connected||s.loading||s.protocol==null||!channelName.equals(s.channelNames.get(channel))){
                        showMapSenseResult("Request not sent",destination,"The selected radio or channel is no longer available.");return;
                    }
                    if(copyBlocks(s))return;
                    if(mapSenseRadio!=null||System.currentTimeMillis()-lastMapSense<180000){
                        showMapSenseResult("Request not sent",destination,"Wait three minutes between position requests.");return;
                    }
                    try{
                        byte[] packet=s.protocol.nodeCommand("pos","!ffffffff","",channel);
                        mapSenseRadio=s;mapSensePacket=packet;mapSenseDestination=destination;
                        lastMapSense=System.currentTimeMillis();
                        main.postDelayed(mapSenseTimeout,15000);
                        s.send(packet);
                    }catch(RuntimeException error){
                        if(mapSenseRadio==s){lastMapSense=0;finishMapSense("Send failed",error.toString());}
                        else showMapSenseResult("Request not sent",destination,error.toString());
                    }
                }).show();
    }
    private int markLocationToken;
    private boolean markPermissionPending;
    private LocationListener markLocationListener;
    private final Runnable markLocationTimeout=()->finishMarkLocation(null,"No phone position received. Try again with a clearer view of the sky.");

    private boolean hasMarkLocationPermission(){
        return checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;
    }
    private void requestMarkLocation(int token){
        clearMarkLocation();
        markLocationToken=token;
        if(hasMarkLocationPermission())startMarkLocation();
        else if(!markPermissionPending){
            markPermissionPending=true;
            requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION,Manifest.permission.ACCESS_FINE_LOCATION},MARK_LOCATION_PERMISSION);
        }
    }
    private void startMarkLocation(){
        LocationManager manager=getSystemService(LocationManager.class);
        try{
            boolean fine=checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;
            String provider=null;
            if(manager!=null){
                if(Build.VERSION.SDK_INT>=31 && manager.isProviderEnabled(LocationManager.FUSED_PROVIDER))provider=LocationManager.FUSED_PROVIDER;
                else if(fine && manager.isProviderEnabled(LocationManager.GPS_PROVIDER))provider=LocationManager.GPS_PROVIDER;
                else if(manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER))provider=LocationManager.NETWORK_PROVIDER;
            }
            if(provider==null){finishMarkLocation(null,"No location provider available. Turn on phone location and try again.");return;}
            markLocationListener=new LocationListener(){
                @Override public void onLocationChanged(Location fix){
                    if(markLocationListener==this)finishMarkLocation(fix,fix.hasAccuracy()?"Phone position · accuracy about "+Math.round(fix.getAccuracy())+" m":"Phone position");
                }
                @Override public void onProviderDisabled(String name){
                    if(markLocationListener==this)finishMarkLocation(null,"Phone location was turned off.");
                }
                @Override public void onProviderEnabled(String name){}
                @Override public void onStatusChanged(String name,int status,Bundle extras){}
            };
            manager.requestSingleUpdate(provider,markLocationListener,Looper.getMainLooper());
            main.postDelayed(markLocationTimeout,45000);
        }catch(SecurityException|IllegalArgumentException error){finishMarkLocation(null,"Phone location unavailable. Check Android location permissions and try again.");}
    }
    private void clearMarkLocation(){
        main.removeCallbacks(markLocationTimeout);
        if(markLocationListener!=null){
            try{getSystemService(LocationManager.class).removeUpdates(markLocationListener);}catch(SecurityException ignored){}
            markLocationListener=null;
        }
        markLocationToken=0;
    }
    private void finishMarkLocation(Location fix,String message){
        int token=markLocationToken;
        clearMarkLocation();
        if(token!=0&&pageReady&&web!=null)
            web.evaluateJavascript("window.onMarkPhonePosition("+token+","+(fix==null?"null,null":fix.getLatitude()+","+fix.getLongitude())+","+JSONObject.quote(message)+")",null);
    }
    private static long expiryAt(int minutes){return minutes>0?System.currentTimeMillis()+minutes*60000L:0;}
    private void sendMapMark(String id,String key,int channel,String peer,int expiryMinutes){
        RadioSession s=session(key);
        if(s==null||!s.connected||s.loading||s.protocol==null){
            nodeActionResult(ui("Choose a connected radio"));return;
        }
        if(copyBlocks(s))return;
        try{
            boolean direct=peer!=null&&!peer.isEmpty();
            NodeEntry recipient=direct?s.knownNodes.get(peer):null;
            if(direct){
                if(channel!=-1||recipient==null||peer.equals(s.ownId)
                        ||(s.meshcore && !("User".equals(recipient.role)||"Room server".equals(recipient.role))))
                    throw new IllegalArgumentException("Choose a messageable contact on this radio");
                channel=recipient.channel;
            }else if(channel<0||!s.channelNames.containsKey(channel))
                throw new IllegalArgumentException("Choose a reported channel or a recipient");
            else if(!s.trustedForUpdates(channel))
                throw new IllegalArgumentException(ui("Map items can be sent only to a private channel or a contact"));
            JSONObject mark=null;JSONArray items=mapData.items();for(int i=0;i<items.length();i++)if(id.equals(items.getJSONObject(i).getString("id"))){mark=items.getJSONObject(i);break;}
            if(mark==null||!"mark".equals(mark.optString("kind")))throw new IllegalArgumentException("Select a saved mark");
            JSONArray coords=mark.getJSONObject("geometry").getJSONArray("coordinates");double lon=coords.getDouble(0),lat=coords.getDouble(1);
            String name=mark.getString("title"),description=mark.optString("description",""),symbol=mark.optString("symbol","mark");
            // Without Tactical Mode a mark goes out as a plain pin (no military symbol); its saved symbol stays on this phone.
            if(!tacticalMode())symbol="mark";
            if(!MapData.valid(lat,lon))throw new IllegalArgumentException("Mark needs valid coordinates");
            String share=mark.optString("share","");if(share.isEmpty())share=MapShapeShare.newId();
            long expires=expiryAt(expiryMinutes);int target=direct?-1:channel;
            if(s.meshcore){
                String marker=MeshCoreMarker.encode(lat,lon,name.replace('|',' '),symbol,description,share,expires);
                int limit=s.protocol.textLimit(direct);
                if(MeshCoreMarker.bytes(marker)<=limit){
                    if(direct)nodeAction(s,peer,"dm",marker);
                    else sendMessage(s,channel,marker);
                    markSent(mark,s,target,direct?peer:"",share,expires);
                    nodeActionResult(ui("Mark sent to the MeshCore radio. Mesh delivery is not guaranteed."));
                    return;
                }
                // A long mark goes in parts, like a shape; only this app joins them back into a mark.
                if(!MeshCoreMarker.fitsParts(name,description))
                    throw new IllegalArgumentException(ui("Too long: the name can have up to 100 characters and the description up to 200."));
                List<String> parts=MapShapeShare.messages(share,marker,limit);
                if(parts.size()>MapShapeShare.MAX_MESSAGES)
                    throw new IllegalArgumentException(ui("This mark needs too many messages. Shorten the name or description.")+" ("+parts.size()+" / "+MapShapeShare.MAX_MESSAGES+")");
                SplitSend job=saveQueuedParts(s,direct?peer:"",target,0,parts);
                attachQueuedParts(s,job);
                s.splitSends.add(job);publish();tickSplit(s);
                markSent(mark,s,target,direct?peer:"",share,expires);
                nodeActionResult(ui("Mark queued for sending. Messages: ")+parts.size());
                return;
            }
            byte[] packet=((MeshtasticProtocol)s.protocol).waypointCommand(id,name,MeshCoreMarker.waypointDescription(symbol,description),lat,lon,channel,peer,MeshtasticProtocol.waypointIcon(symbol),expires/1000);
            // A Meshtastic waypoint is not a chat message: the chat gets a mark line (as MeshCore marks have),
            // with its delivery tick, so the sender sees it went out on that channel or to that contact.
            long token=s.protocol.lastRequestId();
            ChatEntry line=new ChatEntry("You",MeshCoreMarker.encode(lat,lon,name.replace('|',' '),symbol,description.replace('|',' '),share,expires),true);
            line.id=chatStore.save("mt",s.ownId,direct?-1:channel,line.sender,line.text,line.time,line.receivedAt,true,line.delivery,direct?peer:"");
            line.packetId=token;chatStore.setReferences(line.id,token,0);
            if(direct)s.directs.computeIfAbsent(peer,k->new ArrayList<>()).add(line);else s.chats.computeIfAbsent(channel,k->new ArrayList<>()).add(line);
            s.track(line,token);
            s.sendTracked(packet);markSent(mark,s,target,direct?peer:"",share,expires);publish();
            // Also as a CoT event, so ATAK users with the Meshtastic plugin see it; a long one goes in parts.
            byte[] cot=CotMarker.compress(CotMarker.event(CotMarker.uid(s.ownId,share),symbol,lat,lon,name,description,System.currentTimeMillis(),expires));
            String atak="";
            if(!tacticalMode()){}
            else if(cot.length<=CotMarker.MAX_BYTES){
                s.send(((MeshtasticProtocol)s.protocol).dataCommand(CotMarker.PORT,cot,channel,direct?peer:""));
                atak=ui("Also sent for ATAK.");
            }else if(AtakFountain.blocks(cot.length+1)<=AtakFountain.MAX_MARK_BLOCKS){
                int parts=s.sendFountain(AtakFountain.typed(AtakFountain.TYPE_COT,cot),channel,direct?peer:"");
                atak=ui("Also sent for ATAK in parts: ")+parts;
            }else atak=ui("Too long for ATAK: ")+cot.length+" bytes";
            nodeActionResult(ui("Mark sent to the Meshtastic radio. Mesh delivery is not guaranteed.")+(atak.isEmpty()?"":" "+atak));
        }catch(Exception error){nodeActionResult(ui("Could not send mark: ")+error.getMessage());}
    }
    /** Sends an overlay or geofence as up to MapShapeShare.MAX_MESSAGES paced text messages. */
    private void sendMapShape(String id,String key,int channel,String peer,int expiryMinutes){
        RadioSession s=session(key);
        if(s==null||!s.connected||s.loading||s.protocol==null){nodeActionResult(ui("Choose a connected radio"));return;}
        if(copyBlocks(s))return;
        try{
            boolean direct=peer!=null&&!peer.isEmpty();
            NodeEntry recipient=direct?s.knownNodes.get(peer):null;
            if(direct){
                if(channel!=-1||recipient==null||peer.equals(s.ownId)
                        ||(s.meshcore && !("User".equals(recipient.role)||"Room server".equals(recipient.role))))
                    throw new IllegalArgumentException(ui("Choose a messageable contact on this radio"));
            }else if(channel<0||!s.channelNames.containsKey(channel))
                throw new IllegalArgumentException(ui("Choose a reported channel or a recipient"));
            else if(!s.trustedForUpdates(channel))
                throw new IllegalArgumentException(ui("Map items can be sent only to a private channel or a contact"));
            JSONObject item=null;JSONArray items=mapData.items();for(int i=0;i<items.length();i++)if(id.equals(items.getJSONObject(i).getString("id"))){item=items.getJSONObject(i);break;}
            if(item==null||!("overlay".equals(item.optString("kind"))||"geofence".equals(item.optString("kind"))))throw new IllegalArgumentException(ui("Choose a saved overlay or geofence"));
            JSONObject geometry=item.getJSONObject("geometry");
            String share=item.optString("share","");if(share.isEmpty())share=MapShapeShare.newId();
            long expires=expiryAt(expiryMinutes);
            String data=MapShapeShare.data(item.getString("kind"),geometry.getString("type"),item.getString("title"),MapShapeShare.points(geometry),expires,item.optJSONObject("style"),item.optJSONObject("circle"));
            List<String> parts=MapShapeShare.messages(share,data,s.protocol.textLimit(direct));
            if(parts.size()>MapShapeShare.MAX_MESSAGES)
                throw new IllegalArgumentException(ui("This shape needs too many messages. Remove some points and try again.")+" ("+parts.size()+" / "+MapShapeShare.MAX_MESSAGES+")");
            SplitSend job=saveQueuedParts(s,direct?peer:"",direct?-1:channel,0,parts);
            attachQueuedParts(s,job);
            s.splitSends.add(job);publish();tickSplit(s);
            markSent(item,s,direct?-1:channel,direct?peer:"",share,expires);
            nodeActionResult(ui("Map shape queued for sending. Messages: ")+parts.size());
        }catch(Exception error){nodeActionResult(ui("Could not send map shape: ")+error.getMessage());}
    }
    /** The map item id for something a sender shared with a share id: the same on every update, and per sender. */
    static String sharedItemId(String radio,String device,String sender,String share){
        String identity=new JSONArray().put(radio).put(device).put(sender).put(share).toString();
        return "sh-"+java.util.UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8));
    }
    /**
     * Remember that an item went out by radio: the shared pin, its share id (so sending
     * again updates it for receivers), the expiry, and where it went (for a later delete).
     */
    private void markSent(JSONObject item,RadioSession s,int channel,String peer,String share,long expires){
        try{
            JSONArray targets=item.optJSONArray("sentTo");if(targets==null)targets=new JSONArray();
            String radio=s.meshcore?"mc":"mt";boolean known=false;
            for(int i=0;i<targets.length();i++){JSONObject t=targets.getJSONObject(i);
                if(radio.equals(t.optString("radio"))&&s.ownId.equals(t.optString("device"))&&t.optInt("channel",-1)==channel&&peer.equals(t.optString("peer")))known=true;}
            if(!known)targets.put(new JSONObject().put("radio",radio).put("device",s.ownId).put("channel",channel).put("peer",peer));
            item.put("sent",true).put("share",share).put("expires",expires).put("sentTo",targets);
            mapData.put(item,false);sendMapData();
        }catch(JSONException error){debug("Could not flag sent map item");}
    }
    private RadioSession connectedSession(String radio,String device){
        for(RadioSession s:sessions.values())
            if(s.connected&&!s.loading&&s.protocol!=null&&device.equals(s.ownId)&&radio.equals(s.meshcore?"mc":"mt"))return s;
        return null;
    }
    /** Deletes an item here and tells every channel or contact it was sent to; only the sender can do this. */
    private void deleteMapItemEverywhere(String id){
        try{
            JSONObject item=null;JSONArray items=mapData.items();for(int i=0;i<items.length();i++)if(id.equals(items.getJSONObject(i).getString("id"))){item=items.getJSONObject(i);break;}
            if(item==null)return;
            if(!item.optString("radio").isEmpty())throw new IllegalArgumentException(ui("Only the sender can remove this for everyone"));
            String share=item.optString("share","");JSONArray targets=item.optJSONArray("sentTo");
            if(share.isEmpty()||targets==null||targets.length()==0){mapData.delete(id);sendMapData();return;}
            List<RadioSession> radios=new ArrayList<>();
            for(int i=0;i<targets.length();i++){JSONObject t=targets.getJSONObject(i);
                RadioSession s=connectedSession(t.optString("radio"),t.optString("device"));
                if(s==null)throw new IllegalArgumentException(ui("Connect the radio it was sent from first: ")+t.optString("radio").toUpperCase(java.util.Locale.ROOT)+" "+t.optString("device"));
                if(copyBlocks(s))return;
                radios.add(s);}
            boolean mark="mark".equals(item.optString("kind"));int sent=0;
            for(int i=0;i<targets.length();i++){JSONObject t=targets.getJSONObject(i);RadioSession s=radios.get(i);
                String peer=t.optString("peer");int channel=t.optInt("channel",-1);boolean direct=!peer.isEmpty();
                if(mark&&!s.meshcore){
                    NodeEntry recipient=direct?s.knownNodes.get(peer):null;
                    if(direct&&recipient==null)throw new IllegalArgumentException(ui("Choose a messageable contact on this radio"));
                    JSONArray c=item.getJSONObject("geometry").getJSONArray("coordinates");
                    s.sendTracked(((MeshtasticProtocol)s.protocol).waypointCommand(id,item.getString("title"),"",c.getDouble(1),c.getDouble(0),direct?recipient.channel:channel,peer,0,1));
                    if(tacticalMode())s.send(((MeshtasticProtocol)s.protocol).dataCommand(CotMarker.PORT,CotMarker.compress(CotMarker.delete(CotMarker.uid(s.ownId,share),System.currentTimeMillis())),direct?recipient.channel:channel,peer));
                }else if(direct)nodeAction(s,peer,"dm",MeshCoreMarker.deleteText(share));
                else sendMessage(s,channel,MeshCoreMarker.deleteText(share));
                sent++;}
            mapData.delete(id);sendMapData();
            nodeActionResult(ui("Deleted here and removal sent. Messages: ")+sent);
        }catch(Exception error){nodeActionResult(ui("Could not remove for everyone: ")+error.getMessage());}
    }
    private int mergeSettings(JSONObject settings) throws JSONException {
        SharedPreferences preferences=getPreferences(0);
        SharedPreferences.Editor editor=preferences.edit();
        int added=0;
        Iterator<String> keys=settings.keys();
        while(keys.hasNext()) {
            String key=keys.next();
            if(preferences.contains(key)||SettingsBackup.deviceOnly(key)) continue;
            Object value=settings.get(key);
            if(value==JSONObject.NULL) continue;
            if(key.startsWith("sound_uri_") && value instanceof String) {
                try(InputStream sound=getContentResolver().openInputStream(Uri.parse((String)value))) {
                    if(sound==null) continue;
                } catch(Exception unavailable) { continue; }
            }
            if(SettingsBackup.put(editor,key,value)) added++;
        }
        if(!editor.commit())throw new JSONException("Could not save imported settings; recovery retained");
        return added;
    }
    private String nodeCsv(String radio,String id,Integer channelFilter) {
        Map<Integer,String> names=new TreeMap<>();
        for(ChatStore.SavedChannel c:chatStore.channels(radio,id)) names.put(c.index,c.name);
        StringBuilder out=new StringBuilder("radio,node_id,channel,channel_name,peer,sender,text,received_at,time,own,delivery,hops\r\n");
        for(ChatStore.Message m:chatStore.load(radio,id)) {
            if(channelFilter != null && (m.channel != channelFilter || !m.peer.isEmpty())) continue;
            String[] fields={radio,id,Integer.toString(m.channel),names.getOrDefault(m.channel,""),
                    m.peer,m.sender,m.text,Long.toString(m.receivedAt),m.time,Boolean.toString(m.own),m.delivery,Integer.toString(m.hops)};
            for(int i=0;i<fields.length;i++) {
                if(i>0) out.append(',');
                out.append('"').append(fields[i].replace("\"","\"\"")).append('"');
            }
            out.append("\r\n");
        }
        return out.toString();
    }
    private String dmCsv(String radio,String id,String peer) {
        StringBuilder out=new StringBuilder("radio,node_id,peer,sender,text,received_at,time,own,delivery,hops\r\n");
        for(ChatStore.Message m:chatStore.load(radio,id)) {
            if(!peer.equals(m.peer)) continue;
            String[] fields={radio,id,peer,m.sender,m.text,Long.toString(m.receivedAt),
                    m.time,Boolean.toString(m.own),m.delivery,Integer.toString(m.hops)};
            for(int i=0;i<fields.length;i++) {
                if(i>0) out.append(',');
                out.append('"').append(fields[i].replace("\"","\"\"")).append('"');
            }
            out.append("\r\n");
        }
        return out.toString();
    }

    private boolean radioPublishPending;
    private void configureAttempts(RadioSession s) {
        if(s.protocol instanceof MeshCoreProtocol)((MeshCoreProtocol)s.protocol).setAttempts(
                Math.max(1,Math.min(10,getPreferences(0).getInt("mc_direct_attempts",4))),
                Math.max(1,Math.min(10,getPreferences(0).getInt("mc_flood_attempts",4))));
    }
    private final Runnable radioPublisher=()->{radioPublishPending=false;publish();};
    private void publishRadioUpdate() {
        if(radioPublishPending)return;
        radioPublishPending=true;
        main.postDelayed(radioPublisher,200);
    }
    private void publish() {
        if(radioPublishPending){main.removeCallbacks(radioPublisher);radioPublishPending=false;}
        if(closing)return;
        reconcileBleState();
        updateRunningNotification();
        if (!pageReady || web == null) return;
        for(RadioSession s:sessions.values())trimChatMemory(s);
        sendContactNodes();
        try {
            selectedMc=restoreNodeDevice(selectedMc,"mc");selectedMt=restoreNodeDevice(selectedMt,"mt");
            chatLeft=resolveChatSession(chatLeft);chatRight=resolveChatSession(chatRight);
            if(!chatLeftChosen&&chatLeft.ownId.isEmpty())chatLeft=firstConnectedChatDevice(chatLeft);
            if(!chatRightChosen&&chatRight.ownId.isEmpty())chatRight=firstConnectedChatDevice(chatRight);
            Map<RadioSession,JSONObject> encoded=new java.util.IdentityHashMap<>();
            for(RadioSession s:new RadioSession[]{selectedMt,selectedMc,chatLeft,chatRight})if(!encoded.containsKey(s))encoded.put(s,sessionJson(s));
            JSONObject data = new JSONObject().put("mt",encoded.get(selectedMt)).put("mc",encoded.get(selectedMc))
                    .put("left",encoded.get(chatLeft)).put("right",encoded.get(chatRight));
            JSONObject memberConfig=new JSONObject(getPreferences(0).getString("member_config","{}"));
            data.put("memberConfig",memberConfig).put("memberLanguage",AppLanguage.language(this)).put("appLanguage",AppLanguage.language(this));
            data.put("persistentJobs",persistentJobs==null?new JSONArray():persistentJobs.jobs);
            JSONArray memberRadios=new JSONArray();
            if(memberConfig.optBoolean("enabled"))for(RadioSession s:sessions.values())if(s.connected&&!s.loading){
                if(!encoded.containsKey(s))encoded.put(s,sessionJson(s));
                memberRadios.put(encoded.get(s));
            }
            data.put("memberRadios",memberRadios);
            data.put("mcDirectAttempts",getPreferences(0).getInt("mc_direct_attempts",4)).put("mcFloodAttempts",getPreferences(0).getInt("mc_flood_attempts",4));
            data.put("multiSendEnabled",getPreferences(0).getBoolean("multi_send_enabled",false)).put("multiSendCooldownMs",multiSendCooldownRemaining());
            data.put("mtTracerouteCooldownMs",mtTracerouteAllowance.remaining(SystemClock.elapsedRealtime()));
            JSONObject nodeNames=new JSONObject();
            for(Map.Entry<String,?> entry:getPreferences(0).getAll().entrySet())if(entry.getKey().startsWith("node_name_")&&entry.getValue() instanceof String)
                nodeNames.put(entry.getKey().substring("node_name_".length()),entry.getValue());
            data.put("nodeNames",nodeNames);
            data.put("requestTimeouts",new JSONObject().put("signal",requestTimeoutSeconds("signal")).put("mtping",requestTimeoutSeconds("mtping")).put("mcping",requestTimeoutSeconds("mcping")).put("trace",requestTimeoutSeconds("trace")).put("req",requestTimeoutSeconds("req")).put("pos",requestTimeoutSeconds("pos")));
            data.put("channelObservationSeconds",channelObservationSeconds());
            data.put("messageSplitEnabled",messageSplitEnabled()).put("messageSplitIntervalSeconds",splitIntervalMs()/1000);
            try {data.put("presetMessages",new JSONArray(getPreferences(0).getString("preset_messages",new JSONArray().put(new JSONObject().put("title","Status Update").put("text","Status:\nLocation:\nNext update:")).toString())));}
            catch(JSONException ignored){data.put("presetMessages",new JSONArray());}
            data.put("connectingAvailable",connectingAvailable);
            data.put("settlingSeconds",getPreferences(0).getInt("send_settling_seconds",3));
            JSONArray myNodes = new JSONArray();
            for (ChatStore.KnownRadio item : chatStore.radios()) {
                boolean queued=pendingKnownConnections.containsKey(item.radio+":"+item.id);
                boolean connected=false,connecting=queued||pendingBleActions.containsKey("known:"+item.radio+":"+item.id);
                String usage="",battery="";
                String connectionStatus=connecting?"Waiting for Bluetooth permission or activation…":"",detectedRadio="";
                for(RadioSession s:sessions.values()) if(s.matches(item.radio,item.id)) {
                    connected|=s.connected&&!s.loading;connecting|=s.loading;
                    connectionStatus=s.state;
                    if(s.connected && item.id.equals(s.ownId)){usage=s.ownRadioUsage;battery=s.ownBattery;}
                    if(s.typeVerified&&(s.connected||s.loading))detectedRadio=s.meshcore?"mc":"mt";
                }
                if(queued)connectionStatus="Queued; waiting for the previous connection…";
                myNodes.put(new JSONObject().put("radio",item.radio).put("id",item.id)
                        .put("name",item.name).put("address",item.address)
                        .put("lastSeen",item.lastSeen)
                        .put("radioUsage",usage).put("battery",battery)
                        .put("connected",connected).put("connecting",connecting).put("connectionStatus",connectionStatus).put("detectedRadio",detectedRadio)
                        .put("unread",chatStore.hasUnread(item.radio,item.id,false))
                        .put("dmUnread",chatStore.hasUnread(item.radio,item.id,true))
                        .put("channelUnread",chatStore.hasUnreadChannel(item.radio,item.id)));
            }
            boolean canDisconnectAll=!pendingBleActions.isEmpty()||!pendingKnownConnections.isEmpty();
            for(RadioSession s:sessions.values())canDisconnectAll|=s.connected||s.loading||s.scanning;
            data.put("canDisconnectAll",canDisconnectAll);
            data.put("myNodes",myNodes).put("audioEnabled",getPreferences(0).getBoolean("message_audio",true));
            data.put("notificationSilences",notificationSilences());
            data.put("newNodeAlerts",getPreferences(0).getBoolean("new_node_alerts",true));
            data.put("bluetoothEnableChoice",bluetoothEnableChoice()).put("tacticalMode",tacticalMode()).put("tacticalMutes",tacticalMutes()).put("tacticalNight",getPreferences(0).getBoolean("tactical_night",false)).put("tacticalTracks",getPreferences(0).getBoolean("tactical_tracks",true))
                .put("mecpLanguage",getPreferences(0).getString("mecp_language",""));
            data.put("backgroundMessageNotifications",getPreferences(0).getBoolean("background_message_notifications",false))
                    .put("messageNotificationsAllowed",MessageNotifications.allowed(this));
            JSONObject sound=new JSONObject().put("mode",getPreferences(0).getString("sound_mode","separate"));
            for(String kind:new String[]{"mc","mt","dm","shared","disconnect","geofence"})
                sound.put(kind,new JSONObject().put("selected",!getPreferences(0).getString("sound_uri_"+kind,"").isEmpty())
                    .put("repeats",getPreferences(0).getInt("sound_repeats_"+kind,1)));
            data.put("sound",sound).put("geofenceAudioEnabled",getPreferences(0).getBoolean("geofence_audio",false)).put("disconnectAudioEnabled",getPreferences(0).getBoolean("disconnect_audio",true)).put("chatFontStep",getPreferences(0).getInt("chat_font_step",0))
                    .put("composerFontStep",getPreferences(0).getInt("composer_font_step",0))
                    .put("sideMcFontStep",getPreferences(0).getInt("side_mc_font_step",0))
                    .put("sideMtFontStep",getPreferences(0).getInt("side_mt_font_step",0));
            JSONArray active=new JSONArray();
            for(RadioSession s:sessions.values()) if(s.connected){
                JSONArray pathNodes=new JSONArray();
                if(!s.loading)for(NodeEntry n:s.knownNodes.values()){
                    if(n.id.equals(s.ownId))continue;
                    if(s.meshcore){
                        if(!(s.protocol instanceof MeshCoreProtocol)||!((MeshCoreProtocol)s.protocol).hasContactKey(n.id))continue;
                    }else if(!n.id.matches("![0-9a-fA-F]{8}")||"!ffffffff".equalsIgnoreCase(n.id)||"!00000000".equals(n.id))continue;
                    pathNodes.put(new JSONObject().put("id",n.id).put("name",n.name));
                }
                active.put(new JSONObject().put("key",s.key).put("radio",s.meshcore?"mc":"mt")
                        .put("id",s.ownId).put("name",s.ownName.isEmpty()?s.name:s.ownName)
                        .put("channels",s.loading?null:reportedChannels(s))
                        .put("pathNodes",pathNodes).put("loading",s.loading).put("lastTrace",s.lastTrace)
                        .put("ownLatitude",Double.isFinite(s.ownLatitude)?Double.valueOf(s.ownLatitude):null)
                        .put("ownLongitude",Double.isFinite(s.ownLongitude)?Double.valueOf(s.ownLongitude):null)
                        .put("rfLabel",sessionRfLabel(s))
                        .put("unread",hasUnread(s)).put("dmUnread",hasUnreadDm(s))
                        .put("channelUnread",hasUnreadChannel(s)));
            }
            data.put("geofenceNodes",mapData.geofenceNodeSettings());
            data.put("devices",active).put("selectedMc",selectedMc.key).put("selectedMt",selectedMt.key);
            web.evaluateJavascript("window.onRadioState(" + data.toString() + ")", null);
        } catch (JSONException error) { android.util.Log.e("OverMesh", "Could not encode radio state", error); }
    }

    private void publishScanProgress(RadioSession session) {
        if (!pageReady || web == null) return;
        web.evaluateJavascript("window.onScanProgress('" + (session.meshcore ? "mc" : "mt") +
                "'," + session.scanProgress + ")", null);
    }

    private RadioSession resolveChatSession(RadioSession current) {
        if(!current.ownId.isEmpty())for(RadioSession s:sessions.values())
            if(s.connected&&s.meshcore==current.meshcore&&s.ownId.equals(current.ownId))return s;
        return current;
    }

    private RadioSession firstConnectedChatDevice(RadioSession current) {
        for(RadioSession s:sessions.values())
            if(s.connected&&!s.ownId.isEmpty()&&s.meshcore==current.meshcore)return s;
        return current;
    }

    private RadioSession restoreNodeDevice(RadioSession current,String radio) {
        if(!current.ownId.isEmpty()||current.connected||current.loading||current.scanning)return resolveChatSession(current);
        ChatStore.KnownRadio chosen=null;
        String preferred=getPreferences(0).getString("nodes_selected_"+radio,"");
        for(ChatStore.KnownRadio saved:chatStore.radios())if(saved.radio.equals(radio)) {
            if(chosen==null)chosen=saved;
            if(saved.id.equals(preferred)){chosen=saved;break;}
        }
        if(chosen==null)return current;
        for(RadioSession s:sessions.values())if(s.ownId.equals(chosen.id)&&radio.equals(s.meshcore?"mc":"mt"))return resolveChatSession(s);
        RadioSession saved=new RadioSession(chosen.name,radio.equals("mc"));saved.ownId=chosen.id;saved.ownName=chosen.name;
        sessions.put(saved.key,saved);loadSessionHistory(saved);return saved;
    }

    private JSONArray reportedChannels(RadioSession session) throws JSONException {
        JSONArray channelsJson = new JSONArray();
        for (Map.Entry<Integer, String> entry : session.channelNames.entrySet())
            channelsJson.put(new JSONObject().put("index", entry.getKey()).put("name", entry.getValue())
                    .put("private", session.channelPrivate(entry.getKey())==null?JSONObject.NULL:session.channelPrivate(entry.getKey())));
        return channelsJson;
    }
    private JSONObject sessionJson(RadioSession session) throws JSONException {
        JSONObject obj = new JSONObject().put("radio",session.meshcore?"mc":"mt").put("name", session.name).put("state", session.loading?"Connecting…":session.state)
                .put("rfLabel",sessionRfLabel(session))
                .put("historyRevision",session.historyRevision)
                .put("connected", session.connected).put("scanning", session.scanning)
                .put("scanProgress", session.scanProgress).put("ownId",session.ownId)
                .put("ownName",session.ownName).put("key",session.key)
                .put("channelTextLimit",session.protocol==null?0:session.protocol.textLimit(false))
                .put("directTextLimit",session.protocol==null?0:session.protocol.textLimit(true))
                .put("unread",hasUnread(session)).put("loading",session.loading)
                .put("loadingStage",session.loadingStage).put("loadingNodes",session.loadingNodes).put("loadingChannels",session.loadingChannels);
        if (Double.isFinite(session.ownLatitude) && Double.isFinite(session.ownLongitude))
            obj.put("ownLatitude", session.ownLatitude).put("ownLongitude", session.ownLongitude);
        JSONArray channelsJson = reportedChannels(session);
        if(!session.connected&&!session.ownId.isEmpty()) {
            channelsJson=new JSONArray();
            for(ChatStore.SavedChannel saved:chatStore.channels(session.meshcore?"mc":"mt",session.ownId))
                channelsJson.put(new JSONObject().put("index",saved.index).put("name",saved.name));
        }
        JSONArray nodesJson = new JSONArray();
        // For nodes with no heard time: the present settings of the radio that lists them.
        String rfNow=sessionRfLabel(session);
        Map<String,String> heardSettings=session.loading?java.util.Collections.emptyMap():chatStore.heardSettings(session.meshcore?"mc":"mt",session.ownId);
        Map<String,Long> heardTimes=session.loading?java.util.Collections.emptyMap():chatStore.heardTimes(session.meshcore?"mc":"mt",session.ownId);
        Map<String,JSONObject> lastSignals=session.loading?java.util.Collections.emptyMap():chatStore.latestSignals((session.meshcore?"mc:":"")+session.ownId);
        if(!session.loading)for (NodeEntry node : session.knownNodes.values())
            {
                boolean imported=importedNode(session.ownId,node.id);
                JSONObject item = new JSONObject().put("id", node.id).put("name", node.name).put("short",session.shortNames.getOrDefault(node.id,""))
                        .put("imported",imported).put("heardSettings",heardSettings.getOrDefault(node.id,imported?"":rfNow)).put("lastHeard",heardTimes.getOrDefault(node.id,0L)).put("role", node.role).put("model", node.model).put("hops", node.hops).put("lastSignal",lastSignals.get(node.id))
                        .put("favoritePending",favoritePending(session.meshcore?"mc":"mt",session.ownId,node.id))
                        .put("ignored",!session.meshcore&&session.radioIgnored.getOrDefault(node.id,false)).put("ignorePending",node.id.equals(session.ignoreInFlight))
                        .put("roomAccess",session.roomAccess.getOrDefault(node.id,"")).put("roomLoggingIn",node.id.equals(session.roomLoginTarget))
                        .put("roomSaved",session.meshcore&&getPreferences(0).contains(roomPref("room_password:",session,node.id)))
                        .put("roomAuto",session.meshcore&&getPreferences(0).getBoolean(roomPref("room_auto:",session,node.id),false))
                        .put("favorite", getPreferences(0).getBoolean("radio_favorite:"+(session.meshcore ? "mc:" : "mt:") + session.ownId + ":" + node.id, false));
                if (Double.isFinite(node.latitude) && Double.isFinite(node.longitude))
                    item.put("latitude", node.latitude).put("longitude", node.longitude);
                nodesJson.put(item);
            }
        if(!session.ownId.isEmpty()&&!session.knownNodes.containsKey(session.ownId)){
            nodesJson.put(new JSONObject().put("id",session.ownId).put("name",session.ownName).put("role","Own radio")
                .put("ownRadio",true).put("heardSettings",rfNow).put("hops",-1).put("lastHeard",0).put("savedOnly",!session.connected)
                .put("favorite",getPreferences(0).getBoolean("own_favorite:"+session.ownId,false))
                .put("ownStats",session.ownBattery+" · "+session.ownRadioUsage));
        }
        // Browse saved discoveries without making them live radio contacts or send targets.
        String radio=session.meshcore?"mc":"mt";
        if(!session.loading)try(Cursor c=chatStore.getReadableDatabase().rawQuery("SELECT id,name,role,lat,lon FROM map_nodes WHERE radio=? AND device=?",new String[]{radio,session.ownId})) {
            while(c.moveToNext()) {
                String id=c.getString(0);if(session.knownNodes.containsKey(id))continue;
                JSONObject item=new JSONObject().put("id",id).put("name",c.getString(1)).put("role",c.getString(2))
                        .put("model","").put("hops",-1).put("savedOnly",true).put("heardSettings",heardSettings.getOrDefault(id,importedNode(session.ownId,id)?"":rfNow)).put("lastSignal",lastSignals.get(id))
                        .put("lastHeard",heardTimes.getOrDefault(id,0L))
                        .put("favoritePending",favoritePending(radio,session.ownId,id))
                        .put("favorite",getPreferences(0).getBoolean("radio_favorite:"+radio+":"+session.ownId+":"+id,false));
                if(!c.isNull(3)&&!c.isNull(4))item.put("latitude",c.getDouble(3)).put("longitude",c.getDouble(4));
                nodesJson.put(item);
            }
        }
        obj.put("channels", channelsJson).put("nodes", nodesJson).put("lastTrace",session.lastTrace==null?JSONObject.NULL:session.lastTrace);
        obj.put("historyUnread",new JSONObject(chatStore.unreadConversations(session.meshcore?"mc":"mt",session.ownId)));
        JSONObject directsJson = new JSONObject();
        boolean dmUnread=false;
        for (Map.Entry<String, List<ChatEntry>> conversation : session.directs.entrySet()) {
            JSONArray messages = new JSONArray();
            for (ChatEntry chat : conversation.getValue()) {
                if(chat.unread) dmUnread=true;
                messages.put(new JSONObject()
                    .put("id", chat.id).put("reaction",chat.reaction).put("packetId",chat.packetId).put("replyId",chat.replyId).put("sender", chat.sender).put("senderName", session.knownNodes.containsKey(chat.sender) ? session.knownNodes.get(chat.sender).name : chat.sender).put("text", chat.text)
                    .put("time", chat.time).put("receivedAt",chat.receivedAt)
                    .put("own", chat.own).put("delivery", chat.delivery).put("unread",chat.unread).put("hops",chat.hops).put("heardRepeats",chat.heardRepeats).put("paths",new JSONArray(chat.paths)).put("via",chat.via));
            }
            directsJson.put(conversation.getKey(), messages);
        }
        JSONObject peerNames=new JSONObject();
        for(String peer:session.directs.keySet())peerNames.put(peer,getPreferences(0).getString(
                "contact_name:"+(session.meshcore?"mc":"mt")+":"+session.ownId+":"+peer,peer));
        obj.put("directs", directsJson).put("dmUnread",hasUnreadDm(session)).put("peerNames",peerNames);
        JSONObject conversations = new JSONObject();
        for (Map.Entry<Integer, List<ChatEntry>> entry : session.chats.entrySet()) {
            JSONArray messages = new JSONArray();
            for (ChatEntry chat : entry.getValue())
                messages.put(new JSONObject().put("id", chat.id).put("channel", entry.getKey())
                        .put("reaction",chat.reaction).put("packetId",chat.packetId).put("replyId",chat.replyId).put("sender", chat.sender).put("senderName",session.knownNodes.containsKey(chat.sender)?
                                session.knownNodes.get(chat.sender).name:chat.sender)
                        .put("text", chat.text).put("time", chat.time)
                        .put("receivedAt",chat.receivedAt).put("own", chat.own)
                        .put("delivery", chat.delivery).put("unread",chat.unread).put("hops",chat.hops).put("heardRepeats",chat.heardRepeats).put("paths",new JSONArray(chat.paths)).put("via",chat.via));
            conversations.put(String.valueOf(entry.getKey()), messages);
        }
        return obj.put("chats", conversations);
    }
    /** Nodes saved without settings by earlier versions get those of the radio that heard them. */
    private void fillReceptionSettings(){
        try{for(ChatStore.KnownRadio known:chatStore.radios())
            chatStore.recordReceptionSettings(known.radio,known.id,getPreferences(0).getString("radio_rf:"+known.radio+":"+known.id,""),0);
        }catch(Exception error){debug("Cannot fill node settings: "+error.getClass().getSimpleName());}
    }
    private String sessionRfLabel(RadioSession session){return session.rfLabel.isEmpty()&&!session.ownId.isEmpty()?getPreferences(0).getString("radio_rf:"+(session.meshcore?"mc":"mt")+":"+session.ownId,""):session.rfLabel;}
    private boolean hasUnreadDm(RadioSession session) {
        return !session.ownId.isEmpty()&&chatStore.hasUnread(session.meshcore?"mc":"mt",session.ownId,true);
    }
    private boolean hasUnread(RadioSession session) {
        if(hasUnreadDm(session)) return true;
        return hasUnreadChannel(session);
    }
    private boolean hasUnreadChannel(RadioSession session) {
        return !session.ownId.isEmpty()&&chatStore.hasUnreadChannel(session.meshcore?"mc":"mt",session.ownId);
    }

    private void sendReaction(String key,long messageId,String number) {
        RadioSession s=sessions.get(key);
        if(s==null||s.meshcore||!s.connected||s.loading||s.protocol==null){nodeActionResult(ui("Connect the corresponding Meshtastic radio first"));return;}
        ChatStore.Message original=chatStore.message("mt",s.ownId,messageId);
        if(original==null||original.reaction||original.packetId==0){nodeActionResult(ui("Original packet reference unavailable for this message"));return;}
        if(copyBlocks(s))return;
        int channel=original.channel;
        if(!original.peer.isEmpty()) {
            NodeEntry contact=s.knownNodes.get(original.peer);
            if(contact==null){nodeActionResult(ui("Wait for this contact to load"));return;}
            channel=contact.channel;
        } else if(!s.channelNames.containsKey(channel)){nodeActionResult(ui("Wait for this channel to load"));return;}
        try {
            byte[] payload=s.protocol.sendReaction(original.peer,channel,number,original.packetId);
            ChatEntry entry=new ChatEntry("You",number,true);entry.reaction=true;entry.replyId=original.packetId;entry.packetId=s.protocol.lastRequestId();
            entry.id=chatStore.save("mt",s.ownId,original.channel,"You",number,entry.time,entry.receivedAt,true,entry.delivery,original.peer);
            chatStore.setReferences(entry.id,entry.packetId,entry.replyId);chatStore.setReaction(entry.id,true);
            if(original.peer.isEmpty())s.chats.computeIfAbsent(channel,ignored->new ArrayList<>()).add(entry);
            else s.directs.computeIfAbsent(original.peer,ignored->new ArrayList<>()).add(entry);
            s.track(entry,entry.packetId);s.sendTracked(payload);publish();
        } catch(IllegalArgumentException error){nodeActionResult(error.getMessage());}
    }
    private void sendMessage(RadioSession session,int channel,String text) {sendMessage(session,channel,text,0);}
    private void sendMessage(RadioSession session, int channel, String text,long replyId) {
        if (session == null) return;
        if (!session.connected || session.protocol == null) { nodeActionResult(ui("Connect the radio first")); return; }
        if (session.ownId.isEmpty() || session.loading) { nodeActionResult(ui("Wait for the radio to finish loading")); return; }
        if (!session.channelNames.containsKey(channel)) { nodeActionResult(ui("Wait for this radio's channel names")); return; }
        text = text == null ? "" : text.trim();
        if (text.isEmpty()||copyBlocks(session)) return;
        if(text.getBytes(StandardCharsets.UTF_8).length>session.protocol.textLimit(false)) {
            startSplit(session,"",channel,text,replyId);return;
        }
        try {
            byte[] payload = session.protocol.sendChannelReply(channel, text,replyId);
            ChatEntry entry = new ChatEntry("You", text, true);
            entry.id = chatStore.save(session.meshcore ? "mc" : "mt", session.ownId, channel, entry.sender,
                    entry.text, entry.time, entry.receivedAt, entry.own, entry.delivery, "");
            entry.packetId=session.meshcore?0:session.protocol.lastRequestId();entry.replyId=replyId;chatStore.setReferences(entry.id,entry.packetId,replyId);
            entry.heardRepeats=session.protocol.tracksRepeats(session.protocol.lastRequestId())?0:-1;
            chatStore.setHeardRepeats(entry.id,entry.heardRepeats);
            session.chats.computeIfAbsent(channel, ignored -> new ArrayList<>()).add(entry);
            session.track(entry,session.protocol.lastRequestId());
            session.sendTracked(payload);
            composeQueued(session,"",text);
            mecpToAtak(session,channel,"",text);
            publish();
        } catch (IllegalArgumentException error) { nodeActionResult(error.getMessage()); }
    }

    /** English MECP code texts (downloaded ones first, else those built into the page), for ATAK. */
    private JSONObject mecpEnglish;
    private String mecpEnglish(String code){
        try{
            if(mecpPacks!=null)return mecpPacks.getJSONObject("packs").getJSONObject("en").getJSONObject("codes").optString(code,code);
            if(mecpEnglish==null){
                try(InputStream input=getAssets().open("mecp-codes.js")){
                    ByteArrayOutputStream data=new ByteArrayOutputStream();byte[] buffer=new byte[8192];int n;
                    while((n=input.read(buffer))!=-1)data.write(buffer,0,n);
                    String js=new String(data.toByteArray(),StandardCharsets.UTF_8);
                    int start=js.indexOf("const MECP_BUNDLED=")+"const MECP_BUNDLED=".length(),end=js.lastIndexOf(';');
                    mecpEnglish=new JSONObject(js.substring(start,end)).getJSONObject("packs").getJSONObject("en").getJSONObject("codes");
                }
            }
            return mecpEnglish.optString(code,code);
        }catch(Exception error){return code;}
    }
    private static final String[] MECP_PRIORITY={"MAYDAY","URGENT","SAFETY","ROUTINE"};
    private static final int[] MECP_ARGB={0xFFF85149,0xFFF0883E,0xFFD29922,0xFF58A6FF};
    /**
     * With Tactical mode on, an MECP message with a position sent over Meshtastic also goes to ATAK
     * users (Meshtastic ATAK plugin) as a marker in the priority's colour, titled in English.
     */
    private void mecpToAtak(RadioSession s,int channel,String peer,String text){
        if(s==null||s.meshcore||!tacticalMode())return;
        Mecp message=Mecp.parse(text);
        if(message==null||!message.hasPosition)return;
        StringBuilder title=new StringBuilder(MECP_PRIORITY[message.severity]).append(":");
        for(int i=0;i<message.codes.length;i++)title.append(i==0?" ":", ").append(mecpEnglish(message.codes[i]));
        long now=System.currentTimeMillis();
        String uid=CotMarker.uid(s.ownId,"mecp-"+java.util.UUID.nameUUIDFromBytes(text.getBytes(StandardCharsets.UTF_8)).toString().substring(0,8));
        byte[] cot=CotMarker.compress(CotMarker.colouredEvent(uid,MECP_ARGB[message.severity],message.latitude,message.longitude,
                title.length()>120?title.substring(0,120):title.toString(),text,now,now+MECP_MARK_MS));
        try{
            if(cot.length<=CotMarker.MAX_BYTES)s.send(((MeshtasticProtocol)s.protocol).dataCommand(CotMarker.PORT,cot,channel,peer));
            else if(AtakFountain.blocks(cot.length+1)<=AtakFountain.MAX_MARK_BLOCKS)s.sendFountain(AtakFountain.typed(AtakFountain.TYPE_COT,cot),channel,peer);
        }catch(Exception error){debug("MECP copy for ATAK not sent: "+error.getMessage());}
    }

    /** The name saved on the phone for a node the radio may no longer list, or its id. */
    private String savedNodeName(RadioSession session, String id) {
        String name = chatStore.savedNodeName(session.meshcore ? "mc" : "mt", session.ownId, id);
        return name.isEmpty() ? id : name;
    }
    private void nodeAction(RadioSession session, String id, String action, String text) {
        if (session == null || id == null || action == null) return;
        if(action.equals("ignore")||action.equals("unignore")){setNodeIgnoredOnRadio(session,id,action.equals("ignore"));return;}
        debug(session.key+" node action="+action+" target="+id);
        if("map".equals(action)){
            if(pageReady)web.evaluateJavascript("window.openMapNode("+JSONObject.quote(session.meshcore?"mc":"mt")+","+JSONObject.quote(id)+","+JSONObject.quote(session.ownId)+")",null);
            return;
        }
        if(!"share".equals(action)&&copyBlocks(session))return;
        if("signal".equals(action)) {
            String refused=SignalQuality.refusal(!session.meshcore&&session.connected,session.loading||session.ownId.isEmpty(),
                    session.knownNodes.containsKey(id)||chatStore.nodeListed("mt",session.ownId,id));
            if(!refused.isEmpty()) {session.signalNotice(id,refused,false);return;}
            if(session.pendingSignal!=0){
                if(id.equals(session.signalTarget))session.signalNotice(id,"Request already sent. Waiting for response…",true);
                else if(pageReady)web.evaluateJavascript("window.onSignalRequestResult("+JSONObject.quote(session.key)+","+JSONObject.quote(id)+",'Another Signal Quality request is pending on this radio. Wait for its result.',false)",null);
                return;
            }
        }
        if (session.ownId.isEmpty() || session.loading) { nodeActionResult(ui("Wait for the radio to finish loading")); return; }
        NodeEntry listed = session.knownNodes.get(id);
        // Statistics may also be asked from a node saved on the phone that the radio no longer lists.
        // Channel 0 lets the radio use the channel it knows for that node, or else its primary one.
        NodeEntry entry = listed == null && "signal".equals(action)
                ? new NodeEntry(id, savedNodeName(session, id), "", "", 0, -1, Double.NaN, Double.NaN) : listed;
        if (entry == null || !session.connected) { nodeActionResult(ui("Connect the radio and reload this contact first")); return; }
        String key = (session.meshcore ? "mc:" : "mt:") + session.ownId + ":" + id;
        try {
            if ("favorite".equals(action)) {
                if(!session.radioFavorites.containsKey(id)){nodeActionResult(ui("Wait for the radio's favorite state to load"));return;}
                if(id.equals(session.favoriteInFlight)){nodeActionResult(ui("Wait for this favorite update to finish"));return;}
                SharedPreferences prefs=getPreferences(0);
                String pending=prefs.getString("favorite_pending:"+key,"");
                boolean next=pending.isEmpty()?!session.radioFavorites.get(id):!pending.endsWith(":true");
                String intent=prefs.getString("favorite_intent:"+(session.meshcore?"mc:":"mt:")+id,"");
                prefs.edit().putString("favorite_pending:"+key,java.util.UUID.randomUUID()+":"+next)
                    .putString("favorite_seen:"+key,intent).putBoolean("favorite_migrated:"+key,true).apply();
                session.favoritePumpAt=0;pumpFavorites(session);
                publish();nodeActionResult(ui("Favorite change queued; waiting for radio confirmation."));return;
            }
            if ("share".equals(action)) {
                int generation=session.generation;
                nodeContacts().share(session.protocol.shareContact(id),()->{
                    if(session.generation!=generation){nodeActionResult(ui("Connection changed. Open the node again."));return;}
                    nodeAction(session,id,"share-zero","");
                });return;
            }
            if ("dm".equals(action) && (text == null || text.trim().isEmpty())) {
                nodeActionResult(ui("Enter a direct message first")); return;
            }
            if("dm".equals(action)&&text.getBytes(StandardCharsets.UTF_8).length>session.protocol.textLimit(true)) {
                startSplit(session,id,-1,text,0);return;
            }
            if (session.meshcore && "req".equals(action) &&
                    !(entry.role.equals("Repeater") || entry.role.equals("Sensor") || entry.role.equals("Room server"))) {
                nodeActionResult(ui("Status requests are for MeshCore repeaters, room servers and sensors")); return;
            }
            if("login".equals(action)) {
                if(!session.meshcore||!entry.role.equals("Room server"))throw new IllegalArgumentException(ui("Log in is for MeshCore room servers"));
                if(!session.roomLoginTarget.isEmpty()&&!session.roomLoginTarget.equals(id))throw new IllegalArgumentException(ui("Wait for the current room login to finish"));
            }
            boolean isTrace="tr".equals(action)||"trace-path".equals(action)||"ping".equals(action);
            boolean mtTrace=!session.meshcore&&"tr".equals(action);
            long traceWait=mtTracerouteAllowance.remaining(SystemClock.elapsedRealtime());
            if(mtTrace&&traceWait>0){nodeActionResult(ui("Meshtastic traceroute is available again in ")+((traceWait+999)/1000)+ui(" seconds. All destinations share this 30-second cooldown."));return;}
            if(isTrace&&session.meshcore&&session.pendingTrace!=0) { nodeActionResult(ui("Wait for the current trace to finish")); return; }
            if(mtTrace&&session.ble==null&&session.usb==null&&session.tcp==null){nodeActionResult(ui("Reconnect the Meshtastic radio first"));return;}
            byte[] payload = session.protocol.nodeCommand(action, id, text == null ? "" : text, entry.channel);
            if(!session.meshcore&&("req".equals(action)||"pos".equals(action))) {
                long token=session.protocol.lastRequestId();
                session.waitForNodeReply(token,action,entry);
                try {session.sendTracked(payload);}
                catch(IllegalArgumentException error){session.finishNodeReply(token,"Write failed",error.getMessage());}
                return;
            }
            if(isTrace) {
                long token=session.protocol.lastRequestId(); int generation=session.generation;
                if(mtTrace) {
                    if(!mtTracerouteAllowance.claim(SystemClock.elapsedRealtime(),session.key,token)){session.protocol.expireRequest(token);return;}
                    session.pendingMtTraces.put(token,id);
                }
                int timeout=requestTimeoutSeconds("ping".equals(action)?"mcping":"trace");
                session.pendingTrace=token; session.traceTarget=id;session.pendingTraceKind=session.meshcore && "tr".equals(action)?"discovery":action;
                session.traceSentAt.put(token,new long[]{System.currentTimeMillis(),SystemClock.elapsedRealtime()});
                showTracePending(session,token,id,timeout);
                main.postDelayed(() -> {
                    if(session.generation!=generation) return;
                    if(mtTrace?session.pendingMtTraces.remove(token)==null:session.pendingTrace!=token)return;
                    session.protocol.expireRequest(token);if(session.pendingTrace==token)session.pendingTrace=0;
                    showTrace(session,new TraceResult(token,id,new ArrayList<>(),new ArrayList<>(),new ArrayList<>(),new ArrayList<>(),
                            "ping".equals(action)?"No Ping reply within "+timeout+" seconds. Zero-hop Ping requires a directly reachable repeater or repeating room server.":session.meshcore && "tr".equals(action)?"No Path Discovery reply within "+timeout+" seconds. The contact may be unreachable or may restrict telemetry requests.":"No trace reply within "+timeout+" seconds. The route or destination may be unavailable."));
                },timeout*1000L);
            }
            if ("dm".equals(action)) {
                ChatEntry message = new ChatEntry("You", text.trim(), true);
                message.id = chatStore.save(session.meshcore ? "mc" : "mt", session.ownId, -1, message.sender,
                        message.text, message.time, message.receivedAt, true, message.delivery, id);
                message.packetId=session.meshcore?0:session.protocol.lastRequestId();chatStore.setReferences(message.id,message.packetId,0);
                session.directs.computeIfAbsent(id, ignored -> new ArrayList<>()).add(message);
                session.track(message,session.protocol.lastRequestId());
            }
            if("signal".equals(action)) {
                session.pendingSignal=session.protocol.lastRequestId();
                session.signalDeadline=SystemClock.elapsedRealtime()+requestTimeoutSeconds("signal")*1000L;
                session.signalNotice(id,"Sending request to radio…",true);
            }
            session.sendTracked(payload);
            if("signal".equals(action)) {
                long token=session.protocol.lastRequestId();int generation=session.generation;int timeout=requestTimeoutSeconds("signal");
                main.postDelayed(()->{if(session.generation==generation&&session.pendingSignal==token) {
                    session.protocol.expireRequest(token);
                    session.signalQuality(token,id,"No response within "+timeout+" seconds. The node may be unreachable or its firmware may not support remote local-statistics requests.");
                }},timeout*1000L);
            }
            if("dm".equals(action)){composeQueued(session,id,text.trim());mecpToAtak(session,entry.channel,id,text.trim());}
            if("login".equals(action))watchRoomLogin(session,id);
            if(session.meshcore&&!isTrace&&!"dm".equals(action)) {
                long token=session.protocol.lastRequestId(); int generation=session.generation;
                main.postDelayed(() -> {if(session.generation==generation&&session.protocol.requestPending(token)) {
                    session.protocol.expireRequest(token);nodeActionResult("reset-path".equals(action)?ui("Path reset unconfirmed for ")+entry.name+ui(": no response from the radio."):ui("No response from radio to the command"),session.key);
                }},15000);
            }
            publish();
            if("reset-path".equals(action))nodeActionResult(ui("Resetting path for ")+entry.name+"…",session.key);
            else if("share-zero".equals(action))nodeActionResult(ui("Sharing contact advert with nearby radios…"),session.key);
            else if("login".equals(action))nodeActionResult(ui("Logging in to ")+entry.name+"…",session.key);
            else if(!isTrace&&!"dm".equals(action)) nodeActionResult(("signal".equals(action) ? "Node statistics request" : action.toUpperCase()) + ui(" sent to radio for ") + entry.name);
        } catch (IllegalArgumentException | ActivityNotFoundException error) {
            if(!session.meshcore&&"tr".equals(action)) {
                long token=session.protocol.lastRequestId();mtTracerouteAllowance.submissionFailed(session.key,token);
                session.pendingMtTraces.remove(token);session.traceSentAt.remove(token);session.protocol.expireRequest(token);if(session.pendingTrace==token)session.pendingTrace=0;publish();
            }
            if("signal".equals(action)){session.pendingSignal=0;session.signalNotice(id,"Error: "+error.getMessage(),false);}nodeActionResult(error.getMessage(),session.key);
        }
    }

    private void chainError(Exception error) {
        try {if(sendChain!=null)sendChain.data.put("paused",true);}catch(JSONException ignored){}
        nodeActionResult(ui("Sending paused: ")+error.getMessage());
    }
    private JSONObject chainTarget(RadioSession s,String peer,int channel,String label) throws JSONException {
        return new JSONObject().put("radio",s.meshcore?"mc":"mt").put("nodeId",s.ownId).put("peer",peer).put("channel",channel)
                .put("label",s.ownName+" → "+label);
    }
    private static final class SplitSend {
        final String peer;final int channel;final long replyId;
        double[] waypoint;
        int directReplyChannel=-1;
        String radio,nodeId;boolean retryRequested;int problemIndex=-1;String problemReason="";
        final List<ChatEntry> entries=new ArrayList<>();
        int next;long waitingSince,token;final SplitPacing pacing=new SplitPacing();
        SplitSend(String peer,int channel,long replyId){this.peer=peer;this.channel=channel;this.replyId=replyId;}
    }
    private void startSplit(RadioSession s,String peer,int channel,String text,long replyId) {
        try {
            List<String> parts=messageParts(text,s.protocol.textLimit(!peer.isEmpty()));
            SplitSend job=saveQueuedParts(s,peer,channel,replyId,parts);
            attachQueuedParts(s,job);
            s.splitSends.add(job);composeQueued(s,peer,text.trim());publish();tickSplit(s);
        }catch(Exception error){nodeActionResult(ui("Cannot split message: ")+error.getMessage());}
    }
    private SplitSend saveQueuedParts(RadioSession s,String peer,int channel,long replyId,List<String> parts){
        SplitSend job=new SplitSend(peer,channel,replyId);
        job.radio=s.meshcore?"mc":"mt";job.nodeId=s.ownId;
        for(String part:parts){
            ChatEntry entry=new ChatEntry("You",part,true);
            entry.id=chatStore.save(job.radio,s.ownId,channel,entry.sender,part,entry.time,entry.receivedAt,true,entry.delivery,peer);
            entry.replyId=replyId;chatStore.setReferences(entry.id,0,replyId);job.entries.add(entry);
        }
        return job;
    }
    private void attachQueuedParts(RadioSession s,SplitSend job){
        List<ChatEntry> history=job.peer.isEmpty()?s.chats.computeIfAbsent(job.channel,k->new ArrayList<>()):s.directs.computeIfAbsent(job.peer,k->new ArrayList<>());
        history.addAll(job.entries);
    }
    private void queueMemberMessage(String destinations,String rawText){
        queueMemberMessage(destinations,rawText,null);
    }
    private void queueMemberMessage(String destinations,String rawText,double[] location){
        String event=location==null?"onMemberSendResult":"onMemberLocationResult";
        try {
            JSONObject config=new JSONObject(getPreferences(0).getString("member_config","{}"));
            JSONArray requested=new JSONArray(destinations);
            String text=rawText.trim();
            if(location!=null){
                if(!MapData.valid(location[0],location[1]))throw new IllegalArgumentException("Invalid location");
                text=String.format(java.util.Locale.ROOT,"m:%.6f,%.6f|Location|poi",location[0],location[1]);
            }
            if(!config.optBoolean("enabled")||requested.length()!=1||text.isEmpty())throw new IllegalArgumentException();
            java.util.Set<String> people=new java.util.HashSet<>(),peers=new java.util.HashSet<>();
            JSONArray allowed=config.getJSONArray("contacts");
            for(int i=0;i<allowed.length();i++)people.add(allowed.getString(i));
            JSONArray contacts=ContactsStore.all(chatStore);
            for(int i=0;i<contacts.length();i++){
                JSONObject person=contacts.getJSONObject(i);JSONArray nodes=person.optJSONArray("nodes");
                if(!people.contains(person.optString("id"))||person.optLong("deletedAt")!=0||nodes==null)continue;
                for(int j=0;j<nodes.length();j++){JSONObject n=nodes.getJSONObject(j);peers.add(n.getString("radio")+":"+n.getString("id"));}
            }
            JSONObject dest=requested.getJSONObject(0);
            RadioSession s=chainRadio(dest);
            if(s==null||s.protocol==null||copyBlocks(s))throw new IllegalArgumentException();
            String peer=dest.optString("peer"),radio=dest.getString("radio");
            int channel=dest.getInt("channel");
            long sourceId=dest.optLong("sourceId");
            ChatEntry original=null;
            if(sourceId!=0){
                List<ChatEntry> history=peer.isEmpty()?s.chats.get(channel):s.directs.get(peer);
                if(history!=null)for(ChatEntry entry:history){
                    if(entry.id==sourceId&&entry.id>0&&!entry.own&&!entry.reaction){original=entry;break;}
                }
                if(original==null)throw new IllegalArgumentException();
            }
            if(peer.isEmpty()){
                String name=s.channelNames.get(channel);
                if(name==null)throw new IllegalArgumentException();
                if(original==null){
                    JSONArray channels=config.getJSONObject("channels").optJSONArray(radio+":"+s.ownId);
                    boolean approved=false;
                    if(channels!=null)for(int j=0;j<channels.length();j++){
                        JSONObject c=channels.getJSONObject(j);
                        if(c.getInt("index")==channel&&name.equals(c.getString("name")))approved=true;
                    }
                    if(!approved)throw new IllegalArgumentException();
                }
            }else{
                NodeEntry n=s.knownNodes.get(peer);
                if(channel!=-1||peer.equals(s.ownId))throw new IllegalArgumentException();
                if(original==null&&(!peers.contains(radio+":"+peer)||n==null))throw new IllegalArgumentException();
                if(s.meshcore){
                    if(!(s.protocol instanceof MeshCoreProtocol)||!((MeshCoreProtocol)s.protocol).hasContactKey(peer))
                        throw new IllegalArgumentException();
                    if(original==null&&!("User".equals(n.role)||"Room server".equals(n.role)))throw new IllegalArgumentException();
                }else if(!peer.matches("(?i)!(?!00000000|ffffffff)[0-9a-f]{8}"))throw new IllegalArgumentException();
            }
            long replyId=original!=null&&peer.isEmpty()?original.packetId:0;
            SplitSend job;
            android.database.sqlite.SQLiteDatabase db=chatStore.getWritableDatabase();
            db.beginTransactionNonExclusive();
            try{
                job=saveQueuedParts(s,peer,channel,replyId,messageParts(text,s.protocol.textLimit(!peer.isEmpty())));
                job.waypoint=location!=null&&!s.meshcore?location:null;
                db.setTransactionSuccessful();
            }finally{db.endTransaction();}
            if(original!=null&&!peer.isEmpty()){
                NodeEntry contact=s.knownNodes.get(peer);
                job.directReplyChannel=original.receivedChannel>=0?original.receivedChannel:contact==null?0:Math.max(0,contact.channel);
            }
            attachQueuedParts(s,job);
            s.splitSends.add(job);
            contactEvent(event,true);publish();
        }catch(Exception failure){debug("Member send rejected: "+failure.getClass().getSimpleName());contactEvent(event,false);}
    }
    private void stopSplits(RadioSession s,String reason) {
        for(SplitSend job:s.splitSends)for(int i=job.next;i<job.entries.size();i++) {
            ChatEntry entry=job.entries.get(i);entry.delivery="failed: "+reason;
            if(chatStore!=null)chatStore.setDelivery(entry.id,entry.delivery);
        }
        s.splitSends.clear();s.nextSplitSend=0;
    }
    private void tickSplit(RadioSession s) {
        if(s.splitSends.isEmpty())return;
        SplitSend job=s.splitSends.peek();
        if(job.problemIndex>=0){showSplitFailure(s,job);return;}
        if(job.next==job.entries.size()&&!job.pacing.awaitingResult&&!job.pacing.decisionRequired){s.splitSends.remove();return;}
        boolean original=s.connected&&s.protocol!=null&&job.nodeId.equals(s.ownId)&&job.radio.equals(s.meshcore?"mc":"mt");
        if(!original) {
            if(job.retryRequested) {
                for(RadioSession target:sessions.values())if(target.connected&&!target.loading&&target.protocol!=null&&job.nodeId.equals(target.ownId)&&job.radio.equals(target.meshcore?"mc":"mt")) {
                    s.splitSends.remove(job);target.splitSends.add(job);
                    for(ChatEntry entry:job.entries) {
                        List<ChatEntry> history=job.peer.isEmpty()?target.chats.computeIfAbsent(job.channel,k->new ArrayList<>()):target.directs.computeIfAbsent(job.peer,k->new ArrayList<>());
                        history.removeIf(existing->existing.id==entry.id);history.add(entry);
                    }
                    publish();break;
                }
            }else failSplit(s,job,Math.min(job.pacing.awaitingResult?job.next-1:job.next,job.entries.size()-1),"Radio disconnected. Reconnect the original radio after choosing Retry.");
            return;
        }
        long now=SystemClock.elapsedRealtime();
        ChatEntry previous=job.next>0?job.entries.get(job.next-1):null;
        boolean ready=job.pacing.ready(now,s.meshcore&&job.peer.isEmpty(),previous==null?"":previous.delivery,
            previous==null?0:previous.heardRepeats,s.protocol.automaticDeliveryPending(job.token),splitIntervalMs(),channelObservationSeconds()*1000L);
        s.nextSplitSend=Math.max(s.nextSplitSend,job.pacing.nextSend);
        if(job.pacing.decisionRequired) {
            String reason=previous.delivery.equals("sent_radio")?"unconfirmed: No repeat heard within the channel observation timeout":previous.delivery;
            failSplit(s,job,job.next-1,reason);return;
        }
        if(!ready)return;
        if(job.next==job.entries.size()){s.splitSends.remove();return;}
        if(now<s.nextSplitSend)return;
        if(sendChain!=null)for(int i=0;i<sendChain.items().length();i++) {
            JSONObject item=sendChain.items().optJSONObject(i);
            if("active".equals(item.optString("state"))&&s==chainRadio(item))return;
        }
        if(s.loading||(s.protocol instanceof MeshCoreProtocol&&((MeshCoreProtocol)s.protocol).busyForSend())) {
            if(job.waitingSince==0)job.waitingSince=now;
            if(now-job.waitingSince>=15000)failSplit(s,job,job.next,"Radio command remained busy. Reconnect the original radio before retrying.");
            return;
        }
        int sendIndex=job.next;
        try {
            ChatEntry entry=job.entries.get(job.next);
            NodeEntry contact=job.peer.isEmpty()?null:s.knownNodes.get(job.peer);
            if(!job.peer.isEmpty()&&contact==null&&job.directReplyChannel<0)throw new IllegalArgumentException("Contact is no longer loaded");
            if(job.peer.isEmpty()&&!s.channelNames.containsKey(job.channel))throw new IllegalArgumentException("Channel is no longer available");
            byte[] payload;
            if(job.waypoint!=null){
                int channel=job.peer.isEmpty()?job.channel:job.directReplyChannel>=0?job.directReplyChannel:contact.channel;
                payload=((MeshtasticProtocol)s.protocol).waypointCommand("location-"+entry.id,"Location","",job.waypoint[0],job.waypoint[1],channel,job.peer);
            }else payload=job.peer.isEmpty()?s.protocol.sendChannelReply(job.channel,entry.text,job.replyId):s.protocol.nodeCommand("dm",job.peer,entry.text,job.directReplyChannel>=0?job.directReplyChannel:contact.channel);
            long token=s.protocol.lastRequestId();entry.packetId=s.meshcore?0:token;
            chatStore.setReferences(entry.id,entry.packetId,job.replyId);
            entry.heardRepeats=s.protocol.tracksRepeats(token)?0:-1;chatStore.setHeardRepeats(entry.id,entry.heardRepeats);
            s.track(entry,token);job.next++;job.waitingSince=0;job.token=token;job.retryRequested=false;job.pacing.sent();
            s.sendTracked(payload);publish();
        }catch(Exception error){if(job.next>sendIndex)s.protocol.expireRequest(job.token);failSplit(s,job,sendIndex,String.valueOf(error.getMessage()));}
    }
    private AlertDialog splitFailureDialog;
    private void failSplit(RadioSession s,SplitSend job,int index,String reason) {
        job.problemIndex=index;job.problemReason=reason;
        ChatEntry entry=job.entries.get(index);
        entry.delivery=reason.startsWith("unconfirmed")||reason.startsWith("failed")?reason:"failed: "+reason;
        chatStore.setDelivery(entry.id,entry.delivery);publish();showSplitFailure(s,job);
    }
    private void showSplitFailure(RadioSession s,SplitSend job) {
        if(!resumed||closing||splitFailureDialog!=null)return;
        int index=job.problemIndex;ChatEntry failed=job.entries.get(index);
        LinearLayout content=vertical();content.setPadding(dp(16),dp(8),dp(16),dp(8));
        content.addView(label("Part "+(index+1)+" of "+job.entries.size()+" · "+job.radio.toUpperCase()+" · "+job.nodeId,14,Color.GRAY,false));
        TextView body=label(failed.text,17,0xffc9d1d9,false);body.setTextIsSelectable(true);content.addView(body);
        content.addView(label(job.problemReason+"\n\nRetry resends this part before continuing. Missing confirmation does not prove non-delivery; a retry may create a duplicate. If disconnected, reconnect the original radio to continue. Cancel stops the remaining parts of this message.",14,Color.GRAY,false));
        ScrollView scroll=new ScrollView(this);scroll.addView(content);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(ui("Split message needs attention")).setView(scroll).setCancelable(false)
            .setNegativeButton(ui("Cancel"),(d,w)->{
                for(int i=index+1;i<job.entries.size();i++){ChatEntry entry=job.entries.get(i);entry.delivery="failed: Remaining split parts cancelled by you";chatStore.setDelivery(entry.id,entry.delivery);}
                s.splitSends.remove(job);publish();
            }).setPositiveButton(ui("Retry"),null).create();
        splitFailureDialog=dialog;dialog.setOnDismissListener(d->splitFailureDialog=null);dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try {
                ChatEntry retry=new ChatEntry("You",failed.text,true);retry.replyId=job.replyId;
                retry.id=chatStore.save(job.radio,job.nodeId,job.channel,retry.sender,retry.text,retry.time,retry.receivedAt,true,retry.delivery,job.peer);
                chatStore.setReferences(retry.id,0,job.replyId);job.entries.set(index,retry);
                if(job.nodeId.equals(s.ownId)&&job.radio.equals(s.meshcore?"mc":"mt")) {
                    if(job.peer.isEmpty())s.chats.computeIfAbsent(job.channel,k->new ArrayList<>()).add(retry);else s.directs.computeIfAbsent(job.peer,k->new ArrayList<>()).add(retry);
                }
                job.next=index;job.waitingSince=0;job.token=0;job.problemIndex=-1;job.retryRequested=true;job.pacing.retry(SystemClock.elapsedRealtime(),splitIntervalMs());
                dialog.dismiss();publish();
            }catch(Exception error){nodeActionResult(ui("Cannot retry split part: ")+error.getMessage());}
        });
    }
    private RadioSession chainRadio(JSONObject item) {
        for(RadioSession s:sessions.values())if(s.connected&&!s.loading&&s.ownId.equals(item.optString("nodeId"))&&(s.meshcore?"mc":"mt").equals(item.optString("radio")))return s;
        return null;
    }
    private boolean chainUnfinished() {
        if(sendChain==null)return false;
        for(int i=0;i<sendChain.items().length();i++){String state=sendChain.items().optJSONObject(i).optString("state");if(state.equals("pending")||state.equals("active")||state.equals("deferred")||state.equals("unconfirmed"))return true;}
        return false;
    }
    private void chooseMultiSend() {
        if(!getPreferences(0).getBoolean("multi_send_enabled",false)){nodeActionResult(ui("Enable Send to multiple in Config first"));return;}
        if(multiSendCooldownRemaining()>0){nodeActionResult(multiSendCooldownMessage());return;}
        if(chainUnfinished()){showChain();return;}
        new MultiSendComposer().show();
    }
    private long multiSendCooldownRemaining() {
        android.content.SharedPreferences prefs=getPreferences(0);
        return SendCooldown.remaining(System.currentTimeMillis(),SystemClock.elapsedRealtime(),
                android.provider.Settings.Global.getInt(getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,-1),
                SettingsBackup.readLong(prefs,"multi_send_cooldown_wall",0),SettingsBackup.readLong(prefs,"multi_send_cooldown_elapsed",0),prefs.getInt("multi_send_cooldown_boot",-1));
    }
    private String multiSendCooldownMessage() {
        long seconds=(multiSendCooldownRemaining()+999)/1000;
        return String.format(java.util.Locale.ROOT,"Send to multiple is cooling down. Available again in %d:%02d.",seconds/60,seconds%60);
    }
    private void startMultiSendCooldown() throws IOException {
        if(!getPreferences(0).edit().putLong("multi_send_cooldown_wall",System.currentTimeMillis()+SendCooldown.DURATION_MS)
                .putLong("multi_send_cooldown_elapsed",SystemClock.elapsedRealtime()+SendCooldown.DURATION_MS)
                .putInt("multi_send_cooldown_boot",android.provider.Settings.Global.getInt(getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,-1)).commit())
            throw new IOException("Could not save the sending cooldown");
    }
    private Map<String,JSONObject> destinationSets() {
        Map<String,JSONObject> sets=new LinkedHashMap<>();
        for(Map.Entry<String,?> entry:getPreferences(0).getAll().entrySet())if(entry.getKey().startsWith("destination_set_")) {
            try{sets.put(entry.getKey(),new JSONObject(String.valueOf(entry.getValue())));}catch(JSONException ignored){}
        }
        return sets;
    }
    private void showDestinationSets() {
        LinearLayout content=vertical();
        ScrollView scroll=new ScrollView(this);scroll.addView(content);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(ui("Destination sets")).setView(scroll).setPositiveButton(ui("Close"),null).create();
        content.addView(label("Save named groups of channels and DMs. Connect their radios to create or edit destinations. Sets are included in App Backup.",14,Color.GRAY,false));
        Button create=new Button(this);create.setText(ui("Create destination set"));content.addView(create);
        for(Map.Entry<String,JSONObject> entry:destinationSets().entrySet()) {
            JSONObject set=entry.getValue();Button button=new Button(this);button.setText(set.optString("name"));content.addView(button);
            button.setOnClickListener(v->new AlertDialog.Builder(this).setTitle(set.optString("name"))
                .setItems(new String[]{"Edit destinations / name","Delete set"},(d,w)->{
                    if(w==0){dialog.dismiss();new MultiSendComposer(true,entry.getKey(),set).show();}
                    else new AlertDialog.Builder(this).setMessage(ui("Delete destination set “")+set.optString("name")+"”?").setNegativeButton(ui("Cancel"),null)
                        .setPositiveButton(ui("Delete"),(a,b)->{getPreferences(0).edit().remove(entry.getKey()).apply();dialog.dismiss();showDestinationSets();}).show();
                }).show());
        }
        create.setOnClickListener(v->{dialog.dismiss();new MultiSendComposer(true,null,null).show();});dialog.show();
    }
    private final class MultiSendComposer {
        final int panelColor=0xff161b22,fieldColor=0xff21262d,textColor=0xffc9d1d9,mutedColor=0xff8b949e,accentColor=0xffe8b04f,borderColor=0xff30363d;
        final boolean editingSet;final String setKey;final JSONObject initialSet;EditText setName;
        MultiSendComposer(){this(false,null,null);}
        MultiSendComposer(boolean editingSet,String setKey,JSONObject initialSet){this.editingSet=editingSet;this.setKey=setKey;this.initialSet=initialSet;}
        final ChainDestinations selection=new ChainDestinations();
        final List<RadioSession> radios=new ArrayList<>();
        final Map<String,Map<String,JSONObject>> choices=new LinkedHashMap<>();
        Spinner radioPicker;EditText search,message;LinearLayout list;TextView summary,error;
        android.widget.CheckBox parallel;Button channelButton,dmButton;boolean direct;
        GradientDrawable fieldBackground(){GradientDrawable shape=rounded(fieldColor);shape.setCornerRadius(dp(6));shape.setStroke(dp(1),borderColor);return shape;}
        void styleField(EditText input){input.setTextColor(textColor);input.setHintTextColor(mutedColor);input.setBackground(fieldBackground());input.setPadding(dp(10),dp(8),dp(10),dp(8));}
        void styleButton(Button button){button.setAllCaps(false);button.setTextColor(accentColor);button.setBackground(fieldBackground());button.setMinHeight(dp(40));}
        TextView heading(String title){TextView view=label(ui(title),14,accentColor,true);view.setPadding(0,dp(10),0,dp(5));return view;}
        void chooseTemplate(){
            try{
                String initial=new JSONArray().put(new JSONObject().put("title","Status Update").put("text","Status:\nLocation:\nNext update:")).toString();
                JSONArray saved=new JSONArray(getPreferences(0).getString("preset_messages",initial));
                if(saved.length()==0){error.setText(ui("No message templates saved. Add one in Config → Message Templates."));return;}
                String[] names=new String[saved.length()];
                for(int i=0;i<saved.length();i++){JSONObject item=saved.optJSONObject(i);names[i]=item==null?"Message "+(i+1):item.optString("title","Message "+(i+1));}
                new AlertDialog.Builder(MainActivity.this).setTitle(ui("Message Templates")).setItems(names,(dialog,index)->{
                    JSONObject item=saved.optJSONObject(index);String template=item==null?saved.optString(index):item.optString("text");
                    int start=Math.max(0,message.getSelectionStart()),end=Math.max(start,message.getSelectionEnd());
                    String before=message.getText().subSequence(0,start).toString(),after=message.getText().subSequence(end,message.length()).toString();
                    String insert=(before.isEmpty()||Character.isWhitespace(before.charAt(before.length()-1))?"":" ")+template+(after.isEmpty()||Character.isWhitespace(after.charAt(0))?"":" ");
                    message.getText().replace(start,end,insert);message.setSelection(start+insert.length());error.setText("");
                }).setNegativeButton(ui("Cancel"),null).show();
            }catch(JSONException failure){error.setText(ui("Could not read message templates."));}
        }
        RadioSession current(){int i=radioPicker.getSelectedItemPosition();return i>=0&&i<radios.size()?radios.get(i):null;}
        void show() {
            try {
                List<String> names=new ArrayList<>();
                for(RadioSession s:sessions.values())if(s.connected&&!s.loading&&!s.ownId.isEmpty()) {
                    radios.add(s);names.add((s.ownName.isEmpty()?s.ownId:s.ownName)+" · "+(s.meshcore?"MC":"MT")+" · "+s.ownId);
                    Map<String,JSONObject> targets=new LinkedHashMap<>();choices.put(s.key,targets);
                    for(Map.Entry<Integer,String> c:s.channelNames.entrySet())targets.put("channel:"+c.getKey(),chainTarget(s,"",c.getKey(),c.getValue()).put("display",c.getValue()));
                    List<NodeEntry> nodes=new ArrayList<>(s.knownNodes.values());nodes.sort((a,b)->a.name.compareToIgnoreCase(b.name));
                    for(NodeEntry n:nodes)if(!n.id.equals(s.ownId)&&(s.meshcore?(n.role.equals("User")||n.role.equals("Room server")):n.id.matches("![0-9a-fA-F]{8}")&&!n.id.equals("!00000000")&&!n.id.equals("!ffffffff")))
                        targets.put("dm:"+n.id,chainTarget(s,n.id,-1,n.name).put("display",n.name+" · "+n.id));
                }
                if(radios.isEmpty()){nodeActionResult(ui("Connect a radio and wait for it to finish loading"));return;}
                LinearLayout layout=vertical();layout.setBackgroundColor(panelColor);layout.setPadding(dp(16),dp(8),dp(16),dp(8));
                setName=new EditText(MainActivity.this);setName.setSingleLine(true);setName.setHint(ui("Destination set name"));styleField(setName);
                if(editingSet)layout.addView(setName);
                else {
                    Button savedSets=new Button(MainActivity.this);savedSets.setText(ui("Add saved destination set"));styleButton(savedSets);layout.addView(savedSets);
                    savedSets.setOnClickListener(v->{
                        List<JSONObject> sets=new ArrayList<>(destinationSets().values());List<String> labels=new ArrayList<>();for(JSONObject set:sets)labels.add(set.optString("name"));
                        if(sets.isEmpty()){error.setText(ui("Create a destination set in Config → Sending options first."));return;}
                        new AlertDialog.Builder(MainActivity.this).setTitle(ui("Add destination set")).setItems(labels.toArray(new String[0]),(d,w)->{
                            try{loadSet(sets.get(w));render();updateSummary();error.setText("");}catch(Exception failure){error.setText(failure.getMessage());}
                        }).setNegativeButton(ui("Cancel"),null).show();
                    });
                }
                layout.addView(heading("Select radio"));
                radioPicker=new Spinner(MainActivity.this,Spinner.MODE_DROPDOWN);
                ArrayAdapter<String> adapter=new ArrayAdapter<String>(MainActivity.this,android.R.layout.simple_spinner_item,names){
                    @Override public View getView(int position,View convertView,android.view.ViewGroup parent){TextView item=(TextView)super.getView(position,convertView,parent);item.setTextColor(textColor);item.setPadding(dp(10),dp(8),dp(10),dp(8));return item;}
                    @Override public View getDropDownView(int position,View convertView,android.view.ViewGroup parent){TextView item=(TextView)super.getDropDownView(position,convertView,parent);item.setTextColor(textColor);item.setBackgroundColor(fieldColor);item.setPadding(dp(10),dp(12),dp(10),dp(12));return item;}
                };radioPicker.setAdapter(adapter);radioPicker.setBackground(fieldBackground());layout.addView(radioPicker);
                layout.addView(heading("Select channel or DM"));
                LinearLayout types=horizontal();channelButton=new Button(MainActivity.this);channelButton.setText(ui("Channel"));dmButton=new Button(MainActivity.this);dmButton.setText(ui("DM · Select Nodes"));styleButton(channelButton);styleButton(dmButton);types.addView(channelButton,new LinearLayout.LayoutParams(0,-2,1));types.addView(dmButton,new LinearLayout.LayoutParams(0,-2,1));layout.addView(types);
                search=new EditText(MainActivity.this);search.setSingleLine(true);search.setHint(ui("Search nodes by name or ID"));styleField(search);layout.addView(search);
                list=vertical();ScrollView options=new ScrollView(MainActivity.this);options.addView(list);layout.addView(options,new LinearLayout.LayoutParams(-1,dp(200)));
                Button save=new Button(MainActivity.this);save.setText(ui("Save destinations"));styleButton(save);layout.addView(save);
                summary=label("",12,mutedColor,false);summary.setPadding(0,dp(8),0,dp(8));layout.addView(summary);
                LinearLayout messageHeading=horizontal();messageHeading.addView(heading("Message"),new LinearLayout.LayoutParams(0,-2,1));
                Button templates=new Button(MainActivity.this);templates.setText(ui("Templates"));styleButton(templates);messageHeading.addView(templates);layout.addView(messageHeading);
                message=new EditText(MainActivity.this);message.setHint(ui("Message for this chain"));message.setMinLines(2);styleField(message);layout.addView(message);
                templates.setOnClickListener(v->chooseTemplate());
                parallel=new android.widget.CheckBox(MainActivity.this);parallel.setText(ui("Send through different radios simultaneously"));parallel.setTextColor(textColor);parallel.setButtonTintList(android.content.res.ColorStateList.valueOf(accentColor));layout.addView(parallel);
                if(editingSet){messageHeading.setVisibility(View.GONE);message.setVisibility(View.GONE);parallel.setVisibility(View.GONE);}
                layout.addView(label("Save channels and DMs for each radio, then select another radio. Saved sets can be combined with manual selections.",12,mutedColor,false));
                error=new TextView(MainActivity.this);error.setTextColor(0xffff8b80);layout.addView(error);
                ScrollView scroll=new ScrollView(MainActivity.this);scroll.setFillViewport(true);scroll.addView(layout);
                AlertDialog dialog=new AlertDialog.Builder(MainActivity.this).setTitle(editingSet?ui("Destination set"):ui("Send to multiple")).setView(scroll).setNegativeButton(ui("Cancel"),null).setPositiveButton(editingSet?ui("Save set"):ui("Send Chain"),null).create();
                channelButton.setOnClickListener(v->{direct=false;render();});dmButton.setOnClickListener(v->{direct=true;render();});
                radioPicker.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> p){}public void onItemSelected(android.widget.AdapterView<?> p,View v,int position,long id){search.setText("");render();}});
                search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){render();}public void afterTextChanged(android.text.Editable e){}});
                save.setOnClickListener(v->{RadioSession s=current();if(s!=null){selection.save(s.key);error.setText("");updateSummary();}});
                dialog.setOnShowListener(d->{dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(accentColor);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(accentColor);dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{if(editingSet)saveSet(dialog);else send(dialog);});});
                if(initialSet!=null){setName.setText(initialSet.optString("name"));loadSet(initialSet);}
                render();updateSummary();dialog.show();
                if(!editingSet){persistentNativeComposer=true;dialog.setOnDismissListener(d->persistentNativeComposer=false);}
                dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            }catch(Exception failure){nodeActionResult(ui("Cannot open destination selection: ")+failure.getMessage());}
        }
        void loadSet(JSONObject set) throws Exception {
            JSONArray targets=set.getJSONArray("targets");List<String[]> resolved=new ArrayList<>();
            // Resolve everything before applying, so an unavailable radio cannot silently truncate a set.
            for(int i=0;i<targets.length();i++) {
                JSONObject target=targets.getJSONObject(i);String foundRadio=null,foundId=null;
                for(RadioSession radio:radios)for(Map.Entry<String,JSONObject> option:choices.get(radio.key).entrySet()) {
                    JSONObject current=option.getValue();
                    if(current.optString("radio").equals(target.optString("radio"))&&current.optString("nodeId").equals(target.optString("nodeId"))&&current.optString("peer").equals(target.optString("peer"))&&current.optInt("channel")==target.optInt("channel")) {foundRadio=radio.key;foundId=option.getKey();}
                }
                if(foundRadio==null)throw new IllegalArgumentException("Destination unavailable: "+target.optString("label")+". Connect its original radio and load its channels/contacts first.");
                resolved.add(new String[]{foundRadio,foundId});
            }
            if(selection.hasUnsaved())throw new IllegalArgumentException("Save your manual destinations before adding a set.");
            selection.addSaved(resolved);
        }
        void saveSet(AlertDialog dialog) {
            try {
                String name=setName.getText().toString().trim();if(name.isEmpty())throw new IllegalArgumentException("Enter a set name");
                if(selection.hasUnsaved())throw new IllegalArgumentException("Save Destinations for each edited radio first");
                JSONArray targets=new JSONArray();
                for(Map.Entry<String,java.util.Set<String>> radio:selection.snapshot().entrySet())for(String id:radio.getValue())targets.put(new JSONObject(choices.get(radio.getKey()).get(id).toString()));
                if(targets.length()==0)throw new IllegalArgumentException("Select and save at least one destination");
                for(Map.Entry<String,JSONObject> existing:destinationSets().entrySet())if(!existing.getKey().equals(setKey)&&existing.getValue().optString("name").equalsIgnoreCase(name))throw new IllegalArgumentException("Choose a different name; a set with this name already exists");
                String key=setKey==null?"destination_set_"+java.util.UUID.randomUUID():setKey;
                if(!getPreferences(0).edit().putString(key,new JSONObject().put("name",name).put("targets",targets).toString()).commit())throw new IOException("Could not save destination set");
                dialog.dismiss();showDestinationSets();
            }catch(Exception failure){error.setText(failure.getMessage());}
        }
        void render() {
            list.removeAllViews();search.setVisibility(direct?View.VISIBLE:View.GONE);channelButton.setEnabled(direct);dmButton.setEnabled(!direct);
            RadioSession s=current();if(s==null)return;
            String query=search.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);int count=0;
            for(Map.Entry<String,JSONObject> option:choices.get(s.key).entrySet()) {
                String id=option.getKey(),name=option.getValue().optString("display");
                if(id.startsWith("dm:")!=direct||(direct&&!name.toLowerCase(java.util.Locale.ROOT).contains(query)))continue;
                android.widget.CheckBox check=new android.widget.CheckBox(MainActivity.this);check.setText(name);check.setTextColor(textColor);check.setButtonTintList(android.content.res.ColorStateList.valueOf(accentColor));check.setChecked(selection.selected(s.key,id));
                check.setOnCheckedChangeListener((button,checked)->{
                    try{selection.select(s.key,id,checked);error.setText("");}
                    catch(IllegalArgumentException failure){button.setChecked(false);error.setText(failure.getMessage());}
                    updateSummary();
                });list.addView(check);count++;
            }
            if(count==0)list.addView(label(direct?"No matching nodes on this radio":"No channels reported by this radio",14,mutedColor,false));
        }
        void updateSummary() {
            StringBuilder text=new StringBuilder();int total=0;
            for(Map.Entry<String,java.util.Set<String>> radio:selection.snapshot().entrySet())for(String id:radio.getValue()) {
                JSONObject target=choices.get(radio.getKey()).get(id);total++;
                text.append("\n").append(target.optString("label")).append(id.startsWith("dm:")?" · DM":" · channel");
            }
            summary.setText(ui("Saved destinations: ")+total+" / 5"+text+(selection.hasUnsaved()?"\nUnsaved changes — press Save Destinations for each edited radio.":""));
        }
        void send(AlertDialog dialog) {
            try {
                if(!getPreferences(0).getBoolean("multi_send_enabled",false))throw new IllegalArgumentException("Enable Send to multiple in Config first");
                if(selection.hasUnsaved())throw new IllegalArgumentException("Save Destinations for each edited radio first");
                if(sendChain==null)throw new IllegalArgumentException("Sending storage is unavailable");
                if(multiSendCooldownRemaining()>0)throw new IllegalArgumentException(multiSendCooldownMessage());
                if(chainUnfinished())throw new IllegalArgumentException("Finish or cancel the existing chain first");
                if(selection.snapshot().values().stream().mapToInt(java.util.Set::size).sum()>ChainDestinations.MAX_DESTINATIONS)
                    throw new IllegalArgumentException("A chain can include at most 5 destinations.");
                String text=message.getText().toString().trim();if(text.isEmpty())throw new IllegalArgumentException("Enter a message");
                JSONArray items=new JSONArray();
                for(Map.Entry<String,java.util.Set<String>> radio:selection.snapshot().entrySet())for(String id:radio.getValue()) {
                    JSONObject target=choices.get(radio.getKey()).get(id);RadioSession s=chainRadio(target);String peer=target.optString("peer");
                    if(s==null)throw new IllegalArgumentException("Reconnect "+target.optString("label"));
                    if(peer.isEmpty()?!s.channelNames.containsKey(target.optInt("channel")):!s.knownNodes.containsKey(peer))throw new IllegalArgumentException("Destination is no longer available: "+target.optString("label"));
                    List<String> parts=messageParts(text,s.protocol.textLimit(!peer.isEmpty()));
                    for(int part=0;part<parts.size();part++)items.put(new JSONObject(target.toString()).put("text",parts.get(part)).put("part",part+1).put("parts",parts.size()).put("state","pending"));
                }
                if(items.length()==0)throw new IllegalArgumentException("Select and save at least one destination");
                JSONObject previous=sendChain.data;
                sendChain.data=SendChain.empty().put("items",items).put("originalText",text).put("concurrent",parallel.isChecked()).put("multiple",true).put("paused",false);
                try{sendChain.save();}catch(Exception failure){sendChain.data=previous;throw failure;}
                dialog.dismiss();showChain();
            }catch(Exception failure){error.setText(failure.getMessage());}
        }
    }

    private void tickChain() {
        if(sendChain==null)return;
        try {
            long now=SystemClock.elapsedRealtime();boolean changed=false,active=false;
            java.util.Set<String> busy=new java.util.HashSet<>();
            for(int i=0;i<sendChain.items().length();i++) {
                JSONObject item=sendChain.items().getJSONObject(i);RadioSession s=chainRadio(item);
                // Tracked entries retain late ACKs after an item's original timeout.
                ChatEntry entry=null;
                if(s!=null)for(ChatEntry candidate:s.trackedMessages.values())if(candidate.id==item.optLong("messageId",-1)){entry=candidate;break;}
                boolean repeatHeard=entry!=null&&item.optString("peer").isEmpty()&&entry.heardRepeats>0;
                if(entry!=null&&(repeatHeard||entry.delivery.equals("delivered")||entry.delivery.equals("delivered_verified")||entry.delivery.equals("delivered_mesh"))&&!item.optString("state").equals("complete")) {
                    boolean wasActive=item.optString("state").equals("active");
                    item.put("state","complete").put("detail",repeatHeard?"Repeat heard (not recipient delivery)":entry.delivery);changed=true;
                    if(wasActive){nextChainSend=now+chainGapMs();if(s!=null&&item.optInt("parts",1)>1)s.nextSplitSend=now+splitIntervalMs();}
                }
                if(!item.optString("state").equals("active"))continue;
                String result=entry==null?"Waiting for previous transmission window after disconnection or deletion":entry.delivery;
                if(!result.equals(item.optString("detail"))){item.put("detail",result);changed=true;}
                if(item.optString("radio").equals("mc")&&item.optString("peer").isEmpty()&&result.equals("sent_radio")&&!item.optBoolean("observationStarted")) {
                    item.put("observationStarted",true).put("deadline",now+item.optLong("observationMs"));changed=true;
                }
                boolean automatic=s!=null&&s.protocol.automaticDeliveryPending(item.optLong("token"));
                if(automatic&&s.protocol instanceof MeshCoreProtocol) {
                    long due=now+((MeshCoreProtocol)s.protocol).responseWaitMillis(item.optLong("token"));
                    if(due>item.optLong("deadline")){item.put("deadline",due);changed=true;}
                }
                boolean channel=item.optString("peer").isEmpty();
                boolean observed=entry!=null&&channel&&entry.heardRepeats>0;
                boolean advance=channel&&item.optString("radio").equals("mc")&&item.optBoolean("advanceRequested")&&result.equals("sent_radio");
                boolean terminal=result.startsWith("failed")||result.startsWith("unconfirmed")||result.equals("delivered")||result.equals("delivered_verified")||result.equals("delivered_mesh");
                // MC channel acceptance is not delivery. Observe repeats until the configured deadline.
                if(!automatic&&(terminal||observed||advance||now>=item.optLong("deadline"))) {
                    boolean success=result.equals("delivered")||result.equals("delivered_verified")||result.equals("delivered_mesh")||observed;
                    item.put("state",success?"complete":item.optBoolean("defer")?"deferred":"unconfirmed")
                        .put("detail",observed?"Repeat heard (not recipient delivery)":terminal?result:advance?"Observation ended by you; delivery unconfirmed":"No confirmation within observation window");
                    changed=true;nextChainSend=now+chainGapMs();if(s!=null&&item.optInt("parts",1)>1)s.nextSplitSend=now+splitIntervalMs();
                } else {active=true;busy.add(item.optString("radio")+":"+item.optString("nodeId"));}
            }
            if(changed)sendChain.save();
            if(sendChain.completedSuccessfully()&&!sendChain.data.optBoolean("completionNotified")) {
                startMultiSendCooldown();
                sendChain.data.put("completionNotified",true);sendChain.save();
                publish();
                new AlertDialog.Builder(this).setMessage(ui("Chain Completed Successfully\n\nSend to multiple is now paused for 5 minutes. Ordinary Chat messages remain available.")).setPositiveButton(ui("OK"),null).show();
            }
            if(multiSendCooldownRemaining()>0)return;
            if(sendChain.paused()||now<nextChainSend)return;
            try{sendChain.validateLimits();}catch(IllegalArgumentException invalid){sendChain.pause();nodeActionResult(invalid.getMessage());return;}
            if(sendChain.data.optBoolean("multiple")&&!getPreferences(0).getBoolean("multi_send_enabled",false))return;
            boolean concurrent=sendChain.data.optBoolean("concurrent")&&!sendChain.data.optBoolean("stepOnce");
            if(active&&!concurrent)return;
            for(int i=0;i<sendChain.items().length();i++) {
                JSONObject item=sendChain.items().getJSONObject(i);
                if(!item.optString("state").equals("pending"))continue;
                if(sendChain.data.optBoolean("stepOnce")&&!item.optBoolean("manualRepeat"))continue;
                String identity=item.optString("radio")+":"+item.optString("nodeId");
                if(busy.contains(identity))continue;
                RadioSession s=chainRadio(item);if(s==null){if(!concurrent)return;continue;}
                if(copying(s)){
                    String reason="Waiting for Copy Radio to finish on this radio";
                    if(!reason.equals(item.optString("detail"))){item.put("detail",reason);sendChain.save();publish();}
                    if(!concurrent)return;continue;
                }
                if(!s.splitSends.isEmpty()){if(!concurrent)return;continue;}
                if(s.protocol instanceof MeshCoreProtocol&&((MeshCoreProtocol)s.protocol).busyForSend()){
                    String reason=((MeshCoreProtocol)s.protocol).sendWaitReason();
                    if(!reason.equals(item.optString("detail"))){item.put("detail",reason);sendChain.save();debug("Sending chain: "+reason);}
                    if(!concurrent)return;continue;
                }
                if(item.optInt("parts",1)>1&&now<s.nextSplitSend){if(!concurrent)return;continue;}
                dispatchChain(s,item);busy.add(identity);if(!concurrent||sendChain.paused())return;
            }
        }catch(Exception error){chainError(error);}
    }
    private boolean messageSplitEnabled(){return getPreferences(0).getBoolean("message_split_enabled",true);}
    private int requestTimeoutSeconds(String kind){return RequestTimeouts.seconds(getPreferences(0),kind);}
    private long splitIntervalMs(){return 1000L*Math.max(1,Math.min(300,getPreferences(0).getInt("message_split_interval_seconds",5)));}
    private List<String> messageParts(String text,int limit) {
        if(!messageSplitEnabled()&&text.getBytes(StandardCharsets.UTF_8).length>limit)
            throw new IllegalArgumentException("Message Split is disabled. Shorten the message or enable Message Split in Sending options.");
        return MessageChunks.forSending(text,limit);
    }
    private int channelObservationSeconds(){return Math.max(1,Math.min(300,getPreferences(0).getInt("mc_channel_observation_seconds",5)));}
    private long chainGapMs(){return 1000L*Math.max(1,Math.min(30,getPreferences(0).getInt("send_settling_seconds",3)));}
    private void dispatchChain(RadioSession s,JSONObject item) throws Exception {
        String peer=item.getString("peer"),text=item.getString("text");int channel=item.getInt("channel");
        if(peer.isEmpty()&&!s.channelNames.containsKey(channel))return;
        NodeEntry contact=peer.isEmpty()?null:s.knownNodes.get(peer);if(!peer.isEmpty()&&contact==null)return;
        // Persist intent before issuing a command; interruption can never silently replay it.
        long observationMs=s.meshcore&&peer.isEmpty()?channelObservationSeconds()*1000L:120000L;
        sendChain.starting(item);
        item.remove("advanceRequested");item.remove("observationStarted");
        item.put("state","active").put("observationMs",observationMs).put("deadline",SystemClock.elapsedRealtime()+120000L);sendChain.save();
        try {
            long replyId=peer.isEmpty()?item.optLong("replyId"):0;
            byte[] payload=peer.isEmpty()?s.protocol.sendChannelReply(channel,text,replyId):s.protocol.nodeCommand("dm",peer,text,contact.channel);
            ChatEntry entry=new ChatEntry("You",text,true);
            entry.id=chatStore.save(s.meshcore?"mc":"mt",s.ownId,channel,entry.sender,text,entry.time,entry.receivedAt,true,entry.delivery,peer);
            long token=s.protocol.lastRequestId();entry.packetId=s.meshcore?0:token;entry.replyId=replyId;chatStore.setReferences(entry.id,entry.packetId,replyId);
            entry.heardRepeats=s.protocol.tracksRepeats(token)?0:-1;chatStore.setHeardRepeats(entry.id,entry.heardRepeats);
            item.put("messageId",entry.id).put("token",token);sendChain.save();
            if(peer.isEmpty())s.chats.computeIfAbsent(channel,k->new ArrayList<>()).add(entry);else s.directs.computeIfAbsent(peer,k->new ArrayList<>()).add(entry);
            s.track(entry,token);publish();s.sendTracked(payload);
            if(item.optInt("parts",1)>1)s.nextSplitSend=SystemClock.elapsedRealtime()+splitIntervalMs();
        }catch(Exception error){item.put("state","unconfirmed").put("detail",error.getMessage());sendChain.data.put("paused",true);sendChain.save();throw error;}
    }
    private void showChain() {
        if(sendChain==null){nodeActionResult(ui("Sending storage is unavailable"));return;}
        if(sendChain.items().length()==0) {
            new AlertDialog.Builder(this).setTitle(ui("Send to multiple"))
                .setMessage(ui("No saved sending chain."))
                .setPositiveButton(ui("New multi-send"),(d,w)->chooseMultiSend())
                .setNegativeButton(ui("Close"),null).show();return;
        }
        try {
            LinearLayout content=vertical();StringBuilder summary=new StringBuilder(sendChain.paused()?"Paused\n":"Running\n");
            for(int i=0;i<sendChain.items().length();i++) {
                JSONObject item=sendChain.items().getJSONObject(i);summary.append(i+1).append(". ").append(item.optString("label")).append(" · part ").append(item.optInt("part")).append('/').append(item.optInt("parts")).append(" · ").append(item.optString("state")).append("\n").append(item.optString("detail")).append("\n");
            }
            TextView details=new TextView(this);details.setText(summary);content.addView(details);
            LinearLayout activeBubbles=vertical();content.addView(activeBubbles);
            Button nextPart=new Button(this);nextPart.setText(ui("Send Next"));content.addView(nextPart);
            TextView information=label("i",20,Color.rgb(233,173,65),true);
            information.setGravity(Gravity.CENTER);information.setTypeface(android.graphics.Typeface.SERIF,android.graphics.Typeface.BOLD);
            information.setContentDescription("Sending controls information");information.setFocusable(true);
            android.graphics.drawable.GradientDrawable infoCircle=new android.graphics.drawable.GradientDrawable();
            infoCircle.setShape(android.graphics.drawable.GradientDrawable.OVAL);infoCircle.setColor(Color.rgb(39,48,66));infoCircle.setStroke(dp(1),Color.rgb(233,173,65));
            information.setBackground(infoCircle);LinearLayout.LayoutParams infoSize=new LinearLayout.LayoutParams(dp(36),dp(36));infoSize.setMargins(dp(6),dp(6),dp(6),dp(6));content.addView(information,infoSize);
            Button previousPart=new Button(this);previousPart.setText(ui("Send again the previous"));content.addView(previousPart);
            information.setOnClickListener(v->new AlertDialog.Builder(this).setTitle(ui("Sending controls")).setMessage(ui("Send Next ends the current MeshCore channel observation after radio acceptance, keeps the pause before the next message, and continues automatically. For MeshCore DMs and Meshtastic it resumes pending work but waits for active retries or acknowledgment timeouts; it does not cancel radio transmissions. Resending the previous part may create a duplicate and pauses afterward.")).setPositiveButton(ui("OK"),null).show());
            Button pause=new Button(this);pause.setText(sendChain.paused()?ui("Continue pending messages"):ui("Pause after this message"));content.addView(pause);
            Button retry=new Button(this);retry.setText(ui("Review unsuccessful messages"));content.addView(retry);
            Button fresh=new Button(this);fresh.setText(ui("New multi-send"));content.addView(fresh);
            Button cancelChain=new Button(this);cancelChain.setText(ui("Cancel Chain"));content.addView(cancelChain);
            content.addView(label("Cancel remaining stops queued messages only. The active message and its retries may finish. Use Stop retries to stop future MeshCore DM attempts.",14,Color.GRAY,false));
            content.addView(label("Cancel Chain removes this saved queue. Chat messages remain; transmissions already handed to a radio may finish.",14,Color.GRAY,false));
            fresh.setVisibility(sendChain.data.optBoolean("multiple")?View.VISIBLE:View.GONE);
            Button stopContinue=new Button(this);stopContinue.setText(ui("Stop retries and continue"));content.addView(stopContinue);
            Button stopLater=new Button(this);stopLater.setText(ui("Stop retries and retry later"));content.addView(stopLater);
            ScrollView scroll=new ScrollView(this);scroll.addView(content);
            AlertDialog dialog=new AlertDialog.Builder(this).setTitle(sendChain.data.optBoolean("multiple")?ui("Send to multiple · progress"):ui("Split message · progress")).setView(scroll).setPositiveButton(ui("Close"),null)
                .setNeutralButton(ui("Refresh"),(d,w)->showChain()).setNegativeButton(ui("Cancel remaining"),(d,w)->{
                    try{int cancelled=sendChain.cancelRemaining();showChain();new AlertDialog.Builder(this).setTitle(ui("Remaining messages cancelled")).setMessage(cancelled+ui(" queued messages cancelled. The current transmission and its retries may finish. Nothing already transmitted can be recalled.")).setPositiveButton(ui("OK"),null).show();}catch(Exception error){chainError(error);}
                }).create();
            pause.setOnClickListener(v->{try{sendChain.data.put("paused",!sendChain.paused()).put("stepOnce",false);sendChain.save();dialog.dismiss();showChain();}catch(Exception error){chainError(error);}});
            cancelChain.setOnClickListener(v->{
                try {
                    // Keep tracked chat entries so late delivery results still reach history.
                    for(int i=0;i<sendChain.items().length();i++) {
                        JSONObject item=sendChain.items().getJSONObject(i);
                        if(!item.optString("state").equals("active"))continue;
                        RadioSession s=chainRadio(item);
                        if(s!=null&&s.protocol instanceof MeshCoreProtocol&&!item.optString("peer").isEmpty())
                            ((MeshCoreProtocol)s.protocol).stopFutureAttempts(item.optLong("token"));
                    }
                    sendChain.cancelChain();dialog.dismiss();showChain();
                }catch(Exception error){chainError(error);}
            });
            nextPart.setOnClickListener(v->{try{sendChain.sendNext();nextPart.setEnabled(false);}catch(Exception error){chainError(error);}});
            previousPart.setOnClickListener(v->{
                JSONObject previous=sendChain.previousFinished(),original=sendChain.data;if(previous==null)return;
                try{sendChain.pause();}catch(Exception error){chainError(error);return;}
                new AlertDialog.Builder(MainActivity.this).setTitle(ui("Send again the previous part?"))
                    .setMessage(previous.optString("label")+ui(" · part ")+previous.optInt("part")+"/"+previous.optInt("parts")+"\n\n"+previous.optString("text")+ui("\n\nThis creates another message on the same radio and destination. The recipient may already have it."))
                    .setNegativeButton(ui("Cancel"),null).setPositiveButton("Send again",(d,w)->{try{if(multiSendCooldownRemaining()>0){nodeActionResult(multiSendCooldownMessage());return;}if(sendChain.data==original)sendChain.repeatPrevious(previous);}catch(Exception error){chainError(error);}}).show();
            });
            retry.setOnClickListener(v->reviewChainFailures());fresh.setOnClickListener(v->{dialog.dismiss();chooseMultiSend();});
            stopContinue.setOnClickListener(v->chooseStopChain(false));stopLater.setOnClickListener(v->chooseStopChain(true));
            dialog.show();
            main.post(new Runnable(){public void run(){
                if(closing||!dialog.isShowing())return;
                boolean manual=sendChain.data.optBoolean("stepOnce"),enabled=multiSendCooldownRemaining()==0&&(!sendChain.data.optBoolean("multiple")||getPreferences(0).getBoolean("multi_send_enabled",false));
                fresh.setEnabled(enabled);pause.setEnabled(enabled);retry.setEnabled(enabled);
                nextPart.setEnabled(enabled&&!manual&&sendChain.hasPending());previousPart.setEnabled(enabled&&!manual&&sendChain.previousFinished()!=null);
                pause.setText(sendChain.paused()?ui("Continue pending messages"):ui("Pause after this message"));
                boolean hasActive=false;for(int i=0;i<sendChain.items().length();i++)hasActive|=sendChain.items().optJSONObject(i).optString("state").equals("active");
                StringBuilder live=new StringBuilder(!hasActive&&!sendChain.hasPending()?"Finished\n":sendChain.paused()?"Paused (active transmissions may finish)\n":"Running\n");boolean canStop=false;
                activeBubbles.removeAllViews();
                if(multiSendCooldownRemaining()>0)live.append(multiSendCooldownMessage()).append('\n');
                if(manual)live.append("One manual send requested; waiting for active transmissions, pause before the next message and original radio.\n");
                for(int i=0;i<sendChain.items().length();i++) {
                    JSONObject item=sendChain.items().optJSONObject(i);String status=item.optString("state");
                    live.append(i+1).append(". ").append(item.optString("label")).append(" · part ").append(item.optInt("part")).append('/').append(item.optInt("parts")).append(" · ").append(status).append("\n");
                    if(!item.optString("detail").isEmpty())live.append(item.optString("detail")).append("\n");
                    JSONArray attempts=item.optJSONArray("attempts");
                    if(attempts!=null)for(int a=0;a<attempts.length();a++){JSONObject attempt=attempts.optJSONObject(a);live.append("  Earlier attempt ").append(a+1).append(": ").append(attempt.optString("state")).append(" · ").append(attempt.optString("detail")).append("\n");}
                    if(status.equals("pending")&&chainRadio(item)==null)live.append("Waiting for original radio to reconnect\n");
                    if(status.equals("active")) {
                        LinearLayout bubble=vertical();bubble.setPadding(dp(12),dp(10),dp(12),dp(10));
                        android.graphics.drawable.GradientDrawable background=new android.graphics.drawable.GradientDrawable();
                        background.setColor(Color.rgb(39,48,66));background.setCornerRadius(dp(14));bubble.setBackground(background);
                        bubble.addView(label(item.optString("label")+" · part "+item.optInt("part")+"/"+item.optInt("parts"),14,Color.rgb(197,160,255),true));
                        bubble.addView(label(item.optString("text"),17,Color.WHITE,false));
                        String delivery=item.optString("detail");RadioSession radio=chainRadio(item);
                        if(radio!=null)for(ChatEntry entry:radio.trackedMessages.values())if(entry.id==item.optLong("messageId",-1)) {
                            delivery=entry.delivery+(entry.heardRepeats>=0?"\nHeard repeats: "+entry.heardRepeats+" (not recipient delivery)":"");break;
                        }
                        bubble.addView(label(delivery,14,Color.LTGRAY,false));activeBubbles.addView(bubble);
                    }
                    canStop|=status.equals("active")&&item.optString("radio").equals("mc")&&!item.optString("peer").isEmpty();
                }
                details.setText(live);stopContinue.setVisibility(canStop?View.VISIBLE:View.GONE);stopLater.setVisibility(canStop?View.VISIBLE:View.GONE);
                main.postDelayed(this,250);
            }});
        }catch(Exception error){chainError(error);}
    }
    private void chooseStopChain(boolean later) {
        List<JSONObject> active=new ArrayList<>();List<String> labels=new ArrayList<>();
        for(int i=0;i<sendChain.items().length();i++){JSONObject item=sendChain.items().optJSONObject(i);if(item.optString("state").equals("active")&&item.optString("radio").equals("mc")&&!item.optString("peer").isEmpty()){active.add(item);labels.add(item.optString("label"));}}
        new AlertDialog.Builder(this).setTitle(ui("Stop future attempts for which DM?")).setItems(labels.toArray(new String[0]),(d,w)->{
            try{JSONObject item=active.get(w);RadioSession s=chainRadio(item);if(s!=null&&s.protocol instanceof MeshCoreProtocol)((MeshCoreProtocol)s.protocol).stopFutureAttempts(item.optLong("token"));item.put("defer",later);sendChain.save();}catch(Exception error){chainError(error);}
        }).setNegativeButton(ui("Cancel"),null).show();
    }
    private void reviewChainFailures() {
        List<JSONObject> failed=new ArrayList<>();List<String> labels=new ArrayList<>();
        for(int i=0;i<sendChain.items().length();i++){JSONObject item=sendChain.items().optJSONObject(i);String status=item.optString("state");if(status.equals("unconfirmed")||status.equals("deferred")){failed.add(item);labels.add(item.optString("label")+" · part "+item.optInt("part")+" · "+item.optString("detail"));}}
        boolean[] selected=new boolean[failed.size()];
        new AlertDialog.Builder(this).setTitle(ui("Choose messages to retry (duplicates are possible)"))
            .setMultiChoiceItems(labels.toArray(new String[0]),selected,(d,w,checked)->selected[w]=checked).setNegativeButton(ui("Cancel"),null)
            .setPositiveButton(ui("Resend selected"),(d,w)->{try{boolean any=false;for(int i=0;i<selected.length;i++)if(selected[i]){sendChain.retry(failed.get(i));any=true;}if(any){sendChain.data.put("paused",false).put("stepOnce",false);sendChain.save();}}catch(Exception error){chainError(error);}}).show();
    }
    private void composeQueued(RadioSession s,String peer,String text) {
        if(pageReady) web.evaluateJavascript("window.onComposeQueued("+JSONObject.quote(s.key)+","+JSONObject.quote(peer)+","+JSONObject.quote(text)+")",null);
    }
    private void copyText(String text) {
        android.content.ClipboardManager clipboard=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
        if(clipboard!=null && text!=null) clipboard.setPrimaryClip(android.content.ClipData.newPlainText(getString(R.string.app_name),text));
    }
    private void messageAction(String key,long id,String action) {
        RadioSession s=sessions.get(key);
        if(s==null||s.ownId.isEmpty()) {nodeActionResult(ui("This radio session is no longer available"));return;}
        String radio=s.meshcore?"mc":"mt";
        ChatStore.Message message=chatStore.message(radio,s.ownId,id);
        if(message==null) {nodeActionResult(ui("Message no longer exists"));return;}
        final ChatStore.Message saved=message;
        if(action.equals("delete")) {
            new AlertDialog.Builder(this).setTitle(ui("Delete this message?")).setMessage(ui("This removes only the local copy on this phone."))
                    .setNegativeButton(ui("Cancel"),null).setPositiveButton(ui("Delete"),(dialog,which)->{
                        chatStore.deleteMessage(radio,s.ownId,id);
                        for(Map.Entry<Long,ChatEntry> tracked:s.trackedMessages.entrySet())
                            if(tracked.getValue().id==id) s.protocol.expireRequest(tracked.getKey());
                        s.trackedMessages.values().removeIf(entry->entry.id==id);
                        loadSessionHistory(s);publish();
                    }).show();
        } else if(action.equals("cancel")&&saved.own) {
            for(Map.Entry<Long,ChatEntry> tracked:s.trackedMessages.entrySet()) {
                if(tracked.getValue().id==id&&s.protocol.automaticDeliveryPending(tracked.getKey())) {
                    if(s.protocol instanceof MeshCoreProtocol)((MeshCoreProtocol)s.protocol).stopFutureAttempts(tracked.getKey());
                    nodeActionResult(ui("Future retries stopped; waiting for the current attempt's response window"));
                }
            }
        } else if(action.equals("retry")&&saved.own) {
            for(Map.Entry<Long,ChatEntry> tracked:s.trackedMessages.entrySet())
                if(tracked.getValue().id==id&&s.protocol.automaticDeliveryPending(tracked.getKey())) {
                    nodeActionResult(ui("This message is still retrying. Stop retries first."));return;
                }
            if(!s.connected) {nodeActionResult(ui("Reconnect this radio before retrying"));return;}
            if(saved.peer.isEmpty()) sendMessage(s,saved.channel,saved.text,saved.replyId);
            else nodeAction(s,saved.peer,"dm",saved.text);
        }
    }
    private JSONObject traceBase(RadioSession s,long token,String target) throws JSONException {
        NodeEntry contact=s.knownNodes.get(target);
        return new JSONObject().put("key",s.key).put("radio",s.meshcore?"mc":"mt").put("device",s.ownId).put("requestId",token)
                .put("action",s.pendingTraceKind).put("target",target).put("name",contact==null||contact.name.isEmpty()?target:contact.name);
    }
    private void showTracePending(RadioSession s,long token,String target,int timeout) {
        try {
            JSONObject result=traceBase(s,token,target).put("pending",true).put("remainingMs",timeout*1000L);
            if(pageReady) web.evaluateJavascript("window.onTraceResult("+result+")",null);
        } catch(JSONException error) {nodeActionResult(ui("Could not display trace"));}
    }
    private JSONArray traceNodes(RadioSession s,List<String> ids,List<Integer> snrs) throws JSONException {
        JSONArray result=new JSONArray();
        for(int i=0;i<ids.size();i++) {
            String id=ids.get(i),name=id;
            if(id.equals(s.ownId)) name=s.ownName;
            else if(id.equals("!ffffffff")) name="Unknown hop";
            else if(s.meshcore) {
                // Discovery endpoints are contact IDs, whereas intermediate hops are short hashes.
                NodeEntry endpoint=id.length()>6?s.knownNodes.get(id):null;
                if(endpoint!=null)name=endpoint.name.isEmpty()?id:endpoint.name;
                else {
                    Map<String,String> repeaters=new LinkedHashMap<>();
                    for(NodeEntry contact:s.knownNodes.values())
                        if("Repeater".equals(contact.role))repeaters.put(contact.id,contact.name);
                    name=MeshCorePathNames.resolve(id,repeaters);
                }
            } else if(s.knownNodes.containsKey(id)&&!s.knownNodes.get(id).name.isEmpty()) name=s.knownNodes.get(id).name;
            JSONObject hop=new JSONObject().put("id",id).put("name",name);
            if(i>0 && snrs.size()==ids.size()-1 && snrs.get(i-1)!=-128) hop.put("snr",snrs.get(i-1)/4.0);
            result.put(hop);
        }
        return result;
    }
    private void showTrace(RadioSession s,TraceResult trace) {
        try {
            JSONObject result=traceBase(s,trace.requestId,trace.target).put("pending",false).put("note",trace.note)
                    .put("forward",traceNodes(s,trace.forward,trace.forwardSnr))
                    .put("backward",traceNodes(s,trace.backward,trace.backwardSnr));
            if(trace.replySnr!=null)result.put("replySnr",trace.replySnr.doubleValue());
            if(trace.replyRssi!=null)result.put("replyRssi",trace.replyRssi);
            recordTrace(s,trace.requestId,trace.target,result);
            s.lastTrace=result; publish();
            if(pageReady) web.evaluateJavascript("window.onTraceResult("+result+")",null);
        } catch(JSONException error) {nodeActionResult(ui("Could not display trace route"));}
    }
    /** Saves a finished traceroute or path discovery, answered or not. A MeshCore zero-hop Ping is not a route. */
    private void recordTrace(RadioSession s,long token,String target,JSONObject result) throws JSONException {
        long[] sent=s.traceSentAt.remove(token);
        if(sent==null||s.ownId.isEmpty()||"ping".equals(result.optString("action")))return;
        JSONObject body=new JSONObject().put("action",result.getString("action")).put("name",result.getString("name")).put("note",result.optString("note"))
                .put("forward",result.getJSONArray("forward")).put("backward",result.getJSONArray("backward"));
        for(String signal:new String[]{"replySnr","replyRssi"})if(result.has(signal))body.put(signal,result.get(signal));
        if(result.getJSONArray("forward").length()>0)body.put("ms",Math.max(0,SystemClock.elapsedRealtime()-sent[1]));
        String radio=s.meshcore?"mc":"mt",device=s.ownId,json=body.toString();
        storeRadioUpdate(()->chatStore.saveTrace(radio,device,target,sent[0],json));
    }
    private static boolean validTraceScope(String radio,String device,String peer) {
        return radio!=null&&device!=null&&peer!=null&&(radio.isEmpty()||(radio.equals("mc")||radio.equals("mt"))&&!peer.isEmpty());
    }
    /** Reads saved traceroutes off the main thread, after pending writes; an empty radio means all nodes, an empty device all of the user's radios. */
    private void sendTraceHistory(String radio,String device,String peer,long start,long end,int deleted) {
        flushRadioStorage(null);
        radioWorker.execute(()->{
            try {
                JSONObject data=new JSONObject().put("radio",radio).put("device",device).put("peer",peer).put("start",start).put("end",end).put("deleted",deleted)
                        .put("total",chatStore.traceCount(radio,device,peer,start,end)).put("rows",chatStore.traces(radio,device,peer,start,end)).put("sources",chatStore.traceSources());
                main.post(()->{if(pageReady&&!closing)web.evaluateJavascript("window.onTraceHistory("+data+")",null);});
            } catch(Exception error) {main.post(()->nodeActionResult(ui("Could not read saved traceroutes")));}
        });
    }
    private String readNotice(java.io.InputStream input) throws java.io.IOException {
        java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();byte[] buffer=new byte[8192];int count;
        while((count=input.read(buffer))!=-1)out.write(buffer,0,count);
        return new String(out.toByteArray(),java.nio.charset.StandardCharsets.UTF_8);
    }
    private void showAdvertResult(RadioSession s,String text,boolean success) {
        if(pageReady&&web!=null) web.evaluateJavascript("window.onAdvertResult("+JSONObject.quote(s.key)+","+JSONObject.quote(text)+","+success+")",null);
    }
    private static String roomAccessLabel(String access) {
        return "admin".equals(access)?"Admin":"read-only".equals(access)?"Read only":"Read and write";
    }
    private static String roomPref(String prefix,RadioSession s,String room) {return prefix+s.ownId+":"+room;}
    /** Full node id of a room post's author when exactly one loaded contact matches its key prefix, else the prefix itself. */
    private static String roomAuthor(RadioSession s,String room,String prefix) {
        if(room.startsWith(prefix))return room;
        String found="";
        for(String id:s.knownNodes.keySet())if(id.startsWith(prefix)){if(!found.isEmpty())return prefix;found=id;}
        return found.isEmpty()?prefix:found;
    }
    /** Saves the room password choice on this phone (never in backups), then logs in. */
    private void roomLogin(RadioSession session,String room,String password,boolean remember,boolean auto) {
        if(session==null)return;
        SharedPreferences.Editor edit=getPreferences(0).edit();
        if(remember)edit.putString(roomPref("room_password:",session,room),password);else edit.remove(roomPref("room_password:",session,room));
        if(remember&&auto)edit.putBoolean(roomPref("room_auto:",session,room),true);else edit.remove(roomPref("room_auto:",session,room));
        edit.apply();
        session.roomAutoLogins.remove(room);
        nodeAction(session,room,"login",password);
    }
    /** The room answers a wrong password with silence, so a missing reply is reported after the request timeout. */
    private void watchRoomLogin(RadioSession session,String room) {
        long token=SystemClock.elapsedRealtime();int generation=session.generation;
        session.roomLoginTarget=room;session.roomLoginToken=token;
        int timeout=requestTimeoutSeconds("req");
        main.postDelayed(()->{
            if(session.generation!=generation||session.roomLoginToken!=token||!room.equals(session.roomLoginTarget))return;
            session.roomLoginTarget="";session.roomLoginToken=0;
            NodeEntry entry=session.knownNodes.get(room);
            nodeActionResult(ui("No login reply from ")+(entry==null?room:entry.name)+ui(" within ")+timeout+ui(" seconds. Check the password and that the room is in range."),session.key);
            publish();nextRoomLogin(session);
        },timeout*1000L);
    }
    /** Queues automatic logins for rooms the user chose, once the radio has loaded its contacts. */
    private void queueRoomLogins(RadioSession session) {
        if(!session.meshcore)return;
        session.roomAutoLogins.clear();
        for(NodeEntry node:session.knownNodes.values())
            if("Room server".equals(node.role)&&getPreferences(0).getBoolean(roomPref("room_auto:",session,node.id),false)
                    &&getPreferences(0).contains(roomPref("room_password:",session,node.id)))session.roomAutoLogins.add(node.id);
        nextRoomLogin(session);
    }
    private void nextRoomLogin(RadioSession session) {
        if(!session.roomLoginTarget.isEmpty()||!session.connected||session.loading)return;
        String room=session.roomAutoLogins.poll();
        if(room==null)return;
        if(!session.knownNodes.containsKey(room)){nextRoomLogin(session);return;}
        int generation=session.generation;
        // A short pause keeps automatic logins from crowding the radio right after loading.
        main.postDelayed(()->{
            if(session.generation!=generation||!session.roomLoginTarget.isEmpty())return;
            if(copying(session)){ // Logs in when the copy has finished.
                session.roomAutoLogins.addFirst(room);main.postDelayed(()->{if(session.generation==generation)nextRoomLogin(session);},5000);return;
            }
            String password=getPreferences(0).getString(roomPref("room_password:",session,room),null);
            if(password==null){nextRoomLogin(session);return;}
            nodeAction(session,room,"login",password);
            if(session.roomLoginTarget.isEmpty())nextRoomLogin(session);
        },2000);
    }
    private void nodeActionResult(String text) {nodeActionResult(text,null);}
    private void nodeActionResult(String text,String key) {
        debug("Operation result: "+text);
        if (pageReady && web != null) web.evaluateJavascript("window.onNodeActionResult(" + JSONObject.quote(text) + ","+(key==null?"null":JSONObject.quote(key))+")", null);
    }

    private void disconnect(RadioSession session) {
        if (scanningSession == session) stopScanning(session, "Scan stopped");
        if (awaitingUsbSession == session) { awaitingUsbSession = null; awaitingUsb = null; }
        session.disconnect();
        chooseFallback(session);
    }
    private void chooseFallback(RadioSession ended) {
        if(ended.meshcore && selectedMc!=ended || !ended.meshcore && selectedMt!=ended) return;
        for(RadioSession candidate:sessions.values()) if(candidate!=ended && candidate.connected &&
                candidate.meshcore==ended.meshcore) {
            if(ended.meshcore) selectedMc=candidate; else selectedMt=candidate;
            return;
        }
    }

    private void buildUi() {
        LinearLayout root = vertical(); root.setBackgroundColor(0xfff5f7f4); setContentView(root);
        TextView title = label(getString(R.string.app_name), 23, DARK, true); title.setPadding(dp(16), dp(16), dp(16), dp(2)); root.addView(title);
        activeLabel = label("Meshtastic · Disconnected", 13, GREEN, false);
        activeLabel.setPadding(dp(16), 0, dp(16), dp(12)); root.addView(activeLabel);
        pages = new FrameLayout(this); root.addView(pages, new LinearLayout.LayoutParams(-1, 0, 1));
        buildConnections(); buildMessages(); buildNodes();
        LinearLayout nav = horizontal(); nav.setBackgroundColor(Color.WHITE); root.addView(nav);
        addNav(nav, "Radios", 0); addNav(nav, "Messages", 1); addNav(nav, "Nodes", 2);
    }

    private void buildConnections() {
        connectionsPage = vertical(); connectionsPage.setPadding(dp(16), dp(8), dp(16), dp(16));
        pages.addView(connectionsPage);
        connectionsPage.addView(label("Radios", 22, DARK, true));
        connectionsPage.addView(label("Connect one of each. Both can stay connected while you switch chats.", 14, DARK, false));
        mtStatus = label("Meshtastic · Disconnected", 16, GREEN, true);
        mcStatus = label("MeshCore · Disconnected", 16, GREEN, true);
        radioCard(connectionsPage, mt, mtStatus);
        radioCard(connectionsPage, mc, mcStatus);
    }

    private void radioCard(LinearLayout parent, RadioSession session, TextView statusView) {
        LinearLayout card = vertical(); card.setPadding(dp(12), dp(12), dp(12), dp(12));
        card.setBackground(rounded(Color.WHITE));
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
        cardParams.topMargin = dp(16); parent.addView(card, cardParams);
        card.addView(statusView);
        LinearLayout row = horizontal(); card.addView(row);
        Button ble = new Button(this); ble.setText(ui("Bluetooth")); row.addView(ble, new LinearLayout.LayoutParams(0, -2, 1));
        Button usb = new Button(this); usb.setText(ui("USB serial")); row.addView(usb, new LinearLayout.LayoutParams(0, -2, 1));
        ble.setOnClickListener(view -> connectBle(session));
        usb.setOnClickListener(view -> connectUsb(session));
        Button tcp = new Button(this); tcp.setText("TCP / Wi-Fi"); row.addView(tcp,new LinearLayout.LayoutParams(0,-2,1));
        tcp.setOnClickListener(view -> showTcpConnection(session));
    }

    private void buildMessages() {
        messagesPage = vertical(); messagesPage.setPadding(dp(12), dp(4), dp(12), dp(8)); pages.addView(messagesPage);
        messagesPage.addView(label("Messages", 22, DARK, true));
        LinearLayout familyRow = horizontal(); messagesPage.addView(familyRow);
        Button mtTab = new Button(this); mtTab.setText(ui("Meshtastic")); familyRow.addView(mtTab, new LinearLayout.LayoutParams(0, -2, 1));
        Button mcTab = new Button(this); mcTab.setText(ui("MeshCore")); familyRow.addView(mcTab, new LinearLayout.LayoutParams(0, -2, 1));
        mtTab.setOnClickListener(view -> select(mt)); mcTab.setOnClickListener(view -> select(mc));
        chatTitle = label("Meshtastic channels", 17, DARK, true); messagesPage.addView(chatTitle);
        channels = new Spinner(this); messagesPage.addView(channels);
        channels.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) { renderChat(); }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { renderChat(); }
        });
        chatScroll = new ScrollView(this); messagesPage.addView(chatScroll, new LinearLayout.LayoutParams(-1, 0, 1));
        chatList = vertical(); chatList.setPadding(dp(4), dp(10), dp(4), dp(10)); chatScroll.addView(chatList);
        chatHint = label("Connect a radio and select a channel to start chatting.", 13, GREEN, false);
        messagesPage.addView(chatHint);
        LinearLayout composer = horizontal(); messagesPage.addView(composer);
        compose = new EditText(this); compose.setSingleLine(true); compose.setHint(ui("Write a channel message"));
        composer.addView(compose, new LinearLayout.LayoutParams(0, -2, 1));
        Button send = new Button(this); send.setText(ui("Send")); composer.addView(send);
        send.setOnClickListener(view -> sendMessage());
        refreshChannels(0);
    }

    private void buildNodes() {
        nodesPage = vertical(); nodesPage.setPadding(dp(16), dp(8), dp(16), dp(16)); pages.addView(nodesPage);
        nodesPage.addView(label("Nodes and contacts", 22, DARK, true));
        LinearLayout row = horizontal(); nodesPage.addView(row);
        Button mtTab = new Button(this); mtTab.setText(ui("Meshtastic")); row.addView(mtTab, new LinearLayout.LayoutParams(0, -2, 1));
        Button mcTab = new Button(this); mcTab.setText(ui("MeshCore")); row.addView(mcTab, new LinearLayout.LayoutParams(0, -2, 1));
        mtTab.setOnClickListener(view -> select(mt)); mcTab.setOnClickListener(view -> select(mc));
        ScrollView scroll = new ScrollView(this); nodesPage.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        nodeText = label("Connect a radio to load nodes or contacts.", 15, DARK, false);
        nodeText.setPadding(dp(8), dp(12), dp(8), dp(8)); scroll.addView(nodeText);
    }

    private void addNav(LinearLayout row, String title, int target) {
        Button button = new Button(this); button.setText(title);
        row.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
        button.setOnClickListener(view -> showPage(target));
    }

    private void showPage(int target) {
        page = target;
        connectionsPage.setVisibility(target == 0 ? View.VISIBLE : View.GONE);
        messagesPage.setVisibility(target == 1 ? View.VISIBLE : View.GONE);
        nodesPage.setVisibility(target == 2 ? View.VISIBLE : View.GONE);
        if (target == 1) renderChat();
        if (target == 2) renderNodes();
    }

    private void select(RadioSession session) {
        selected = session;
        refreshSelected();
    }

    private void refreshSelected() {
        if (activeLabel == null) return;
        activeLabel.setText(selected.name + " · " + selected.state);
        chatTitle.setText(selected.name + " channels");
        refreshChannels(0); renderNodes();
    }

    private int selectedChannel() {
        Object item = channels == null ? null : channels.getSelectedItem();
        return item instanceof ChannelChoice ? ((ChannelChoice)item).index : 0;
    }

    private void refreshChannels(int preferred) {
        if (channels == null) return;
        int keep = selectedChannel();
        List<ChannelChoice> items = new ArrayList<>();
        for (Map.Entry<Integer, String> entry : selected.channelNames.entrySet()) items.add(new ChannelChoice(entry.getKey(), entry.getValue()));
        channels.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, items));
        int target = keep;
        for (int i = 0; i < items.size(); i++) if (items.get(i).index == target) { channels.setSelection(i); break; }
        renderChat();
    }

    private void renderChat() {
        if (chatList == null || chatHint == null) return;
        chatList.removeAllViews();
        int channel = selectedChannel();
        List<ChatEntry> entries = selected.chats.get(channel);
        if (entries == null || entries.isEmpty()) {
            chatList.addView(label("No messages on this channel yet.", 15, DARK, false));
        } else {
            for (ChatEntry entry : entries) {
                LinearLayout outer = horizontal(); outer.setGravity(entry.own ? Gravity.END : Gravity.START);
                LinearLayout.LayoutParams outerParams = new LinearLayout.LayoutParams(-1, -2);
                outerParams.bottomMargin = dp(8); chatList.addView(outer, outerParams);
                LinearLayout bubble = vertical(); bubble.setPadding(dp(12), dp(8), dp(12), dp(8));
                bubble.setBackground(rounded(entry.own ? 0xffd3eee3 : Color.WHITE));
                outer.addView(bubble, new LinearLayout.LayoutParams(-2, -2));
                bubble.addView(label(entry.sender + (entry.own ? " · " + entry.delivery : "") + "  ·  " + entry.time, 12, GREEN, true));
                bubble.addView(label(entry.text, 16, DARK, false));
            }
        }
        chatHint.setText(selected.connected ? ui("Channel ") + channel + ui(" · messages are sent through the radio") : ui("Connect ") + selected.name + ui(" on the Radios tab to send."));
        chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
    }

    private void renderNodes() {
        if (nodeText == null) return;
        StringBuilder text = new StringBuilder(selected.name).append(" · ").append(selected.knownNodes.size()).append(" entries\n\n");
        if (selected.knownNodes.isEmpty()) text.append("Connect the radio to load nodes or contacts.");
        else for (NodeEntry node : selected.knownNodes.values()) text.append(node.name).append("  ").append(node.id).append(" · ").append(node.role).append("\n");
        nodeText.setText(text.toString());
    }

    private void sendMessage() {
        if (!selected.connected || selected.protocol == null) { selected.updateStatus("Connect this radio on the Radios tab first"); return; }
        if (selected.ownId.isEmpty()) { selected.updateStatus("Waiting for radio identity"); return; }
        String text = compose.getText().toString().trim();
        if (text.isEmpty()) return;
        int channel = selectedChannel();
        try {
            byte[] payload = selected.protocol.sendChannel(channel, text);
            ChatEntry entry = new ChatEntry("You", text, true);
            entry.id = chatStore.save(selected.meshcore ? "mc" : "mt", selected.ownId, channel, entry.sender,
                    entry.text, entry.time, entry.receivedAt, entry.own, entry.delivery, "");
            selected.chats.computeIfAbsent(channel, ignored -> new ArrayList<>()).add(entry);
            selected.track(entry,selected.protocol.lastRequestId());
            selected.sendTracked(payload);
            compose.setText(""); renderChat();
        } catch (IllegalArgumentException error) { selected.updateStatus(error.getMessage()); }
    }

    private void showTcpConnection(RadioSession session) {
        String family=session.meshcore?"mc":"mt";
        LinearLayout form=vertical();form.setPadding(dp(20),dp(8),dp(20),dp(8));
        TextView help=new TextView(this);
        help.setText(ui(session.meshcore?"Enter a MeshCore TCP companion or serial bridge endpoint.":"Enter the Meshtastic radio's network address."));form.addView(help);
        EditText host=new EditText(this);host.setSingleLine(true);host.setHint(ui("Host or IP address"));
        host.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);
        host.setText(getPreferences(0).getString("tcp_host_"+family,""));form.addView(host);
        EditText port=new EditText(this);port.setSingleLine(true);port.setHint(ui("Port"));port.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        port.setText(String.valueOf(getPreferences(0).getInt("tcp_port_"+family,session.meshcore?5000:4403)));form.addView(port);
        TextView note=new TextView(this);note.setText(ui("Use a trusted local network or VPN. TCP is not encrypted."));form.addView(note);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(session.name+" · TCP / Wi-Fi").setView(form)
                .setNegativeButton(ui("Cancel"),null).setPositiveButton(ui("Connect"),null).create();
        dialog.setOnShowListener(ignored->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view->{
            try {
                TcpEndpoint endpoint=new TcpEndpoint(host.getText().toString(),Integer.parseInt(port.getText().toString().trim()));
                getPreferences(0).edit().putString("tcp_host_"+family,endpoint.host).putInt("tcp_port_"+family,endpoint.port).apply();
                dialog.dismiss();connectTcp(session,endpoint);
            }catch(IllegalArgumentException error){host.setError(ui("Enter a valid host/IP and port (1–65535)"));}
        }));
        dialog.show();
    }

    private void connectTcp(RadioSession session,TcpEndpoint endpoint) {
        session.start();
        // The saved address is transport tagged; BLE reconnect logic must not consume it.
        session.bleAddress=endpoint.address();
        final int generation=session.generation;
        session.tcp=new TcpRadio(session.meshcore,new TcpRadio.Listener(){
            @Override public void ready(){main.post(()->{if(session.generation==generation){session.tcpReached=true;session.ready();}});}
            @Override public void received(byte[] bytes){main.post(()->{
                if(session.generation!=generation)return;
                if(!session.typeVerified){
                    if(!RadioDetection.isIdentity(session.meshcore,bytes))return;
                    session.typeVerified=true;
                }
                session.receive(bytes);
            });}
            @Override public void written(byte[] bytes,boolean success,String reason){main.post(()->{if(session.generation==generation)session.written(bytes,success,reason);});}
            @Override public void failed(String reason){main.post(()->{
                if(session.generation!=generation)return;
                boolean wasConnected=session.connected&&(radioCopyUi==null||!radioCopyUi.restarting(session));
                session.markPendingUnconfirmed();session.generation++;session.close();session.loading=false;
                session.updateStatus(reason);
                if(wasConnected)showDisconnectWarning(session.ownName.isEmpty()?session.name:session.ownName);
            });}
        });
        session.updateStatus("TCP connecting: "+endpoint.host+":"+endpoint.port);
        session.tcp.connect(endpoint);
    }

    private void connectUsb(RadioSession session) {
        connectUsb(session,null);
    }
    private void connectUsb(RadioSession session,UsbSerialDriver chosen) {
        session.start();
        final int generation = session.generation;
        session.usb = new UsbRadio(this, session.meshcore, new UsbRadio.Listener() {
            @Override public void detected(boolean meshcore) { main.post(()->{if(session.generation==generation)session.detected(meshcore);}); }
            @Override public void ready() { main.post(() -> { if (session.generation == generation) session.ready(false); }); }
            @Override public void received(byte[] bytes) { main.post(() -> { if (session.generation == generation) session.receive(bytes); }); }
            @Override public void written(byte[] bytes,boolean success,String reason) { main.post(() -> {if(session.generation==generation) session.written(bytes,success,reason);}); }
            @Override public void status(String text) { main.post(() -> { if (session.generation == generation) session.updateStatus(text); }); }
        });
        List<UsbSerialDriver> drivers = session.usb.drivers();
        if (drivers.isEmpty()) { session.loading=false;session.updateStatus("No USB serial radio found"); return; }
        if(chosen!=null){openUsbDriver(session,chosen);return;}
        String[] names = new String[drivers.size()];
        for (int i = 0; i < drivers.size(); i++) names[i] = drivers.get(i).getDevice().getDeviceName();
        new AlertDialog.Builder(this).setTitle(ui("Choose ") + session.name + ui(" USB radio")).setItems(names, (dialog, which) -> {
            UsbSerialDriver driver = drivers.get(which);
            openUsbDriver(session,driver);
        }).setOnCancelListener(dialog->{session.loading=false;session.close();session.updateStatus("Connection cancelled");}).show();
    }

    private void openUsbDriver(RadioSession session,UsbSerialDriver driver) {
        for(RadioSession other:sessions.values())if(other!=session&&other.usb!=null&&(other.connected||other.loading)&&other.usbDeviceName.equals(driver.getDevice().getDeviceName())) {
            session.close();session.loading=false;session.updateStatus("USB device already in use");return;
        }
        session.usbDeviceName=driver.getDevice().getDeviceName();
        if(session.usb.hasPermission(driver.getDevice()))session.usb.connect(driver);
        else {
            if(awaitingUsbSession!=null){session.close();session.loading=false;session.updateStatus("Finish the current USB permission request first");return;}
            awaitingUsbSession=session;awaitingUsb=driver;
            PendingIntent permission=PendingIntent.getBroadcast(this,0,new Intent(USB_PERMISSION).setPackage(getPackageName()),PendingIntent.FLAG_MUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            ((UsbManager)getSystemService(USB_SERVICE)).requestPermission(driver.getDevice(),permission);
        }
    }
    private void connectAllAvailable() {
        if(connectingAvailable){nodeActionResult(ui("Discovering available radios already"));return;}
        if(awaitingUsbSession!=null){nodeActionResult(ui("Finish the current USB permission request first"));publish();return;}
        connectingAvailable=true;availableRun++;retryingAvailable=false;availableDiscoveryError="";
        expectedAvailableUsb.clear();expectedAvailableBle.clear();publish();availableUsb.clear();availableBle.clear();availableTcp.clear();
        availableUsb.addAll(com.hoho.android.usbserial.driver.UsbSerialProber.getDefaultProber().findAllDrivers((UsbManager)getSystemService(USB_SERVICE)));
        for(UsbSerialDriver driver:availableUsb)expectedAvailableUsb.put(driver.getDevice().getDeviceName(),driver);
        for(ChatStore.KnownRadio item:chatStore.radios()) {
            if(availableBleConnected(item))expectedAvailableBle.put(item.radio+":"+item.id,item);
            else if(item.address.startsWith("tcp://"))availableTcp.add(item);
        }
        connectNextAvailableUsb();
    }
    private void connectNextAvailableUsb() {
        if(!connectingAvailable)return;
        if(closing){connectingAvailable=false;return;}
        while(!availableUsb.isEmpty()) {
            UsbSerialDriver driver=availableUsb.removeFirst();RadioSession used=null;
            for(RadioSession s:sessions.values())if(s.usb!=null&&(s.connected||s.loading)&&s.usbDeviceName.equals(driver.getDevice().getDeviceName()))used=s;
            if(used!=null){if(used.loading){waitAvailableConnection(used,SystemClock.elapsedRealtime()+70000,this::connectNextAvailableUsb);return;}if(used.syncSucceeded)continue;disconnect(used);}
            RadioSession s=newConnectionSession("mt");s.knownOnly=true;connectUsb(s,driver);
            waitAvailableConnection(s,SystemClock.elapsedRealtime()+70000,this::connectNextAvailableUsb);return;
        }
        connectNextAvailableTcp();
    }
    /** Saved Wi-Fi radios, one at a time. One that cannot be reached is skipped, like a Bluetooth radio that is not found. */
    private void connectNextAvailableTcp() {
        if(!connectingAvailable)return;
        if(closing){connectingAvailable=false;return;}
        while(!availableTcp.isEmpty()) {
            ChatStore.KnownRadio item=availableTcp.removeFirst();String key=item.radio+":"+item.id;RadioSession active=null;
            for(RadioSession s:sessions.values())if((s.connected||s.loading)&&s.matches(item.radio,item.id))active=s;
            if(active!=null){
                expectedAvailableBle.put(key,item);
                if(active.loading){waitAvailableConnection(active,SystemClock.elapsedRealtime()+70000,this::connectNextAvailableTcp);return;}
                if(active.syncSucceeded)continue;
                disconnect(active);
            }
            RadioSession s=connectKnownReady(item.radio,item.id);
            if(s==null)continue;
            waitAvailableConnection(s,SystemClock.elapsedRealtime()+70000,()->{
                if(s.tcpReached||availableBleConnected(item))expectedAvailableBle.put(key,item);
                connectNextAvailableTcp();
            });
            return;
        }
        if(retryingAvailable&&availableBle.isEmpty())finishAvailableConnections();
        else if(retryingAvailable)queueBle("available",true,this::connectNextAvailableBle);
        else queueBle("available",true,this::scanAvailableBle);
    }
    private void waitAvailableConnection(RadioSession s,long deadline,Runnable next) {
        int run=availableRun;
        main.postDelayed(()->{
            if(closing||!connectingAvailable||run!=availableRun)return;
            long now=SystemClock.elapsedRealtime();
            if(s==awaitingUsbSession){waitAvailableConnection(s,now+70000,next);return;}
            // Waiting for Bluetooth permission/activation or its turn: the attempt has not started yet.
            if(pendingBleActions.containsKey("device:"+s.key)&&now<deadline){waitAvailableConnection(s,deadline,next);return;}
            // A radio still sending its data is not stuck; the session's own timeout ends a silent one.
            if(s.loading&&(now<deadline||now-s.lastConnectionActivity<60000&&now-s.loadingStartedAt<300000)){waitAvailableConnection(s,deadline,next);return;}
            if(s.loading){s.close();s.loading=false;s.connected=false;s.updateStatus("Connection timed out");}
            next.run();
        },1000);
    }
    private void scanAvailableBle() {
        if(!connectingAvailable)return;
        int run=availableRun;
        if(scanningSession!=null)stopScanning(scanningSession,"Scan stopped");
        BluetoothManager manager=(BluetoothManager)getSystemService(BLUETOOTH_SERVICE);
        BluetoothAdapter adapter=manager==null?null:manager.getAdapter();
        BluetoothLeScanner scan=adapter==null?null:adapter.getBluetoothLeScanner();
        if(scan==null){availableDiscoveryError="Bluetooth scanner unavailable";finishAvailableConnections();return;}
        java.util.Set<String> addresses=new java.util.HashSet<>();
        ScanCallback callback=new ScanCallback(){
            @Override public void onScanResult(int type,ScanResult result){main.post(()->addresses.add(result.getDevice().getAddress()));}
            @Override public void onScanFailed(int error){main.post(()->{if(run==availableRun)availableDiscoveryError="Bluetooth discovery failed: "+error;});}
        };
        try{scan.startScan(null,new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),callback);}
        catch(SecurityException|IllegalStateException error){availableDiscoveryError="Bluetooth discovery could not start";finishAvailableConnections();return;}
        nodeActionResult(ui("Searching for known Bluetooth radios for 8 seconds…"));
        main.postDelayed(()->{
            try{scan.stopScan(callback);}catch(SecurityException|IllegalStateException ignored){}
            if(closing||!connectingAvailable||run!=availableRun)return;
            java.util.Set<String> taken=new java.util.HashSet<>();
            // A radio can be saved twice, under its old and its new number. The newest entry comes first.
            for(ChatStore.KnownRadio radio:chatStore.radios())if(addresses.contains(radio.address)&&taken.add(radio.radio+":"+radio.address)) {
                availableBle.add(radio);expectedAvailableBle.put(radio.radio+":"+radio.id,radio);
            }
            connectNextAvailableBle();
        },8000);
    }
    private void connectNextAvailableBle() {
        if(!connectingAvailable||closing)return;
        while(!availableBle.isEmpty()) {
            ChatStore.KnownRadio item=availableBle.removeFirst();RadioSession connected=null;
            for(RadioSession s:sessions.values())if((s.connected||s.loading)&&s.matches(item.radio,item.id))connected=s;
            if(connected!=null){if(connected.loading){waitAvailableConnection(connected,SystemClock.elapsedRealtime()+70000,this::connectNextAvailableBle);return;}if(connected.syncSucceeded)continue;disconnect(connected);}
            // Wait on the session this attempt uses; an older idle session for the same radio would end the wait at once.
            RadioSession s=connectKnownReady(item.radio,item.id);
            if(s!=null){waitAvailableConnection(s,SystemClock.elapsedRealtime()+70000,this::connectNextAvailableBle);return;}
        }
        finishAvailableConnections();
    }

    private boolean availableUsbConnected(String name) {
        for(RadioSession s:sessions.values())if(s.connected&&!s.loading&&s.syncSucceeded&&name.equals(s.usbDeviceName))return true;
        return false;
    }
    private boolean availableBleConnected(ChatStore.KnownRadio radio) {
        for(RadioSession s:sessions.values())if(s.connected&&!s.loading&&s.syncSucceeded&&(s.matches(radio.radio,radio.id)||sameDevice(s,radio.radio,radio.id)))return true;
        return false;
    }
    private void finishAvailableConnections() {
        connectingAvailable=false;
        List<UsbSerialDriver> failedUsb=new ArrayList<>();List<ChatStore.KnownRadio> failedBle=new ArrayList<>(),failedTcp=new ArrayList<>();
        StringBuilder failed=new StringBuilder();
        for(Map.Entry<String,UsbSerialDriver> item:expectedAvailableUsb.entrySet())if(!availableUsbConnected(item.getKey())) {
            failedUsb.add(item.getValue());String name=item.getKey(),reason="Not connected";
            for(RadioSession s:sessions.values())if(item.getKey().equals(s.usbDeviceName)){if(!s.ownName.isEmpty())name=s.ownName;reason=s.state;}
            failed.append("• USB · ").append(name).append(" — ").append(reason).append('\n');
        }
        for(ChatStore.KnownRadio item:expectedAvailableBle.values())if(!availableBleConnected(item)) {
            (item.address.startsWith("tcp://")?failedTcp:failedBle).add(item);String reason="Not connected";
            for(RadioSession s:sessions.values())if(s.matches(item.radio,item.id))reason=s.state;
            failed.append("• ").append(item.name.isEmpty()?item.id:item.name).append(" — ").append(reason).append('\n');
        }
        publish();if(closing)return;
        if(failed.length()==0&&availableDiscoveryError.isEmpty()) {
            nodeActionResult(expectedAvailableUsb.isEmpty()&&expectedAvailableBle.isEmpty()?ui("No available USB or known Bluetooth radios found."):ui("All discovered available radios are connected."));return;
        }
        boolean discoveryFailed=!availableDiscoveryError.isEmpty();
        if(discoveryFailed)failed.append('\n').append(availableDiscoveryError).append(". Bluetooth availability could not be fully checked.");
        int run=availableRun;
        new AlertDialog.Builder(this).setTitle(ui("Some devices could not connect"))
            .setMessage(failed.toString()+ui("\nRetry the failed connections? Connected devices will stay connected."))
            .setNegativeButton(ui("Cancel"),null).setPositiveButton(ui("Retry"),(d,w)->{
                if(closing||connectingAvailable||run!=availableRun)return;
                if(discoveryFailed){connectAllAvailable();return;}
                connectingAvailable=true;availableRun++;retryingAvailable=true;
                availableUsb.clear();availableBle.clear();availableTcp.clear();availableUsb.addAll(failedUsb);availableBle.addAll(failedBle);availableTcp.addAll(failedTcp);
                publish();connectNextAvailableUsb();
            }).show();
    }

    private void connectBle(RadioSession session) {
        queueBle("scan:"+session.key,true,()->{
            if(scanningSession==session&&session.scanning)return;
            if(scanningSession!=null)stopScanning(scanningSession,"Scan stopped");
            scanningSession=session;scanBle(session);
        });
    }
    @Override public void onRequestPermissionsResult(int requestCode,String[] permissions,int[] grants) {
        super.onRequestPermissionsResult(requestCode,permissions,grants);
        if(contactActions!=null&&contactActions.permissionResult(requestCode,grants))return;
        if(requestCode==MARK_LOCATION_PERMISSION){
            markPermissionPending=false;
            if(markLocationToken!=0){
                if(hasMarkLocationPermission())startMarkLocation();
                else finishMarkLocation(null,"Location permission was denied. Allow location in Android settings or choose another position source.");
            }
            return;
        }
        if(requestCode==MESSAGE_NOTIFICATION_PERMISSION||requestCode==INITIAL_NOTIFICATION_PERMISSION){
            notificationPermissionPending=false;
            if(requestCode==MESSAGE_NOTIFICATION_PERMISSION&&(grants.length==0 || grants[0]!=PackageManager.PERMISSION_GRANTED))
                getPreferences(0).edit().putBoolean("background_message_notifications",false).apply();
            notificationText="";publish();continueBleRequests();return;
        }
        if(requestCode==BLE_PERMISSIONS) {
            blePermissionPending=false;
            boolean allowed=grants.length>0;for(int grant:grants)allowed&=grant==PackageManager.PERMISSION_GRANTED;
            if(allowed)continueBleRequests();
            else rejectBleRequests("Bluetooth permission is needed. Allow Nearby devices in Android settings, then connect again.");
        }
    }

    private void scanBle(RadioSession session) {
        BluetoothManager manager = (BluetoothManager)getSystemService(BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
        if (adapter == null || !adapter.isEnabled()) {
            scanningSession = null; session.updateStatus("Enable Bluetooth first"); return;
        }
        scanner = adapter.getBluetoothLeScanner();
        if (scanner == null) { scanningSession = null; session.updateStatus("BLE scanner unavailable"); return; }
        discovered.clear();
        session.scanReturnState = session.state;
        session.scanning = true;
        session.scanProgress = 0;
        int token = ++scanToken;
        try {
            scanner.startScan(null, new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scanCallback);
        } catch (SecurityException | IllegalStateException error) {
            scanner = null; scanningSession = null; session.scanning = false;
            session.updateStatus("BLE scan could not start"); return;
        }
        session.updateStatus("Scanning for 8 seconds…");
        long started = SystemClock.elapsedRealtime();
        Runnable progress = new Runnable() {
            @Override public void run() {
                if (scanToken != token || scanningSession != session || !session.scanning) return;
                long elapsed = SystemClock.elapsedRealtime() - started;
                session.scanProgress = (int)Math.min(100, elapsed * 100 / 8000);
                publishScanProgress(session);
                if (elapsed >= 8000) finishScanning(session);
                else main.postDelayed(this, 250);
            }
        };
        main.post(progress);
    }

    private void stopScanning(RadioSession session, String reason) {
        if (scanningSession != session || !session.scanning) return;
        scanToken++;
        if (scanner != null) { try{scanner.stopScan(scanCallback);}catch(SecurityException|IllegalStateException ignored){} scanner = null; }
        scanningSession = null; session.scanning = false; session.scanProgress = 0;
        session.updateStatus(session.connected ? session.scanReturnState : reason);
        publish();
    }

    private void finishScanning(RadioSession session) {
        if (scanningSession != session || !session.scanning) return;
        scanToken++;
        if (scanner != null) { try{scanner.stopScan(scanCallback);}catch(SecurityException|IllegalStateException ignored){} scanner = null; }
        scanningSession = null; session.scanning = false; session.scanProgress = 100;
        publish();
        if (discovered.isEmpty()) { session.updateStatus("No " + session.name + " BLE radios identified"); return; }
        BluetoothDevice[] devices = discovered.values().toArray(new BluetoothDevice[0]);
        String[] names = discovered.keySet().toArray(new String[0]);
        String returnState = session.scanReturnState;
        session.updateStatus("Choose a radio");
        new AlertDialog.Builder(this).setTitle(ui("Choose ") + session.name + ui(" BLE radio"))
                .setItems(names, (dialog, which) -> connectDevice(session,devices[which]))
                .setOnCancelListener(dialog -> session.updateStatus(returnState))
                .show();
    }

    private void connectDevice(RadioSession session,BluetoothDevice device) {
        queueBle("device:"+session.key,false,()->connectDeviceReady(session,device));
    }
    private void connectDeviceReady(RadioSession session,BluetoothDevice device) {
        if(!bluetoothEnabled()){queueBle("device:"+session.key,false,()->connectDeviceReady(session,device));return;}
        session.start();
        session.bleAddress=device.getAddress();
        final int generation=session.generation;
        // Android's Bluetooth stack often refuses (status 133) a connection opened right after another one
        // was closed, e.g. a saved radio that was not found. Give it a short rest so the next radios still connect.
        long rest=BleRadio.restRemaining();
        if(rest>0){main.postDelayed(()->{if(!closing&&session.generation==generation&&session.loading)openBle(session,device,generation);},rest);return;}
        openBle(session,device,generation);
    }
    private void openBle(RadioSession session,BluetoothDevice device,int generation) {
        session.ble=new BleRadio(this,session.meshcore,new BleRadio.Listener() {
            @Override public void detected(boolean meshcore) { main.post(()->{if(session.generation==generation)session.detected(meshcore);}); }
            @Override public void ready() { main.post(()->{if(session.generation==generation) session.ready();}); }
            @Override public void received(byte[] bytes) { main.post(()->{if(session.generation==generation) session.receive(bytes);}); }
            @Override public void written(byte[] bytes,boolean success,String reason) { main.post(()->{if(session.generation==generation) session.written(bytes,success,reason);}); }
            @Override public void status(String text) { main.post(()->{if(session.generation==generation) session.updateStatus(text);}); }
        });
        try{session.ble.connect(device);}catch(SecurityException|IllegalStateException error){session.close();session.loading=false;session.updateStatus("BLE connection could not start. Check Bluetooth and Nearby devices permission.");}
    }

    private final ScanCallback scanCallback = new ScanCallback() {
        @Override public void onScanResult(int callbackType, ScanResult result) {
            main.post(() -> {
                if (scanningSession == null || !scanningSession.scanning) return;
                if (!matchesScanFamily(result,scanningSession)) return;
                BluetoothDevice device = result.getDevice();
                String name = result.getScanRecord() == null ? null : result.getScanRecord().getDeviceName();
                discovered.put((name == null ? "Radio" : name) + "  " + device.getAddress(), device);
            });
        }
        @Override public void onScanFailed(int code) {
            main.post(() -> { if (scanningSession != null) stopScanning(scanningSession, "BLE scan failed: " + code); });
        }
    };

    private boolean matchesScanFamily(ScanResult result,RadioSession session) {
        ScanRecord record=result.getScanRecord();
        if(record==null) return false;
        List<ParcelUuid> services=record.getServiceUuids();
        if(services!=null && !services.isEmpty()) {
            boolean wanted=false, opposite=false;
            for(ParcelUuid advertised:services) {
                if(advertised.getUuid().equals(session.meshcore?BleRadio.MC_SERVICE:BleRadio.MT_SERVICE)) wanted=true;
                if(advertised.getUuid().equals(session.meshcore?BleRadio.MT_SERVICE:BleRadio.MC_SERVICE)) opposite=true;
            }
            if(opposite) return false;
            if(wanted) return true;
        }
        String name=record.getDeviceName();
        if(name==null) return false;
        String lower=name.toLowerCase(java.util.Locale.ROOT);
        if(session.meshcore) return lower.startsWith("meshcore") || lower.startsWith("meshcore-");
        return lower.startsWith("meshtastic") || lower.startsWith("meshtastic_");
    }

    private LinearLayout vertical() { LinearLayout view = new LinearLayout(this); view.setOrientation(LinearLayout.VERTICAL); return view; }
    private LinearLayout horizontal() { LinearLayout view = new LinearLayout(this); view.setOrientation(LinearLayout.HORIZONTAL); view.setGravity(Gravity.CENTER_VERTICAL); return view; }
    private TextView label(String text, int sp, int color, boolean bold) {
        TextView view = new TextView(this); view.setText(text); view.setTextSize(sp); view.setTextColor(color);
        if (bold) view.setTypeface(null, Typeface.BOLD);
        return view;
    }
    private GradientDrawable rounded(int color) {
        GradientDrawable shape = new GradientDrawable(); shape.setColor(color); shape.setCornerRadius(dp(14)); return shape;
    }
    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    private void updateStatus(String status,String message) {
        if(closing||web==null)return;
        web.evaluateJavascript("window.onUpdateStatus("+JSONObject.quote(status)+","+JSONObject.quote(message)+","+(offerStartupUpdate&&"available".equals(status))+")",null);
    }

    private void checkForUpdates() {
        if(updateBusy)return;
        updateBusy=true;availableUpdate=null;downloadedUpdate=null;
        updateStatus("checking","Checking GitHub for a newer version…");
        updateWorker.execute(()->{
            try {
                AppUpdater.Version latest=AppUpdater.check();
                main.post(()->{
                    updateBusy=false;if(closing)return;
                    try {
                        PackageInfo installed=getPackageManager().getPackageInfo(getPackageName(),0);
                        long current=Build.VERSION.SDK_INT>=28?installed.getLongVersionCode():installed.versionCode;
                        if(latest.code<=current)updateStatus("current","You have the latest version ("+installed.versionName+").");
                        else {availableUpdate=latest;updateStatus("available","Version "+latest.name+" is available. Update from the SV8TTL LoRa Dash GitHub repository? Android will ask you to approve installation.");}
                    }catch(Exception error){updateStatus("error","Could not read the installed app version.");}
                });
            }catch(Exception error){main.post(()->{updateBusy=false;updateStatus("error","Could not check GitHub: "+error.getMessage());});}
        });
    }

    private File mecpFile(){return new File(getFilesDir(),"mecp-packs.json");}
    private JSONObject storedMecpPacks(){
        try(java.io.FileInputStream input=new java.io.FileInputStream(mecpFile())){
            ByteArrayOutputStream data=new ByteArrayOutputStream();byte[] buffer=new byte[8192];int n;
            while((n=input.read(buffer))!=-1)data.write(buffer,0,n);
            JSONObject stored=new JSONObject(new String(data.toByteArray(),StandardCharsets.UTF_8));
            return MecpPacks.usable(stored)&&MecpPacks.compare(stored.getString("version"),MecpPacks.BUNDLED)>0?stored:null;
        }catch(Exception error){return null;}
    }
    /** Gives the page the downloaded MECP code texts (or null for the built-in ones) and the last check's result. */
    private void sendMecpPacks(){
        if(closing||web==null||!pageReady)return;
        if(mecpPacks==null)mecpPacks=storedMecpPacks();
        web.evaluateJavascript("window.onMecpPacks&&window.onMecpPacks("+(mecpPacks==null?"null":mecpPacks.toString())+","+mecpStatus+")",null);
    }
    private void mecpResult(String status,String message){
        try{mecpStatus=new JSONObject().put("status",status).put("detail",message).put("checked",SettingsBackup.readLong(getPreferences(0),"mecp_checked_at",0));}catch(JSONException ignored){}
        sendMecpPacks();
    }
    /** Looks for newer MECP code texts at most once a week, or now when asked. */
    private void checkMecpPacks(boolean manual){
        SharedPreferences preferences=getPreferences(0);
        long now=System.currentTimeMillis();
        if(mecpBusy||!manual&&now-SettingsBackup.readLong(preferences,"mecp_checked_at",0)<MecpPacks.CHECK_EVERY_MS)return;
        mecpBusy=true;
        if(manual)mecpResult("checking","");
        String current=mecpPacks==null?MecpPacks.BUNDLED:mecpPacks.optString("version",MecpPacks.BUNDLED);
        updateWorker.execute(()->{
            try{
                String tag=MecpPacks.latestTag(),version=MecpPacks.version(tag);
                JSONObject fresh=null;String status,message;
                if(version==null||MecpPacks.compare(version,current)<=0){status="current";message=current;}
                else if(!MecpPacks.sameMajor(version)){status="needs-app";message=version;}
                else{
                    fresh=MecpPacks.download(tag);
                    File target=mecpFile(),temporary=new File(getFilesDir(),"mecp-packs.part");
                    try(java.io.FileOutputStream output=new java.io.FileOutputStream(temporary)){output.write(fresh.toString().getBytes(StandardCharsets.UTF_8));}
                    if(!temporary.renameTo(target))throw new IllegalStateException("Could not save the MECP codes");
                    status="updated";message=version;
                }
                JSONObject loaded=fresh;String s=status,m=message;
                main.post(()->{
                    mecpBusy=false;if(closing)return;
                    getPreferences(0).edit().putLong("mecp_checked_at",System.currentTimeMillis()).apply();
                    if(loaded!=null)mecpPacks=loaded;
                    mecpResult(s,m);
                });
            }catch(Exception error){main.post(()->{mecpBusy=false;if(!closing&&manual)mecpResult("error",String.valueOf(error.getMessage()));});}
        });
    }
    private void downloadUpdate() {
        if(updateBusy||availableUpdate==null)return;
        AppUpdater.Version version=availableUpdate;
        availableUpdate=null;updateBusy=true;
        updateStatus("downloading","Downloading and verifying version "+version.name+"…");
        updateWorker.execute(()->{
            try {
                File apk=AppUpdater.download(version,getCacheDir());
                if(!validUpdateApk(apk,version))throw new IllegalStateException("APK package, version or signing key does not match this app");
                main.post(()->{updateBusy=false;if(closing)return;downloadedUpdate=apk;updateStatus("installing","Opening Android installer…");installDownloadedUpdate();});
            }catch(Exception error){
                // Right after a release GitHub can serve the previous APK from its cache for a few minutes.
                String message=String.valueOf(error.getMessage());
                String hint=message.startsWith("Update size does not match")||message.startsWith("Update checksum does not match")
                        ?" GitHub may still be publishing this version. Wait a few minutes, then check for updates again.":"";
                main.post(()->{updateBusy=false;updateStatus("error","Update failed: "+message+hint);});
            }
        });
    }

    private boolean validUpdateApk(File apk,AppUpdater.Version version) throws Exception {
        int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
        PackageInfo candidate=getPackageManager().getPackageArchiveInfo(apk.getAbsolutePath(),flags);
        PackageInfo installed=getPackageManager().getPackageInfo(getPackageName(),flags);
        if(candidate==null||!getPackageName().equals(candidate.packageName))return false;
        long code=Build.VERSION.SDK_INT>=28?candidate.getLongVersionCode():candidate.versionCode;
        if(code!=version.code||code<=(Build.VERSION.SDK_INT>=28?installed.getLongVersionCode():installed.versionCode))return false;
        Signature[] candidateSignatures=Build.VERSION.SDK_INT>=28?candidate.signingInfo.getApkContentsSigners():candidate.signatures;
        Signature[] installedSignatures=Build.VERSION.SDK_INT>=28?installed.signingInfo.getApkContentsSigners():installed.signatures;
        return candidateSignatures!=null&&candidateSignatures.length>0&&java.util.Arrays.equals(candidateSignatures,installedSignatures);
    }

    private void installDownloadedUpdate() {
        if(downloadedUpdate==null||!downloadedUpdate.isFile())return;
        if(Build.VERSION.SDK_INT>=26&&!getPackageManager().canRequestPackageInstalls()) {
            awaitingInstallPermission=true;
            updateStatus("permission","Allow installs from this app in Android settings, then return here to continue.");
            try {startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())));}
            catch(ActivityNotFoundException error){awaitingInstallPermission=false;updateStatus("error","Open Android settings and allow installs from this app.");}
            return;
        }
        try {
            Uri uri=FileProvider.getUriForFile(this,"org.overmesh.android.updates",downloadedUpdate);
            Intent intent=new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri,"application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(intent);
            updateStatus("installing","Approve the update in Android's installer.");
        }catch(Exception error){updateStatus("error","Could not open Android installer: "+error.getMessage());}
    }

    @Override protected void onDestroy() {
        main.removeCallbacks(mapRetentionRunner);
        main.removeCallbacks(persistentRunner);
        stopPersistentLocation();
        main.removeCallbacks(advanceSoundQueue);
        pendingTones.clear();
        if (activeTone!=null) {
            try { activeTone.stop(); } catch (RuntimeException error) { debug("Cannot stop sound: "+error); }
            activeTone=null;
        }
        if(contactActions!=null)contactActions.close();
        clearMarkLocation();
        MessageNotifications.cancel(this);
        debug("Lifecycle closing");closing=true;pendingBleActions.clear();
        if(RadioConnectionService.owner.get()==this)RadioConnectionService.owner.clear();
        stopService(new Intent(this,RadioConnectionService.class));
        getSystemService(android.app.NotificationManager.class).cancel(RadioConnectionService.NOTIFICATION_ID);
        getSystemService(android.app.NotificationManager.class).cancel(201);
        scanToken++;
        if (scanner != null)try{scanner.stopScan(scanCallback);}catch(SecurityException|IllegalStateException ignored){}
        for(RadioSession s:sessions.values()) {
            s.markPendingUnconfirmed(); s.generation++; s.close();
        }
        unregisterReceiver(usbPermissionReceiver);
        unregisterReceiver(bluetoothStateReceiver);
        pageReady = false;
        if (web != null) { web.removeJavascriptInterface("AndroidBridge"); web.destroy(); web = null; }
        flushRadioStorage(null);
        radioWorker.shutdown();mapSnapshotWorker.shutdown();historyWorker.shutdown();mapImportWorker.shutdown();messageSearchWorker.shutdown();
        new Thread(()->{
            try{
                for(java.util.concurrent.ExecutorService worker:new java.util.concurrent.ExecutorService[]{radioWorker,mapSnapshotWorker,historyWorker,mapImportWorker,messageSearchWorker})
                    worker.awaitTermination(Long.MAX_VALUE,java.util.concurrent.TimeUnit.NANOSECONDS);
                chatStore.close();
            }catch(InterruptedException interrupted){Thread.currentThread().interrupt();}
        },"LoRa storage close").start();
        updateWorker.shutdown();
        super.onDestroy();
    }
}
