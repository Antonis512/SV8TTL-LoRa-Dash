package org.overmesh.android;

import android.app.*;
import android.os.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.function.Consumer;

/** Native dialogs keep credentials out of the WebView, logs and Android cloud backup. */
final class RadioCopyUi {
    interface Radio {
        Object token();String id();String name();boolean mc();boolean valid();void check();void send(byte[] bytes);void disconnect();
        /** About how many nodes this radio holds; 0 when unknown. */
        default int nodes(){return 0;}
    }
    interface Host {List<Radio> radios();void checkAccess();void imported(String radio,Collection<String> ids);
        /** Whether the user can see the app now. */
        default boolean visible(){return true;}
        /** The copy has a result or a question while the app is not on the screen. */
        default void notice(String title,String text){}
        /** percent of the running read or write; -1 when nothing runs any more. */
        default void progress(int percent){}
    }
    private final Activity activity;private final Host host;private final Handler handler=new Handler(Looper.getMainLooper());
    private Radio activeRadio;private RadioCopyEngine engine;private AlertDialog progress;private boolean sending;
    private TextView status;private ProgressBar bar;private String work="";private int reported=-1;
    private boolean hidden; // The user chose to go on in the background; lasts until the next question or result.
    private int step,steps; // Of a whole copy: read, write, check.
    private final File directory;
    RadioCopyUi(Activity activity,Host host){this(activity,host,new File(activity.getNoBackupFilesDir(),"radio-copies"));}
    RadioCopyUi(Activity activity,Host host,File directory){this.activity=activity;this.host=host;this.directory=directory;}
    Consumer<AlertDialog> onDialog; // Optional instrumentation observer; does not alter UI behaviour.
    private String tr(String s){return AppLanguage.text(activity,s);}
    /** A question or a result: it ends the work in the background, and is announced when the app is not on the screen. */
    private AlertDialog.Builder dialog(String title){return dialog(title,"Open the app to continue.");}
    private AlertDialog.Builder dialog(String title,String notice){
        return new AlertDialog.Builder(activity){@Override public AlertDialog show(){
            AlertDialog d=super.show();
            if(!notice.isEmpty()){hidden=false;step=steps=0;if(!host.visible())host.notice(tr(title),tr(notice));}
            if(onDialog!=null)onDialog.accept(d);return d;
        }}.setTitle(tr(title));
    }
    private void message(String title,String message){if(activity.isFinishing()||activity.isDestroyed())return;TextView text=new TextView(activity);text.setText(tr(message));text.setPadding(24,16,24,16);text.setTextIsSelectable(true);ScrollView scroll=new ScrollView(activity);scroll.addView(text);dialog(title,message).setView(scroll).setPositiveButton(tr("OK"),null).show();}
    boolean isBusy(){return activeRadio!=null;}
    /** How much of the running read or write is done; -1 when nothing runs. */
    int percent(){return engine==null?-1:engine.percent();}
    boolean busy(Object token){return activeRadio!=null&&activeRadio.token()==token;}
    boolean allowSend(Object token){return !busy(token)||sending;}
    boolean receive(Object token,byte[] bytes){return busy(token)&&engine!=null&&engine.receive(bytes);}
    void written(Object token,byte[] bytes,boolean success){if(busy(token)&&engine!=null)engine.written(bytes,success);}
    /** True when this radio is leaving because a finished copy restarts it, which is no reason for an alarm. */
    boolean restarting(Object token){return busy(token)&&engine!=null&&engine.restarting();}
    void disconnected(Object token){if(busy(token)&&engine!=null&&!engine.restarting())engine.fail("Connection ended. Reconnect and use Verify last copy. The backup remains available.");}
    void open(boolean contactsOnly){
        try{host.checkAccess();}catch(Exception e){message("Radio copy",e.getMessage());return;}
        if(activeRadio!=null){showProgress();return;} // Still working: show how far it is.
        String[] options={tr("Copy from a connected radio"),tr("Copy from a saved radio backup"),tr("Verify last copy"),tr("Manage saved radio backups")};
        dialog(contactsOnly?"Transfer nodes / contacts":"Copy Radio").setItems(options,(d,n)->{
            if(n==0)chooseRadio("Copy FROM which radio? (source)",null,"",r->read(r,contactsOnly,s->{try{save(s,"source");chooseDestination(s,contactsOnly,r.id());}catch(Exception e){message("Backup failed",e.getMessage());}}));
            else if(n==1)chooseSaved(false,s->chooseDestination(s,contactsOnly,""));
            else if(n==2)chooseRadio("Which radio did you copy TO? (destination)",null,"",this::verifySaved);
            else chooseSaved(true,s->{});
        }).setNegativeButton(tr("Cancel"),null).show();
    }
    // liveSource marks the radio already chosen as the source, so the two lists cannot be mixed up.
    private void chooseRadio(String title,Boolean mc,String liveSource,Consumer<Radio> action){
        List<Radio> radios=new ArrayList<>();for(Radio r:host.radios())if(r.valid()&&(mc==null||r.mc()==mc))radios.add(r);
        if(radios.isEmpty()){
            whenReady("Waiting for a radio",mc==null?"":tr("Family")+": "+(mc?"MeshCore":"Meshtastic"),()->{
                for(Radio r:host.radios())if(r.valid()&&(mc==null||r.mc()==mc))return r;
                throw new IllegalArgumentException("Connect the radio. Loading must finish first.");
            },r->chooseRadio(title,mc,liveSource,action));return;
        }
        String[] labels=new String[radios.size()];for(int i=0;i<labels.length;i++){Radio r=radios.get(i);labels[i]=r.name()+" · "+(r.mc()?"MC":"MT")+" · "+r.id()+(r.id().equals(liveSource)?" · "+tr("Source"):"");}
        dialog(title).setItems(labels,(d,n)->{
            Radio chosen=radios.get(n);
            whenReady("Waiting for the radio",chosen.name()+" · "+chosen.id(),()->{
                Radio now=chosen;
                // It may have been reconnected meanwhile; nothing has been read or sent yet.
                if(!chosen.valid())for(Radio r:host.radios())if(r.valid()&&r.mc()==chosen.mc()&&r.id().equals(chosen.id()))now=r;
                now.check();return now;
            },action);
        }).setNegativeButton(tr("Cancel"),null).show();
    }
    private interface Ready {Radio get() throws Exception;}
    /** Continues at once, or when ready stops giving a reason to wait. The window names that reason and can be cancelled. */
    private void whenReady(String title,String radio,Ready ready,Consumer<Radio> action){
        String[] reason={""};
        Radio now=ready(ready,reason);
        if(now!=null||reason[0].isEmpty()){if(now!=null)action.accept(now);return;}
        boolean[] waiting={true};
        AlertDialog window=dialog(title,"").setMessage(waitText(radio,reason[0])).setNegativeButton(tr("Cancel"),(d,n)->waiting[0]=false).setOnCancelListener(d->waiting[0]=false).show();
        handler.postDelayed(new Runnable(){public void run(){
            if(!waiting[0]||activity.isFinishing()||activity.isDestroyed())return;
            Radio found=ready(ready,reason);
            if(found==null&&!reason[0].isEmpty()){window.setMessage(waitText(radio,reason[0]));handler.postDelayed(this,500);return;}
            waiting[0]=false;window.dismiss();if(found!=null)action.accept(found);
        }},500);
    }
    /** The radio, or null with the reason to wait; null without a reason when the copy is not allowed at all, which is then shown. */
    private Radio ready(Ready ready,String[] reason){
        reason[0]="";
        try{host.checkAccess();}catch(Exception e){message("Radio copy",e.getMessage());return null;}
        try{return ready.get();}catch(Exception e){reason[0]=e.getMessage()==null?"Connect this radio and wait for loading to finish.":e.getMessage();return null;}
    }
    private String waitText(String radio,String reason){return (radio.isEmpty()?"":radio+"\n\n")+tr(reason)+"\n\n"+tr("This window continues by itself. Nothing has been sent to the radio.");}
    void importContact(NodeContact contact){
        try{host.checkAccess();if(isBusy())throw new IllegalArgumentException("Wait for the current radio operation.");}
        catch(Exception e){message("Import node",e.getMessage());return;}
        boolean compatible=false;for(Radio r:host.radios())if(r.valid()&&r.mc()==contact.mc)compatible=true;
        if(!compatible){message("Import node",contact.mc?"This is a MeshCore contact. Connect a MeshCore radio first.":"This is a Meshtastic contact. Connect a Meshtastic radio first.");return;}
        chooseRadio("Choose radio",contact.mc,"",destination->read(destination,true,before->{
            if(before.contacts.containsKey(contact.id)||before.retained.containsKey(contact.id)||before.id.equals(contact.id)){
                message("Import node","This node already exists on the destination radio. No changes were made.");return;
            }
            if(before.room()<1){message("Import node",RadioCopyData.NO_ROOM);return;}
            String summary=contact.name+"\n"+(contact.mc?"MeshCore":"Meshtastic")+"\n"+contact.id+"\n\n"+tr("Destination")+": "+destination.name()+"\n\n"+
                tr("Adds public contact details only. This does not verify the public key or mean the node has been heard. Existing channels, settings and identity are preserved.")+"\n\n"+
                tr("A destination backup is saved first. Meshtastic firmware may mark the contact as a favorite or evict an older entry if its database is full.");
            dialog("Import node").setMessage(summary).setPositiveButton(tr("Add to radio"),(d,n)->{
                steps=3;
                read(destination,true,fresh->{try{
                    RadioCopyData plan=contact.snapshot().plan(fresh,Collections.emptySet(),Collections.singleton(contact.id));
                    if(plan.contacts.isEmpty()){message("Import node","This node already exists on the destination radio. No changes were made.");return;}
                    host.checkAccess();destination.check();save(fresh,"backup");savePending(plan);host.imported(destination.id(),plan.contacts.keySet());
                    begin(destination,"Adding contact…",e->e.apply(plan,(unused,error)->{
                        end();if(!error.isEmpty()){destination.disconnect();message("Import not verified",error+"\n"+tr("Reconnect and use Verify last copy."));return;}
                        verify(destination,plan);
                    }));
                }catch(Exception e){end();message("Import node",e.getMessage());}});
            }).setNegativeButton(tr("Cancel"),null).show();
        }));
    }
    private void chooseDestination(RadioCopyData source,boolean contactsOnly,String liveSource){
        chooseRadio("Copy TO which radio? (destination)",source.mc,liveSource,destination->{
            if(destination.id().equals(liveSource)){message("Choose destination","Choose a different destination radio. Saved backups can also be restored to their original radio.");return;}
            read(destination,contactsOnly,before->{
                List<String> categories=contactsOnly?new ArrayList<>():source.categories(before);
                if(!contactsOnly){
                    List<String> choices=new ArrayList<>(categories);choices.add("Include missing nodes / contacts");boolean[] checked=new boolean[choices.size()];
                    String[] labels=choices.stream().map(this::tr).toArray(String[]::new);
                    dialog("Choose what to copy").setMultiChoiceItems(labels,checked,(d,n,value)->checked[n]=value)
                        .setMessage(null).setPositiveButton(tr("Next"),(d,n)->{
                            Set<String> selected=new LinkedHashSet<>();for(int i=0;i<categories.size();i++)if(checked[i])selected.add(categories.get(i));
                            if(checked[choices.size()-1])chooseContacts(source,before,ids->preview(source,before,destination,selected,ids));
                            else preview(source,before,destination,selected,new LinkedHashSet<>());
                        }).setNeutralButton(tr("Compatibility details"),(d,n)->dialog("Compatibility details").setMessage(compatibility(source,before)).setPositiveButton(tr("Next"),(x,y)->chooseDestination(source,contactsOnly,liveSource)).setNegativeButton(tr("Cancel"),null).show())
                        .setNegativeButton(tr("Cancel"),null).show();
                }else chooseContacts(source,before,ids->preview(source,before,destination,new LinkedHashSet<>(),ids));
            });
        });
    }
    private String compatibility(RadioCopyData source,RadioCopyData destination){
        return tr("Only compatible settings read from both radios are offered. Hardware-dependent settings require matching reported hardware and firmware.")+"\n\n"+
            tr("Source")+": "+source.model+" / "+source.firmware+"\n"+tr("Destination")+": "+destination.model+" / "+destination.firmware+"\n\n"+
            tr("Device identity, identity keys, device name, firmware, pairing records, hardware pins and calibration are preserved. Wi-Fi copying excludes static IP addresses and Ethernet. Fixed coordinates require a separate selection. MeshCore Wi-Fi requires firmware exposing all credential fields (local CLI protocol 14+); MQTT copying is Meshtastic-only.");
    }
    void chooseContacts(RadioCopyData source,RadioCopyData destination,Consumer<Set<String>> action){
        List<String> ids=new ArrayList<>();for(String id:source.contacts.keySet())if(!destination.contacts.containsKey(id)&&!destination.retained.containsKey(id)&&!id.equals(source.id)&&!id.equals(destination.id))ids.add(id);
        if(ids.isEmpty()){message("Transfer nodes / contacts","No missing contacts. Existing node IDs are preserved, including entries whose names or keys differ.");action.accept(new LinkedHashSet<>());return;}
        List<String> all=source.ranked(ids),favorites=new ArrayList<>();for(String id:all)if(source.favorite(id))favorites.add(id);
        boolean known=source.knowsFavorites(ids);
        String text=tr("Missing on the destination")+": "+all.size()+"\n"+(known?tr("Favorites on the source among them")+": "+favorites.size()
            :"\n"+tr("This backup was saved by an older app version and does not say which nodes are favorites. To copy only favorites, copy from the connected source radio."));
        AlertDialog.Builder ask=dialog("Which nodes / contacts?").setMessage(text).setNegativeButton(tr("Cancel"),null)
            .setNeutralButton(tr("All nodes"),(d,n)->contactPicker(source,destination,all,new boolean[all.size()],action));
        // The list still opens, with every favorite ticked, so that single ones can be left out.
        if(!favorites.isEmpty())ask.setPositiveButton(tr("Only favorites"),(d,n)->{boolean[] ticked=new boolean[favorites.size()];Arrays.fill(ticked,true);contactPicker(source,destination,favorites,ticked,action);});
        ask.show();
    }
    private void contactPicker(RadioCopyData source,RadioCopyData destination,List<String> ids,boolean[] checked,Consumer<Set<String>> action){
        String[] labels=new String[ids.size()];for(int i=0;i<labels.length;i++)labels[i]=(source.favorite(ids.get(i))?"★ ":"")+source.contactName(ids.get(i))+" · "+ids.get(i);
        dialog("Select missing nodes / contacts").setMultiChoiceItems(labels,checked,(d,n,value)->checked[n]=value)
            .setNeutralButton(tr("Select all"),(d,n)->{Arrays.fill(checked,true);contactPicker(source,destination,ids,checked,action);})
            .setPositiveButton(tr("Next"),(d,n)->{Set<String> selected=new LinkedHashSet<>();for(int i=0;i<ids.size();i++)if(checked[i])selected.add(ids.get(i));
                if(selected.size()<=destination.room())action.accept(selected);else tooMany(source,destination,ids,checked,selected,action);})
            .setNegativeButton(tr("Cancel"),null).show();
    }
    /** Asked before anything is sent. Favorites are never left out silently. ids, and so selected, have the favorites first. */
    private void tooMany(RadioCopyData source,RadioCopyData destination,List<String> ids,boolean[] checked,Set<String> selected,Consumer<Set<String>> action){
        int room=destination.room(),favorites=0;for(String id:selected)if(source.favorite(id))favorites++;
        boolean fits=room>0&&favorites<=room;
        StringBuilder text=new StringBuilder(tr("Selected nodes")+": "+selected.size()+"\n"+tr("Favorites among them")+": "+favorites+"\n"+tr("Free places on the destination")+": "+room+"\n\n")
            .append(tr("Nothing has been sent. Favorites already on the destination are never removed.")).append("\n\n");
        if(!destination.mc)text.append(tr("The radio does not report its limit. The app works it out from the model and firmware, and keeps some places free for nodes the radio hears itself.")).append("\n\n");
        if(fits)text.append(tr("Copy what fits takes your favorites first, then the nodes heard most recently."));
        else if(room>0)text.append(tr("Your selected favorites do not all fit. Choose which ones to copy, or stop."));
        else text.append(tr("To make room, remove some favorites on the destination first."));
        AlertDialog.Builder ask=dialog("Not enough room").setView(scrolling(text)).setNegativeButton(tr("Stop"),null)
            .setNeutralButton(tr("Choose fewer"),(d,n)->contactPicker(source,destination,ids,checked,action));
        if(fits)ask.setPositiveButton(tr("Copy what fits"),(d,n)->action.accept(new LinkedHashSet<>(new ArrayList<>(selected).subList(0,room))));
        ask.show();
    }
    private ScrollView scrolling(CharSequence text){
        TextView view=new TextView(activity);view.setText(text);view.setPadding(24,16,24,16);ScrollView scroll=new ScrollView(activity);scroll.addView(view);return scroll;
    }
    private void preview(RadioCopyData source,RadioCopyData before,Radio destination,Set<String> categories,Set<String> contacts){
        final RadioCopyData plan;
        try{plan=source.plan(before,categories,contacts);if(plan.values.isEmpty()&&plan.contacts.isEmpty())throw new IllegalArgumentException("Nothing selected to copy.");}
        catch(Exception e){message("Radio copy",e.getMessage());return;}
        StringBuilder text=new StringBuilder(source.name+" → "+destination.name()+"\n\n");
        if(!categories.isEmpty())text.append(tr("Copy Radio will overwrite the destination's selected settings, including channels and channel keys when selected. Device identity and identity keys will remain unchanged. A destination backup will be saved before any write.")).append("\n\n");
        for(String c:categories)text.append("• ").append(tr(c)).append('\n');
        if(categories.contains(RadioCopyData.CHANNELS))for(String k:plan.values.keySet())if(k.startsWith("ch")){
            byte[] b=plan.values.get(k);String name=plan.mc?RadioCopyData.cString(b,2,34):RadioCopyData.text(RadioCopyData.bytes(b,2),3);
            text.append(k.substring(2)).append(": ").append(name.isEmpty()?tr("Empty / unnamed channel"):name).append('\n');
        }
        text.append('\n').append(tr("Missing contacts to add")).append(": ").append(plan.contacts.size()).append("\n\n")
            .append(tr("Existing contacts are skipped. Imported contacts have not necessarily been heard by this radio. Signal measurements, heard times and routes are not copied.")).append(' ')
            .append(tr(plan.mc?"Read-back also checks that previous contacts remain.":"Copied nodes that are not favorites on the source do not stay favorites, so a full radio may later drop them. Read-back also checks that the favorites already on the destination remain.")).append("\n\n");
        int replaced=plan.contacts.isEmpty()?0:before.replaced(plan.contacts.size());
        if(replaced>0)text.append(tr("Older nodes, not favorites, that the destination may drop to make room")).append(": ").append(replaced).append("\n\n");
        if(!plan.mc&&!plan.values.isEmpty()&&!plan.contacts.isEmpty())text.append(tr("Settings and channels are copied first. The nodes are added after the radio has restarted and you choose Verify last copy.")).append("\n\n");
        text.append(tr("The radio may restart or disconnect. The copy can go on in the background, but do not close this app. After reconnecting, use Verify last copy to check the saved result."));
        if(categories.contains(RadioCopyData.FIXED))text.append("\n\n").append(tr("Fixed coordinates will replace the destination location. On Meshtastic this enables fixed-position mode."));
        dialog(categories.isEmpty()?"Transfer nodes / contacts":"Copy Radio").setView(scrolling(text)).setPositiveButton(tr("Copy"),(d,n)->{
            steps=plan.values.isEmpty()?3:2; // Settings restart the radio, so they are checked after reconnecting.
            read(destination,categories.isEmpty(),fresh->{
                if(destinationChanged(before,fresh,plan)||plan.contacts.size()>fresh.room()){message("Destination changed","The destination changed after the preview. Read it again before copying.");return;}
                try{
                    host.checkAccess();destination.check();save(fresh,"backup");savePending(plan);host.imported(destination.id(),plan.contacts.keySet()); // Both durable before the first write.
                    write(destination,plan,plan);
                }catch(Exception e){end();message("Copy not started",e.getMessage());}
            });
        }).setNegativeButton(tr("Cancel"),null).show();
    }
    /** part: what this connection writes, out of the whole copy. */
    private void write(Radio destination,RadioCopyData part,RadioCopyData plan){
        begin(destination,"Copying radio…",e->e.apply(part,(unused,error)->{
            end();if(!error.isEmpty()){destination.disconnect();message("Copy not verified",tr(error)+"\n"+tr("Reconnect and use Verify last copy."));return;}
            if(!e.committing){verify(destination,plan);return;}
            destination.disconnect();
            message("Radio is restarting",tr("The settings were sent and the radio is restarting to apply them, so its disconnection is expected. Wait about half a minute, connect it again, then choose Verify last copy.")+
                (!plan.mc&&!plan.contacts.isEmpty()?"\n\n"+tr("The selected nodes will be added then."):""));
        }));
    }
    private static boolean destinationChanged(RadioCopyData before,RadioCopyData fresh,RadioCopyData plan){
        if(!before.id.equals(fresh.id)||!before.firmware.equals(fresh.firmware)||!before.model.equals(fresh.model)||!before.contacts.keySet().equals(fresh.contacts.keySet()))return true;
        for(String key:plan.values.keySet())if(!RadioCopyData.equal(before.mc,key,before.values.get(key),fresh.values.get(key)))return true;
        return false;
    }
    private void read(Radio radio,boolean contactsOnly,Consumer<RadioCopyData> action){
        // Once a copy has begun only the same connection will do, so a lost one ends the wait instead of going on.
        whenReady("Waiting for the radio",radio.name()+" · "+radio.id(),()->{if(radio.valid())radio.check();return radio;},now->{
            try{radio.check();begin(radio,"Reading radio…",e->e.read(radio.name(),contactsOnly,(data,error)->{
                end();if(!error.isEmpty()){radio.disconnect();message("Radio read failed",error);return;}action.accept(data);
            }));}catch(Exception e){if(activeRadio==radio)end();message("Radio read failed",e.getMessage());}
        });
    }
    private void begin(Radio radio,String title,Consumer<RadioCopyEngine> start){
        if(activeRadio!=null)throw new IllegalArgumentException("Wait for the current radio operation.");
        activeRadio=radio;step++;reported=-1;work=title;
        engine=new RadioCopyEngine(radio.mc(),radio.id(),bytes->{sending=true;try{radio.send(bytes);}finally{sending=false;}},SystemClock::elapsedRealtime);
        RadioCopyEngine run=engine;run.expected=radio.nodes();
        if(!hidden)showProgress();
        start.accept(run);if(engine==run)updateProgress();
        handler.postDelayed(new Runnable(){public void run(){if(engine!=run||!run.active())return;if(!radio.valid()){run.fail("Connection changed. Reconnect and use Verify last copy.");return;}run.tick();if(engine==run){updateProgress();handler.postDelayed(this,250);}}},250);
    }
    /** The running read or write. Closing this window, also with Back, leaves it working in the background. */
    private void showProgress(){
        if(activity.isFinishing()||activity.isDestroyed())return;
        if(progress!=null)progress.dismiss();
        LinearLayout content=new LinearLayout(activity);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(48,24,48,8);
        status=new TextView(activity);content.addView(status);
        bar=new ProgressBar(activity,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(100);bar.setPadding(0,24,0,24);content.addView(bar);
        TextView note=new TextView(activity);note.setText(tr("This radio cannot send anything until this is finished. Your other radios work as usual. You will be told when it is done. Do not close the app."));content.addView(note);
        ScrollView scroll=new ScrollView(activity);scroll.addView(content);
        hidden=false;
        progress=dialog(work,"").setView(scroll).setPositiveButton(tr("Continue in background"),(d,n)->hide()).setOnCancelListener(d->hide()).show();
        progress.setCanceledOnTouchOutside(false);updateProgress();
    }
    private void hide(){hidden=true;progress=null;status=null;bar=null;}
    private void updateProgress(){
        int percent=percent();if(percent<0)return;
        if(progress!=null){
            status.setText(activeRadio.name()+" · "+activeRadio.id()+"\n\n"+(steps>1?tr("Step")+" "+Math.min(step,steps)+" / "+steps+" · ":"")+tr(engine.progress())+" "+percent+"%");
            bar.setProgress(percent);
        }
        if(percent!=reported){reported=percent;host.progress(percent);}
    }
    private void end(){
        if(progress!=null)progress.dismiss();progress=null;status=null;bar=null;
        boolean worked=activeRadio!=null;engine=null;activeRadio=null;if(worked)host.progress(-1);
    }
    private void verifySaved(Radio radio){try{RadioCopyData plan=RadioCopyData.load(pending(radio.id()));verify(radio,plan);}catch(Exception e){message("Verify last copy","No copy is waiting to be verified for this radio. Choose the radio you copied TO (destination). If that copy was already verified, there is nothing more to do.");}}
    private void verify(Radio radio,RadioCopyData plan){
        read(radio,plan.values.isEmpty(),actual->{
            List<String> differences=plan.differences(actual);
            RadioCopyData rest=plan.remaining(actual);int stars=0;for(String id:rest.unstar())if(!rest.contacts.containsKey(id))stars++;
            if(!differences.isEmpty()&&rest.contacts.size()+stars==differences.size()){addRemaining(radio,plan,rest,actual);return;}
            if(!differences.isEmpty()){message("Copy not verified",tr("Read-back differs. The backup and pending copy are retained. Reconnect and verify before retrying.")+"\n\n"+details(plan,actual,differences));return;}
            host.imported(radio.id(),plan.contacts.keySet());File file=pending(radio.id());if(file.exists()&&!file.delete()){message("Copy verified","The copy was verified, but the pending verification file could not be removed.");return;}
            // Reconnect reloads channel secrets and protocol caches after a successful copy.
            List<String> renamed=plan.renamed(actual);
            radio.disconnect();message("Copy verified",tr("Settings and selected contacts were read back from the radio and matched. Reconnect to refresh channels and nodes. Imported contacts do not establish radio reachability.")+
                (renamed.isEmpty()?"":"\n\n"+tr("These nodes were copied, but the radio shows another name for them. A node sends its own name, so this can change at any time:")+"\n"+String.join("\n",renamed)));
        });
    }
    private String details(RadioCopyData plan,RadioCopyData actual,List<String> differences){
        StringBuilder text=new StringBuilder();
        for(String line:differences){
            String id=line.startsWith("Contact ")?line.substring(8):"";
            text.append(plan.contacts.containsKey(id)?plan.contactName(id)+" · "+id+": "+tr(plan.problem(id,actual)):line).append('\n');
        }
        return text.toString().trim();
    }
    /** Everything else matched: the nodes still to add, after the restart or after a lost connection. */
    private void addRemaining(Radio radio,RadioCopyData plan,RadioCopyData rest,RadioCopyData actual){
        String counts=(plan.values.isEmpty()?"":tr("The settings were read back from the radio and matched.")+"\n\n")+
            (rest.contacts.isEmpty()?"":tr("Nodes still to add")+": "+rest.contacts.size()+"\n"+tr("Free places on the destination")+": "+actual.room()+"\n")+
            (rest.unstar().isEmpty()?"":tr("Extra stars to remove")+": "+rest.unstar().size());
        if(rest.contacts.size()>actual.room()){message("Not enough room",counts+"\n\n"+tr("To make room, remove some favorites on the destination first."));return;}
        boolean add=!rest.contacts.isEmpty();
        dialog(add?"Add the remaining nodes?":"Remove the extra stars?").setView(scrolling(counts)).setPositiveButton(tr(add?"Add nodes":"Remove stars"),(d,n)->{
            try{host.checkAccess();radio.check();steps=2;write(radio,rest,plan);}catch(Exception e){end();message("Copy not started",e.getMessage());}
        }).setNegativeButton(tr("Stop"),null).show();
    }
    private File pending(String id){return new File(directory,"pending-"+id.replaceAll("[^A-Za-z0-9]","")+".rcp");}
    private void ensureDirectory()throws IOException{if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("Could not create the private backup folder");}
    private void savePending(RadioCopyData data)throws IOException{ensureDirectory();File temp=File.createTempFile("pending-",".tmp",directory);data.save(temp);java.nio.file.Files.move(temp.toPath(),pending(data.id).toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);}
    private void save(RadioCopyData data,String prefix)throws IOException{
        ensureDirectory();File[] all=directory.listFiles((d,n)->n.endsWith(".rcp")&&!n.startsWith("pending-"));if(all!=null&&all.length>=100)throw new IOException("Delete an old radio backup before saving another (maximum 100).");
        File temp=File.createTempFile(prefix+"-",".tmp",directory);data.save(temp);java.nio.file.Files.move(temp.toPath(),new File(directory,prefix+"-"+System.currentTimeMillis()+"-"+UUID.randomUUID()+".rcp").toPath());
    }
    private void chooseSaved(boolean delete,Consumer<RadioCopyData> action){
        File[] files=directory.listFiles((d,n)->n.endsWith(".rcp")&&!n.startsWith("pending-"));if(files==null||files.length==0){message("Radio backups","No saved radio backups yet.");return;}
        Arrays.sort(files,Comparator.comparingLong(File::lastModified).reversed());List<RadioCopyData> snapshots=new ArrayList<>();List<File> valid=new ArrayList<>();List<String> labels=new ArrayList<>();
        for(File f:files)try{RadioCopyData s=RadioCopyData.load(f);snapshots.add(s);valid.add(f);labels.add((f.getName().startsWith("backup-")?tr("Destination backup"):tr("Source"))+" · "+s.name+" · "+new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.getDefault()).format(new Date(s.saved)));}catch(IOException ignored){}
        dialog(delete?"Manage saved radio backups":"Copy FROM which backup? (source)").setItems(labels.toArray(new String[0]),(d,n)->{
            if(delete)dialog("Delete radio backup?").setMessage(tr("This removes only the saved backup on this phone.")).setPositiveButton(tr("Delete"),(x,y)->{if(!valid.get(n).delete())message("Radio backups","Could not delete backup.");}).setNegativeButton(tr("Cancel"),null).show();
            else action.accept(snapshots.get(n));
        }).setNegativeButton(tr("Cancel"),null).show();
    }
}
