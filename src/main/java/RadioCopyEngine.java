package org.overmesh.android;

import java.util.*;
import java.util.function.*;

/** One local, main-thread transaction. No retries of writes after timeout/disconnection. */
final class RadioCopyEngine {
    interface Result {void done(RadioCopyData data,String error);}
    private interface Reply {boolean accept(byte[] value);}
    private static final class Step {
        final Supplier<byte[]> request;final Reply reply;final String label;
        Step(String label,Supplier<byte[]> request,Reply reply){this.label=label;this.request=request;this.reply=reply;}
    }
    private final boolean mc;private final String id;private final Consumer<byte[]> send;private final LongSupplier clock;
    private final ArrayDeque<Step> steps=new ArrayDeque<>();private Step current;private Result result;
    private String cliPrefix="";private static int cliTag;
    private RadioCopyData snapshot;private byte[] passkey=new byte[0],lastFrame;private long requestId,deadline,started;
    boolean changed,committing,wifi,contactsOnly;
    RadioCopyEngine(boolean mc,String id,Consumer<byte[]> send,LongSupplier clock){this.mc=mc;this.id=id;this.send=send;this.clock=clock;}
    boolean active(){return result!=null;}
    String progress(){return current==null?"Reading radio…":current.label;}
    /** About how many nodes the radio holds, for the percentage while its list is read. */
    int expected;
    private Step list;private double finished;private int shown;
    /** Reading the node list is one step with many answers, so it counts for more than one. */
    private double weight(Step step){return step==list?Math.max(4,expected/4.0):1;}
    /** How much of this read or write is done, 0 to 99; never goes back. -1 when nothing is running. */
    int percent(){
        if(!active())return -1;
        double left=0,part=0;for(Step step:steps)left+=weight(step);
        if(current!=null){left+=weight(current);if(current==list&&expected>0)part=weight(list)*Math.min(1,snapshot.retained.size()/(double)expected);}
        if(finished+left>0)shown=Math.max(shown,(int)Math.min(99,100*(finished+part)/(finished+left)));
        return shown;
    }
    private void add(String label,Supplier<byte[]> request,Reply reply){steps.add(new Step(label,request,reply));}
    private void advance(){
        if(current!=null)finished+=weight(current);
        current=steps.poll();if(current==null){finish("");return;}
        deadline=clock.getAsLong()+30000;started=clock.getAsLong();lastFrame=current.request.get();send.accept(lastFrame);
    }
    void tick(){if(active()&&(clock.getAsLong()>deadline||clock.getAsLong()-started>300000))fail("Radio operation timed out. Reconnect before retrying; no writes will be retried automatically.");}
    void written(byte[] frame,boolean success){if(active()&&Arrays.equals(lastFrame,frame)){if(!success)fail("Radio command could not be written. Reconnect before retrying.");else if(mc)restarting();}}
    /** The radio leaves by itself after a commit, usually before it can confirm it. Only a later read-back proves the copy. */
    boolean restarting(){if(!active()||!committing)return false;finish("");return true;}
    void fail(String error){if(active())finish(error+(changed?" Some values may already have changed. The destination backup is retained.":""));}
    private void finish(String error){Result callback=result;result=null;current=null;steps.clear();passkey=new byte[0];if(callback!=null)callback.done(snapshot,error);}
    void read(String name,boolean contactsOnly,Result callback){
        if(active())throw new IllegalStateException("Operation in progress");result=callback;this.contactsOnly=contactsOnly;snapshot=new RadioCopyData();snapshot.mc=mc;snapshot.id=id;snapshot.name=name;
        if(mc){
            add("Reading radio capabilities…",()->new byte[]{22,3},p->{
                if(type(p)!=13)return false;if(p.length<80)throw new IllegalArgumentException("Incomplete radio capabilities");
                snapshot.protocol=p[1]&255;snapshot.capacity=(p[2]&255)*2;
                snapshot.model=RadioCopyData.cString(p,20,60);snapshot.firmware=RadioCopyData.cString(p,60,80);
                if(!contactsOnly){
                    int count=p[3]&255;if(count<1||count>40)throw new IllegalArgumentException("Invalid reported channel capacity");
                    byte repeat=p.length>80?p[80]:0;
                    add("Reading radio settings…",()->new byte[]{1,0,0,0,0,0,0,0},self->{
                        if(type(self)!=5)return false;if(self.length<58||!RadioCopyData.hex(self,4,32).equalsIgnoreCase(id))throw new IllegalArgumentException("Radio identity changed");
                        byte[] fixed=new byte[9];fixed[0]=14;System.arraycopy(self,36,fixed,1,8);snapshot.values.put("fixed",fixed);snapshot.maxPower=self[3];byte[] lora=new byte[12];System.arraycopy(self,48,lora,0,10);lora[10]=self[2];lora[11]=repeat;LoRaSettingsAdmin.validate(true,lora);snapshot.values.put("lora",lora);
                        if(snapshot.protocol>=7)snapshot.values.put("behaviour",new byte[]{38,self[47],self[46],self[45],self[44]});return true;
                    });
                    for(int i=0;i<count;i++){final int slot=i;add("Reading channels…",()->new byte[]{31,(byte)slot},ch->{if(type(ch)!=18||ch.length<50||(ch[1]&255)!=slot)return false;snapshot.values.put("ch"+slot,Arrays.copyOf(ch,50));return true;});}
                }
                if(!contactsOnly&&snapshot.protocol>=14)mcCli("Reading Wi-Fi capabilities…","get wifi.enabled",false,reply->{
                    if(!reply.equals("> 0")&&!reply.equals("> 1"))return;
                    boolean enabled=reply.equals("> 1");
                    mcCli("Reading Wi-Fi settings…","get wifi.ssid",false,ssidReply->{
                        if(!ssidReply.startsWith("> "))return;String ssid=ssidReply.substring(2);if(ssid.equals("(not set)"))ssid="";final String nameValue=ssid;
                        mcCli("Reading Wi-Fi settings…","get wifi.pwd",false,passwordReply->{
                            if(!passwordReply.startsWith("> "))return;String pwd=passwordReply.substring(2);
                            validateWifiText(nameValue,32);validateWifiText(pwd,63);
                            snapshot.values.put("wifi",new ProtoWire.Writer().varint(1,enabled?1:0).bytes(3,nameValue.getBytes(java.nio.charset.StandardCharsets.UTF_8)).bytes(4,pwd.getBytes(java.nio.charset.StandardCharsets.UTF_8)).build());
                        });
                    });
                });
                addContacts();return true;
            });
        }else{
            mtRead("Reading radio capabilities…",new ProtoWire.Writer().varint(12,1).build(),13,false,metadata->{snapshot.firmware=RadioCopyData.text(metadata,1);snapshot.model=Long.toString(RadioCopyData.number(metadata,9));wifi=RadioCopyData.number(metadata,4)!=0;});
            if(!contactsOnly){
                for(int slot=0;slot<8;slot++){final int i=slot;mtRead("Reading channels…",new ProtoWire.Writer().varint(1,slot+1).build(),2,false,ch->{if(RadioCopyData.number(ch,1)!=i)throw new IllegalArgumentException("Unexpected channel slot");snapshot.values.put("ch"+i,ch);});}
                for(int config:new int[]{0,1,2,3,5}){final int c=config;mtRead("Reading settings…",new ProtoWire.Writer().varint(5,c).build(),6,true,wrapper->{byte[] value=ConnectivityAdmin.bytes(wrapper,c+1);if(value==null)throw new IllegalArgumentException("Unexpected configuration response");if(c!=3||wifi)snapshot.values.put("c"+c,value);});}
                mtRead("Reading MQTT settings…",new ProtoWire.Writer().varint(7,0).build(),8,true,wrapper->{byte[] value=ConnectivityAdmin.bytes(wrapper,1);if(value!=null)snapshot.values.put("m0",value);});
            }
            addContacts();
        }
        advance();
    }
    private void addContacts(){
        if(mc)add("Reading contacts…",()->new byte[]{4},p->{
            if(type(p)==2){snapshot.contacts.clear();snapshot.retained.clear();if(p.length>=5)expected=(p[1]&255)|(p[2]&255)<<8;return false;}
            if(type(p)==3){byte[] c=RadioCopyData.mcContact(p);String key=RadioCopyData.hex(c,1,32);snapshot.contacts.put(key,c);snapshot.retained.put(key,RadioCopyData.mcMark(p));deadline=clock.getAsLong()+30000;}
            return type(p)==4;
        });
        else add("Reading nodes…",()->new ProtoWire.Writer().varint(3,69421).build(),p->{
            ProtoWire.Reader r=new ProtoWire.Reader(p);boolean done=false;
            while(r.next()){if(r.field==4){byte[] node=r.bytes();long nodeNum=RadioCopyData.number(node,1);if(nodeNum!=0&&nodeNum!=0xffffffffL)snapshot.retained.put(String.format(Locale.ROOT,"!%08x",nodeNum),RadioCopyData.mtMark(node));byte[] c=RadioCopyData.mtContact(node);if(c!=null){String nodeId=String.format(Locale.ROOT,"!%08x",RadioCopyData.number(c,1));snapshot.contacts.put(nodeId,c);byte[] position=RadioCopyData.bytes(node,3);if(!contactsOnly&&nodeId.equals(id)&&RadioCopyData.pick(position,1,2).length>=10)snapshot.values.put("fixed",RadioCopyData.pick(position,1,2,3));}deadline=clock.getAsLong()+30000;}else if(r.field==7)done=r.number()==69421;else r.skip();}return done;
        });
        list=steps.peekLast();
    }
    private static int type(byte[] p){return p.length==0?-1:p[0]&255;}
    private byte[] admin(byte[] body,boolean response,boolean write){
        if(write){if(passkey.length==0)throw new IllegalArgumentException("Radio did not provide an admin session key");body=concat(body,new ProtoWire.Writer().bytes(101,passkey).build());changed=true;}
        requestId=Integer.toUnsignedLong(new java.security.SecureRandom().nextInt());if(requestId==0)requestId=1;
        byte[] data=new ProtoWire.Writer().varint(1,6).bytes(2,body).varint(3,response?1:0).build();
        return new ProtoWire.Writer().bytes(1,new ProtoWire.Writer().fixed32(2,Long.parseLong(id.substring(1),16)).bytes(4,data).fixed32(6,requestId).varint(9,0).varint(10,1).build()).build();
    }
    private byte[] response(byte[] frame,int expected,boolean optional){
        byte[] packet=ConnectivityAdmin.bytes(frame,2);if(packet==null||RadioCopyData.number(packet,1)!=Long.parseLong(id.substring(1),16)||RadioCopyData.number(packet,14)!=0)return null;
        byte[] data=RadioCopyData.bytes(packet,4);if(RadioCopyData.number(data,6)!=requestId)return null;
        int port=(int)RadioCopyData.number(data,1);byte[] body=RadioCopyData.bytes(data,2);
        if(port==5){long error=RadioCopyData.number(body,3);if(error!=0){if(optional)return new byte[0];throw new IllegalArgumentException("Radio rejected the operation (code "+error+")");}return expected==0?new byte[0]:null;}
        if(port!=6)return null;byte[] key=RadioCopyData.bytes(body,101);if(key.length>0)passkey=key;
        return ConnectivityAdmin.bytes(body,expected);
    }
    private static void validateWifiText(String text,int max){if(text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>max||text.indexOf('\n')>=0||text.indexOf('\r')>=0||text.indexOf('\0')>=0)throw new IllegalArgumentException("Unsupported Wi-Fi credential format");}
    private void mcCli(String label,String command,boolean write,Consumer<String> accept){
        add(label,()->{cliPrefix=String.format(Locale.ROOT,"%02x|",(++cliTag)&255);if(write)changed=true;return concat(new byte[]{66},(cliPrefix+command).getBytes(java.nio.charset.StandardCharsets.UTF_8));},p->{
            if(type(p)!=29)return false;String reply=new String(p,1,p.length-1,java.nio.charset.StandardCharsets.UTF_8);if(!reply.startsWith(cliPrefix))return false;accept.accept(reply.substring(3));return true;
        });
    }
    private void mtRead(String label,byte[] request,int field,boolean optional,Consumer<byte[]> accept){
        add(label,()->admin(request,true,false),p->{byte[] value=response(p,field,optional);if(value==null)return false;
            if(optional&&value.length==0){snapshot.unavailable.add(label);return true;}accept.accept(value);return true;});
    }
    private void mtWrite(String label,byte[] request){add(label,()->admin(request,false,true),p->response(p,0,false)!=null);}
    private void mcWrite(String label,byte[] request){add(label,()->{changed=true;return request;},p->type(p)==0);}
    void apply(RadioCopyData plan,Result callback){
        if(active())throw new IllegalStateException("Operation in progress");
        if(mc!=plan.mc||!id.equals(plan.id))throw new IllegalArgumentException("Destination identity changed");
        result=callback;snapshot=plan;
        if(!mc){
            mtRead("Authorizing local settings…",new ProtoWire.Writer().varint(3,1).build(),4,false,owner->{});
            // Settings and channels first. They restart the radio, so the nodes follow after it reconnects and is verified.
            if(!plan.values.isEmpty())mtWrite("Beginning settings copy…",new ProtoWire.Writer().varint(64,1).build());
            else{
                for(byte[] c:plan.contacts.values())mtWrite("Adding missing nodes…",new ProtoWire.Writer().bytes(66,c).build());
                for(String node:plan.unstar())mtWrite("Removing extra stars…",new ProtoWire.Writer().varint(40,Long.parseLong(node.substring(1),16)).build());
            }
        }
        for(Map.Entry<String,byte[]> e:plan.values.entrySet()){
            String k=e.getKey();byte[] value=e.getValue();
            if(k.startsWith("ch")){
                if(mc){byte[] cmd=value.clone();cmd[0]=32;mcWrite("Replacing channels and keys…",cmd);}
                else mtWrite("Replacing channels and keys…",new ProtoWire.Writer().bytes(33,value).build());
            }else if(mc){
                if(k.equals("lora")){LoRaSettingsAdmin.validate(true,value);byte[] cmd=new byte[12];cmd[0]=11;System.arraycopy(value,0,cmd,1,10);cmd[11]=value[11];mcWrite("Copying LoRa settings…",cmd);mcWrite("Copying transmit power…",new byte[]{12,value[10]});}
                else if(k.equals("wifi")){
                    String ssid=RadioCopyData.text(value,3),pwd=RadioCopyData.text(value,4);validateWifiText(ssid,32);validateWifiText(pwd,63);
                    mcCli("Copying Wi-Fi settings…","set wifi.ssid "+ssid,true,r->{if(!r.startsWith("> wifi.ssid is now "))throw new IllegalArgumentException("Wi-Fi name update rejected");});
                    mcCli("Copying Wi-Fi settings…","set wifi.pwd "+pwd,true,r->{if(!r.startsWith("> wifi.pwd updated"))throw new IllegalArgumentException("Wi-Fi password update rejected");});
                    mcCli("Copying Wi-Fi settings…","set wifi.enabled "+(RadioCopyData.number(value,1)==0?0:1),true,r->{if(!r.startsWith("> wifi.enabled is now "))throw new IllegalArgumentException("Wi-Fi mode update rejected");});
                }
                else if(k.equals("fixed"))mcWrite("Copying fixed coordinates…",value);
                else if(k.equals("behaviour"))mcWrite("Copying device behaviour…",value);
                else throw new IllegalArgumentException("Unsupported settings category");
            }else{
                if(k.equals("fixed"))mtWrite("Copying fixed coordinates…",new ProtoWire.Writer().bytes(41,value).build());
                else if(k.equals("m0"))mtWrite("Copying MQTT settings…",new ProtoWire.Writer().bytes(35,new ProtoWire.Writer().bytes(1,value).build()).build());
                else {RadioCopyData.fields(k);int c=Integer.parseInt(k.substring(1));mtWrite("Copying "+RadioCopyData.category(k)+"…",new ProtoWire.Writer().bytes(34,new ProtoWire.Writer().bytes(c+1,value).build()).build());}
            }
        }
        if(mc)for(byte[] c:plan.contacts.values())mcWrite("Adding missing contacts…",c);
        if(mc&&plan.values.containsKey("wifi"))add("Restarting radio…",()->{committing=true;return new byte[]{19,'r','e','b','o','o','t'};},p->false);
        if(!mc&&!plan.values.isEmpty())add("Committing settings; the radio may restart…",()->{committing=true;return admin(new ProtoWire.Writer().varint(65,1).build(),false,true);},p->response(p,0,false)!=null);
        advance();
    }
    boolean receive(byte[] frame){
        if(!active()||current==null)return false;
        boolean consume=mc?type(frame)<128&&type(frame)!=7&&type(frame)!=8&&type(frame)!=16&&type(frame)!=17&&type(frame)!=27:matchedMt(frame);
        try{
            if(mc&&type(frame)==1)throw new IllegalArgumentException("Radio rejected the operation (code "+(frame.length>1?frame[1]&255:-1)+")");
            Step step=current;boolean done=step.reply.accept(frame);if(done&&active()&&current==step)advance();
        }catch(RuntimeException error){fail(error.getMessage()==null?"Invalid radio response":error.getMessage());}
        // Consume protocol replies, but keep unsolicited message/advert traffic flowing.
        return consume;
    }
    private boolean matchedMt(byte[] frame){
        try{
            if(ConnectivityAdmin.bytes(frame,4)!=null||RadioCopyData.number(frame,7)==69421)return true;
            byte[] p=RadioCopyData.bytes(frame,2);byte[] d=RadioCopyData.bytes(p,4);
            return RadioCopyData.number(p,1)==Long.parseLong(id.substring(1),16)&&RadioCopyData.number(p,14)==0&&RadioCopyData.number(d,6)==requestId;
        }catch(IllegalArgumentException e){return false;}
    }
    static byte[] concat(byte[] a,byte[] b){byte[] result=Arrays.copyOf(a,a.length+b.length);System.arraycopy(b,0,result,a.length,b.length);return result;}
}
