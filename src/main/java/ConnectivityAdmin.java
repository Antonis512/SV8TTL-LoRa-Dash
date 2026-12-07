package org.overmesh.android;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;
import java.util.function.LongSupplier;

/** Local connectivity changes only. Credentials stay in memory, never in chat or backups. */
final class ConnectivityAdmin {
    // meshtastic/config.proto NetworkConfig skips field 2; these IDs are not sequential.
    private static final int MT_WIFI_ENABLED=1,MT_WIFI_SSID=3,MT_WIFI_PSK=4,MT_ETH_ENABLED=6;
    static final class State {
        boolean wifiSupported,bleSupported,wifiEnabled,bleEnabled;
        String ssid="";
    }
    static final class Change {
        final boolean wifi,replacePassword;
        final String ssid,password;
        Change(boolean wifi,String ssid,String password,boolean replacePassword){
            this.wifi=wifi;this.ssid=ssid;this.password=password;this.replacePassword=replacePassword;
            if(wifi){
                validateText(ssid,1,32,"Wi-Fi name must contain 1–32 UTF-8 bytes.");
                if(replacePassword){
                    validateText(password,0,63,"Wi-Fi password must be empty or contain 8–63 UTF-8 bytes.");
                    if(!password.isEmpty()&&password.getBytes(StandardCharsets.UTF_8).length<8)
                        throw new IllegalArgumentException("Wi-Fi password must be empty or contain 8–63 UTF-8 bytes.");
                }
            }
        }
    }
    private static void validateText(String value,int min,int max,String message){
        int length=value.getBytes(StandardCharsets.UTF_8).length;
        if(length<min||length>max||value.chars().anyMatch(c->c<32||c==127))throw new IllegalArgumentException(message);
    }
    final boolean mc;
    private final LongSupplier clock;
    private int stage,tagCounter;
    private long deadline,ownNode,requestId;
    private boolean stalled,wrote,viaBle;
    private byte[] network,bluetooth,key,queued,lastFrame;
    private String prefix="";
    private Change change;
    private State state;
    ConnectivityAdmin(boolean mc,LongSupplier clock){this.mc=mc;this.clock=clock;}
    boolean active(){return stage!=0;}
    boolean blocked(){return active()||stalled;}
    boolean changing(){return change!=null||wrote;}
    void reset(){stage=0;stalled=false;wrote=false;clearSecrets();state=null;}
    private void clearSecrets(){network=bluetooth=key=queued=lastFrame=null;change=null;}
    byte[] start(String device,boolean connectedByBle,Change requested){
        if(blocked())throw new IllegalArgumentException("Wait for connectivity settings, or reconnect after an unconfirmed change.");
        if(!mc){if(!device.matches("![0-9a-fA-F]{8}"))throw new IllegalArgumentException("Wait for the radio identity.");ownNode=Long.parseLong(device.substring(1),16);}
        viaBle=connectedByBle;change=requested;wrote=false;state=new State();
        stage(1);return remember(mc?new byte[]{22,3}:admin(new ProtoWire.Writer().varint(12,1).build(),true));
    }
    private void stage(int value){stage=value;deadline=clock.getAsLong()+20000;}
    private byte[] remember(byte[] frame){lastFrame=frame.clone();return frame;}
    private void queue(byte[] frame){queued=remember(frame);}
    byte[] next(){byte[] result=queued;queued=null;return result;}
    byte[] poll(RadioProtocol.Events events){
        if(active()&&clock.getAsLong()>=deadline)fail(events,"Connectivity operation timed out. Reconnect and read the settings before retrying.");
        return next();
    }
    private void finish(RadioProtocol.Events events,String message,boolean reconnect){
        State result=state;stage=0;stalled=reconnect;clearSecrets();
        events.connectivityResult(result,message,reconnect);
    }
    private void fail(RadioProtocol.Events events,String message){
        boolean uncertain=wrote;stage=0;stalled=true;clearSecrets();
        events.connectivityResult(null,message+(uncertain?" Some settings may already have changed.":" No settings change was confirmed."),true);
    }
    void written(byte[] frame,boolean success,RadioProtocol.Events events){
        if(!active()||!Arrays.equals(frame,lastFrame))return;
        if(!success){fail(events,"Connectivity command could not be written. Reconnect and read settings.");return;}
        if(mc&&stage==19)finish(events,"Settings read-back matched. Reboot command sent; reconnect and read settings to confirm the active connection.",true);
    }
    private byte[] admin(byte[] body,boolean response){
        requestId=Integer.toUnsignedLong(new SecureRandom().nextInt());if(requestId==0)requestId=1;
        byte[] data=new ProtoWire.Writer().varint(1,6).bytes(2,body).varint(3,response?1:0).build();
        return new ProtoWire.Writer().bytes(1,new ProtoWire.Writer().fixed32(2,ownNode).bytes(4,data).fixed32(6,requestId).varint(9,0).varint(10,1).build()).build();
    }
    private byte[] mtRead(int config){return admin(new ProtoWire.Writer().varint(5,config).build(),true);}
    private byte[] mtWrite(byte[] operation){
        if(key==null||key.length==0)throw new IllegalArgumentException("Radio did not provide an admin session key.");
        ByteArrayOutputStream body=new ByteArrayOutputStream();body.write(operation,0,operation.length);
        byte[] auth=new ProtoWire.Writer().bytes(101,key).build();body.write(auth,0,auth.length);
        wrote=true;return admin(body.toByteArray(),false);
    }
    private byte[] mtConfig(int field,byte[] config){return mtWrite(new ProtoWire.Writer().bytes(34,new ProtoWire.Writer().bytes(field,config).build()).build());}
    void receiveMt(long from,int port,long reply,byte[] body,RadioProtocol.Events events){
        if(!active()||from!=ownNode||reply!=requestId||body==null)return;
        try{
            if(port==5){
                long error=number(body,3);
                if(error!=0){fail(events,"Radio rejected connectivity settings (code "+error+").");return;}
                if(stage==4){stage(5);queue(mtConfig(7,bluetooth));}
                else if(stage==5){stage(6);queue(mtConfig(4,network));}
                else if(stage==6){stage(7);queue(mtWrite(new ProtoWire.Writer().varint(65,1).build()));}
                else if(stage==7)finish(events,"Radio accepted the connectivity changes. It may reboot; reconnect and read settings to verify.",true);
                return;
            }
            if(port!=6)return;
            byte[] sessionKey=bytes(body,101);if(sessionKey!=null&&sessionKey.length>0)key=sessionKey;
            if(stage==1){
                byte[] metadata=bytes(body,13);if(metadata==null)return;
                state.wifiSupported=number(metadata,4)!=0;state.bleSupported=number(metadata,5)!=0;
                stage(2);queue(mtRead(3));
            }else if(stage==2||stage==3){
                byte[] config=bytes(body,6);if(config==null)return;
                byte[] value=bytes(config,stage==2?4:7);if(value==null)return;
                if(stage==2){network=value;state.wifiEnabled=number(value,MT_WIFI_ENABLED)!=0;state.ssid=text(value,MT_WIFI_SSID);stage(3);queue(mtRead(6));}
                else{
                    bluetooth=value;state.bleEnabled=number(value,1)!=0;
                    if(change==null){finish(events,"Connectivity settings read from the radio.",false);return;}
                    validateCapabilities();
                    // Preserve DHCP/static IP, pairing mode/PIN and all unknown protobuf fields.
                    Map<Integer,byte[]> net=new HashMap<>(),ble=new HashMap<>();
                    net.put(MT_WIFI_ENABLED,new ProtoWire.Writer().varint(MT_WIFI_ENABLED,change.wifi?1:0).build());
                    if(change.wifi){
                        net.put(MT_WIFI_SSID,new ProtoWire.Writer().bytes(MT_WIFI_SSID,change.ssid.getBytes(StandardCharsets.UTF_8)).build());
                        if(change.replacePassword)net.put(MT_WIFI_PSK,new ProtoWire.Writer().bytes(MT_WIFI_PSK,change.password.getBytes(StandardCharsets.UTF_8)).build());
                    }else{net.put(MT_ETH_ENABLED,new ProtoWire.Writer().varint(MT_ETH_ENABLED,0).build());}
                    // Wi-Fi mode explicitly disables BLE; Bluetooth mode restores it atomically.
                    ble.put(1,new ProtoWire.Writer().varint(1,change.wifi?0:1).build());
                    network=replace(network,net);bluetooth=replace(bluetooth,ble);
                    stage(4);queue(mtWrite(new ProtoWire.Writer().varint(64,1).build()));
                }
            }
        }catch(IllegalArgumentException error){fail(events,error.getMessage());}
    }
    private void validateCapabilities(){
        if(change.wifi&&!state.wifiSupported)throw new IllegalArgumentException("This firmware does not expose Wi-Fi settings.");
        if(!change.wifi&&!state.bleSupported)throw new IllegalArgumentException("Bluetooth availability could not be confirmed on this firmware.");
        if(change.wifi&&!change.replacePassword&&!change.ssid.equals(state.ssid))throw new IllegalArgumentException("Enter a password (or select an open network) when changing the Wi-Fi name.");
    }
    private byte[] cli(String command){
        prefix=String.format(Locale.ROOT,"%02x|",(++tagCounter)&255);
        byte[] text=(prefix+command).getBytes(StandardCharsets.UTF_8),frame=new byte[text.length+1];frame[0]=66;System.arraycopy(text,0,frame,1,text.length);return frame;
    }
    private void mcQueue(int next,String command){stage(next);queue(cli(command));}
    boolean receiveMc(byte[] packet,RadioProtocol.Events events){
        if(packet.length==0)return false;int type=packet[0]&255;
        if(stalled)return type==29;
        if(!active())return false;
        if(type==1){fail(events,"Firmware rejected the connectivity command.");return true;}
        if(stage==1&&type==13){
            if(packet.length<8||(packet[1]&255)<14){finish(events,"This MeshCore firmware lacks the local settings command (protocol 14 required). Use compatible firmware to configure Wi-Fi here.",false);return true;}
            state.bleSupported=viaBle||packet[4]!=0||packet[5]!=0||packet[6]!=0||packet[7]!=0;
            state.bleEnabled=state.bleSupported;
            mcQueue(2,"get wifi.enabled");return true;
        }
        if(type!=29)return false;
        String reply=new String(packet,1,packet.length-1,StandardCharsets.UTF_8);
        if(!reply.startsWith(prefix))return true;
        // Firmware sends the exact reply bytes; SSID whitespace is significant.
        reply=reply.substring(3);
        try{
            if(stage==2){
                if(!reply.equals("> 0")&&!reply.equals("> 1")){
                    if(change!=null)throw new IllegalArgumentException("This MeshCore firmware does not expose Wi-Fi switching.");
                    finish(events,"Wi-Fi switching is not supported by this firmware. Bluetooth is controlled by its firmware build.",false);return true;
                }
                state.wifiSupported=true;state.wifiEnabled=reply.endsWith("1");mcQueue(3,"get wifi.ssid");
            }else if(stage==3){
                if(!reply.startsWith("> "))throw new IllegalArgumentException("Could not read the Wi-Fi name.");
                state.ssid=reply.substring(2);if(state.ssid.equals("(not set)"))state.ssid="";
                if(change==null){finish(events,"Connectivity settings read from the radio. MeshCore Bluetooth availability is determined by the firmware build.",false);return true;}
                validateCapabilities();wrote=true;
                if(change.wifi)mcQueue(10,"set wifi.ssid "+change.ssid);else mcQueue(12,"set wifi.enabled 0");
            }else if(stage==10){
                if(!reply.startsWith("> wifi.ssid is now "))throw new IllegalArgumentException("Wi-Fi name update was not confirmed.");
                if(change.replacePassword)mcQueue(11,"set wifi.pwd "+change.password);else mcQueue(12,"set wifi.enabled 1");
            }else if(stage==11){
                if(!reply.startsWith("> wifi.pwd updated"))throw new IllegalArgumentException("Wi-Fi password update was not confirmed.");
                mcQueue(12,"set wifi.enabled 1");
            }else if(stage==12){
                if(!reply.startsWith("> wifi.enabled is now "+(change.wifi?1:0)))throw new IllegalArgumentException("Wi-Fi enable state was not confirmed.");
                mcQueue(13,"get wifi.enabled");
            }else if(stage==13){
                if(!reply.equals(change.wifi?"> 1":"> 0"))throw new IllegalArgumentException("Wi-Fi read-back did not match.");
                mcQueue(14,"get wifi.ssid");
            }else if(stage==14){
                if(change.wifi&&!reply.equals("> "+change.ssid))throw new IllegalArgumentException("Wi-Fi name read-back did not match.");
                stage(19);queue(new byte[]{19,'r','e','b','o','o','t'});
            }
        }catch(IllegalArgumentException error){fail(events,error.getMessage());}
        return true;
    }
    static byte[] bytes(byte[] data,int field){ProtoWire.Reader r=new ProtoWire.Reader(data);byte[] result=null;while(r.next()){if(r.field==field)result=r.bytes();else r.skip();}return result;}
    static long number(byte[] data,int field){ProtoWire.Reader r=new ProtoWire.Reader(data);long result=0;while(r.next()){if(r.field==field)result=r.number();else r.skip();}return result;}
    private static String text(byte[] data,int field){byte[] value=bytes(data,field);return value==null?"":new String(value,StandardCharsets.UTF_8);}
    static byte[] replace(byte[] original,Map<Integer,byte[]> changes){
        ByteArrayOutputStream out=new ByteArrayOutputStream();ProtoWire.Reader r=new ProtoWire.Reader(original);int start=0;
        while(r.next()){int field=r.field;r.skip();int end=r.position();if(!changes.containsKey(field))out.write(original,start,end-start);start=end;}
        for(int field:new TreeSet<>(changes.keySet())){byte[] value=changes.get(field);out.write(value,0,value.length);}return out.toByteArray();
    }
}
