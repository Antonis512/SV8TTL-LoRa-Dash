package org.overmesh.android;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;

public class ConnectivityAdminSmoke {
    static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
    static byte[] b(String s){return s.getBytes(StandardCharsets.UTF_8);}
    static byte[] bytes(byte[] d,int f){return ConnectivityAdmin.bytes(d,f);}
    static long n(byte[] d,int f){return ConnectivityAdmin.number(d,f);}
    static byte[] body(byte[] frame){return bytes(bytes(bytes(frame,1),4),2);}
    static long id(byte[] frame){return n(bytes(frame,1),6);}
    static final class Result {
        ConnectivityAdmin.State state;String message="";boolean reconnect;int count;
        RadioProtocol.Events events=(RadioProtocol.Events)Proxy.newProxyInstance(RadioProtocol.Events.class.getClassLoader(),new Class[]{RadioProtocol.Events.class},(p,m,a)->{
            if(m.getName().equals("connectivityResult")){state=(ConnectivityAdmin.State)a[0];message=(String)a[1];reconnect=(boolean)a[2];count++;}return null;
        });
    }
    static byte[] metadata(boolean wifi,boolean ble){return new ProtoWire.Writer().bytes(13,new ProtoWire.Writer().varint(4,wifi?1:0).varint(5,ble?1:0).build()).build();}
    static byte[] response(int field,byte[] config,boolean key){
        ProtoWire.Writer w=new ProtoWire.Writer().bytes(6,new ProtoWire.Writer().bytes(field,config).build());if(key)w.bytes(101,new byte[]{9,8,7});return w.build();
    }
    // Meshtastic config.proto NetworkConfig: field 2 is skipped, SSID=3, PSK=4,
    // NTP=5, Ethernet=6, address mode=7, IPv4 config=8. Keep independent of production constants.
    static byte[] network=new ProtoWire.Writer().varint(1,1).bytes(3,b("Old network")).bytes(4,b("old-password")).bytes(5,b("ntp.example")).varint(6,1).varint(7,1).bytes(8,new byte[]{8,1}).varint(99,1234).build();
    static byte[] bluetooth=new ProtoWire.Writer().varint(1,0).varint(2,1).varint(3,123456).varint(99,42).build();
    static byte[] readMt(ConnectivityAdmin a,ConnectivityAdmin.Change change,Result result,boolean passkey){
        byte[] frame=a.start("!12345678",true,change);
        check(n(body(frame),12)==1,"Metadata requested first");
        a.receiveMt(0x12345678,6,id(frame),metadata(true,true),result.events);frame=a.next();
        check(n(body(frame),5)==3,"Read network");
        a.receiveMt(0x12345678,6,id(frame),response(4,network,passkey),result.events);frame=a.next();
        check(n(body(frame),5)==6,"Read Bluetooth");
        a.receiveMt(0x12345678,6,id(frame),response(7,bluetooth,passkey),result.events);
        return a.next();
    }
    static byte[] ack(ConnectivityAdmin a,byte[] frame,Result r){a.receiveMt(0x12345678,5,id(frame),new byte[0],r.events);return a.next();}
    static String command(byte[] frame){check(frame[0]==66,"Dedicated local CLI, never a mesh message");return new String(frame,4,frame.length-4,StandardCharsets.UTF_8);}
    static byte[] reply(ConnectivityAdmin a,byte[] frame,String text,Result r){
        byte[] payload=new byte[4+b(text).length];payload[0]=29;System.arraycopy(frame,1,payload,1,3);System.arraycopy(b(text),0,payload,4,b(text).length);
        a.receiveMc(payload,r.events);return a.next();
    }
    static byte[] readMc(ConnectivityAdmin a,ConnectivityAdmin.Change change,Result r){
        a.start("a".repeat(64),true,change);byte[] device=new byte[8];device[0]=13;device[1]=14;
        a.receiveMc(device,r.events);byte[] f=a.next();check(command(f).equals("get wifi.enabled"),"Probe capability before writes");
        f=reply(a,f,"> 0",r);check(command(f).equals("get wifi.ssid"),"Read SSID without reading password");
        return reply(a,f,"> Old network",r);
    }
    public static void main(String[] args){
        AtomicLong clock=new AtomicLong();Result r=new Result();ConnectivityAdmin a=new ConnectivityAdmin(false,clock::get);
        check(readMt(a,null,r,true)==null&&r.state.wifiSupported&&r.state.bleSupported&&r.state.ssid.equals("Old network"),"Read result capabilities and SSID");
        check(!a.blocked(),"Read leaves transport usable");
        r=new Result();byte[] f=readMt(a,new ConnectivityAdmin.Change(false,"","",false),r,true);
        check(n(body(f),64)==1,"Atomic begin before both config changes");
        a.receiveMt(0x99999999,5,id(f),new byte[0],r.events);check(a.next()==null,"Reject wrong node ACK");
        a.receiveMt(0x12345678,5,id(f)+1,new byte[0],r.events);check(a.next()==null,"Reject stale request ACK");
        f=ack(a,f,r);byte[] bt=bytes(bytes(body(f),34),7);
        check(n(bt,1)==1&&n(bt,2)==1&&n(bt,3)==123456&&n(bt,99)==42,"Enable BLE preserving pairing and unknown fields");
        check(Arrays.equals(bytes(body(f),101),new byte[]{9,8,7}),"Session key carried on write");
        f=ack(a,f,r);byte[] net=bytes(bytes(body(f),34),4);
        check(n(net,1)==0&&n(net,6)==0&&n(net,7)==1&&n(net,99)==1234,"BLE mode disables WiFi/ethernet but preserves address mode/unknown fields");
        check(Arrays.equals(bytes(net,3),b("Old network"))&&Arrays.equals(bytes(net,4),b("old-password"))&&Arrays.equals(bytes(net,8),new byte[]{8,1}),"SSID/password/static IP preserved");
        check(Arrays.equals(bytes(net,5),b("ntp.example")),"Bluetooth switch preserves NTP server");
        f=ack(a,f,r);check(n(body(f),65)==1,"Commit only after both ACKs");ack(a,f,r);
        check(r.reconnect&&a.blocked()&&r.message.contains("accepted"),"Commit acceptance not claimed as post-reboot verification");
        a.reset();r=new Result();f=readMt(a,new ConnectivityAdmin.Change(true,"New network","new-password",true),r,true);
        f=ack(a,f,r);check(n(bytes(bytes(body(f),34),7),1)==0,"WiFi mode disables BLE");f=ack(a,f,r);net=bytes(bytes(body(f),34),4);
        check(n(net,1)==1&&bytes(net,2)==null&&Arrays.equals(bytes(net,3),b("New network"))&&Arrays.equals(bytes(net,4),b("new-password")),"WiFi credentials encoded in official schema fields");
        check(Arrays.equals(bytes(net,5),b("ntp.example"))&&n(net,6)==1&&n(net,7)==1&&Arrays.equals(bytes(net,8),new byte[]{8,1})&&n(net,99)==1234,"WiFi change preserves unrelated network fields");
        clock.set(21000);a.poll(r.events);check(a.blocked()&&r.message.contains("Some settings")&&a.next()==null,"Partial write timeout cannot continue");
        a.reset();r=new Result();f=readMt(a,new ConnectivityAdmin.Change(true,"Old network","",false),r,true);
        f=ack(a,f,r);f=ack(a,f,r);net=bytes(bytes(body(f),34),4);
        check(Arrays.equals(bytes(net,3),b("Old network"))&&Arrays.equals(bytes(net,4),b("old-password")),"Keep saved password preserves actual PSK field");
        a.reset();r=new Result();f=readMt(a,new ConnectivityAdmin.Change(true,"Open network","",true),r,true);
        f=ack(a,f,r);f=ack(a,f,r);net=bytes(bytes(body(f),34),4);
        check(Arrays.equals(bytes(net,3),b("Open network"))&&Arrays.equals(bytes(net,4),new byte[0]),"Open network explicitly clears actual PSK field");
        a.reset();r=new Result();check(readMt(a,new ConnectivityAdmin.Change(true,"Old network","",false),r,false)==null,"Missing key blocks all writes");check(r.message.contains("session key"),"Clear missing key error");
        a.reset();r=new Result();check(readMt(a,new ConnectivityAdmin.Change(true,"Changed","",false),r,true)==null,"Changed SSID requires explicit password choice");
        // MC capability and protocol gating.
        ConnectivityAdmin mc=new ConnectivityAdmin(true,clock::get);r=new Result();mc.start("a".repeat(64),true,null);
        mc.receiveMc(new byte[]{13,13,0,0,1,0,0,0},r.events);check(mc.next()==null&&r.message.contains("protocol 14"),"Older firmware receives no unsupported CLI or setters");
        mc.reset();r=new Result();mc.start("a".repeat(64),true,null);mc.receiveMc(new byte[]{13,14,0,0,1,0,0,0},r.events);f=mc.next();
        reply(mc,f,"Unknown command",r);check(!r.state.wifiSupported&&!mc.blocked(),"No WiFi controls when command unavailable");
        mc.reset();r=new Result();f=readMc(mc,new ConnectivityAdmin.Change(true,"New network","new-password",true),r);
        check(command(f).equals("set wifi.ssid New network"),"MC set SSID first");
        check(mc.receiveMc(new byte[]{29,'f','f','|','>',' ','1'},r.events)&&mc.next()==null,"Unmatched CLI response ignored");
        f=reply(mc,f,"> wifi.ssid is now New network (set wifi.pwd too, then reboot)",r);
        check(command(f).equals("set wifi.pwd new-password"),"MC set password");f=reply(mc,f,"> wifi.pwd updated (reboot to apply)",r);
        check(command(f).equals("set wifi.enabled 1"),"Enable after credentials confirmed");f=reply(mc,f,"> wifi.enabled is now 1 (reboot to apply)",r);
        check(command(f).equals("get wifi.enabled"),"Read-back before reboot");f=reply(mc,f,"> 1",r);f=reply(mc,f,"> New network",r);
        check(Arrays.equals(f,new byte[]{19,'r','e','b','o','o','t'}),"Reboot after verified settings");mc.written(f,true,r.events);
        check(r.reconnect&&r.message.contains("Reboot command sent")&&!r.message.contains("new-password"),"Honest final result without credentials");
        mc.reset();r=new Result();f=readMc(mc,new ConnectivityAdmin.Change(false,"","",false),r);check(command(f).equals("set wifi.enabled 0"),"BLE mode disables WiFi only after confirmed BLE availability");
        reply(mc,f,"Error: unsupported",r);check(mc.blocked()&&mc.next()==null,"Rejected change stops transaction without reboot");
        mc.reset();r=new Result();mc.start("a".repeat(64),true,null);
        mc.receiveMc(new byte[]{13,14,0,0,1,0,0,0},r.events);f=mc.next();
        f=reply(mc,f,"> 1",r);reply(mc,f,">  Network with spaces  ",r);
        check(r.state.ssid.equals(" Network with spaces  "),"SSID whitespace survives read-back exactly");
        for(String bad:new String[]{"bad\nname","bad\rname","bad\0name","x".repeat(33)}){
            try{new ConnectivityAdmin.Change(true,bad,"password",true);throw new AssertionError("Invalid SSID accepted");}catch(IllegalArgumentException expected){}
        }
        MeshtasticProtocol protocol=new MeshtasticProtocol(clock::get);
        protocol.receive(new ProtoWire.Writer().bytes(3,new ProtoWire.Writer().varint(1,0x12345678).build()).build(),new Result().events);
        protocol.connectivitySettings(true,null);
        try{protocol.sendChannel(0,"blocked");throw new AssertionError("Chat overlapped connectivity operation");}catch(IllegalArgumentException expected){}
        try{protocol.loraSettings(null,false);throw new AssertionError("LoRa settings overlapped connectivity operation");}catch(IllegalArgumentException expected){}
        try{protocol.setFavorite("!12345679",true);throw new AssertionError("Favorite overlapped connectivity operation");}catch(IllegalArgumentException expected){}
        protocol.cancelAll();check(!protocol.connectivityAdmin().blocked(),"Disconnect releases operation state");
        System.out.println("Connectivity transactions: read, capability gates, correlated replies, preserved fields, atomic MT commit, MC read-back, failure and timeout checks passed");
    }
}
