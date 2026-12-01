package org.overmesh.android;

import java.lang.reflect.Proxy;
import java.util.Arrays;

public class LoRaSettingsSmoke {
    static long now;
    static byte[] saved;
    static boolean verified;
    static String message;
    static int results;
    static final RadioProtocol.Events events=(RadioProtocol.Events)Proxy.newProxyInstance(RadioProtocol.Events.class.getClassLoader(),new Class[]{RadioProtocol.Events.class},(p,m,a)->{
        if(m.getName().equals("loraSettingsResult")){saved=(byte[])a[0];verified=(boolean)a[1];message=(String)a[2];results++;}return null;
    });
    static void check(boolean value,String label){if(!value)throw new AssertionError(label);}
    static byte[] field(byte[] data,int field){ProtoWire.Reader r=new ProtoWire.Reader(data);while(r.next()){if(r.field==field)return r.bytes();r.skip();}throw new AssertionError("Missing field "+field);}
    static long number(byte[] data,int field){ProtoWire.Reader r=new ProtoWire.Reader(data);while(r.next()){if(r.field==field)return r.number();r.skip();}return 0;}
    static long request(byte[] frame){return number(field(frame,1),6);}
    static byte[] adminBody(byte[] frame){return field(field(field(frame,1),4),2);}
    static byte[] response(byte[] config,boolean key){ProtoWire.Writer w=new ProtoWire.Writer().bytes(6,new ProtoWire.Writer().bytes(6,config).build());if(key)w.bytes(101,new byte[]{9,8,7});return w.build();}
    static void little(byte[] b,int at,int v){for(int i=0;i<4;i++)b[at+i]=(byte)(v>>>(8*i));}
    static byte[] self(){byte[] b=new byte[58];b[0]=5;b[2]=20;b[3]=22;Arrays.fill(b,4,36,(byte)1);little(b,48,869495);little(b,52,62500);b[56]=8;b[57]=8;return b;}
    static byte[] info(){byte[] b=new byte[81];b[0]=13;b[1]=9;b[80]=1;return b;}
    static final String MC="01".repeat(32);
    public static void main(String[] args) throws Exception {
        LoRaSettingsAdmin mt=new LoRaSettingsAdmin(false,()->now);
        byte[] config=new ProtoWire.Writer().varint(1,1).varint(2,0).varint(7,3).varint(9,1).fixed32(14,Float.floatToIntBits(869.525f)).varint(105,1).build();
        byte[] read=mt.start("!12345678",null,false);
        check(number(adminBody(read),5)==5,"MT asks for LoRa config");
        int before=results;mt.receiveMt(2,6,request(read),response(config,true),events);mt.receiveMt(0x12345678,6,request(read)+1,response(config,true),events);
        check(results==before&&mt.active(),"MT wrong sender and request ignored");
        mt.receiveMt(0x12345678,6,request(read),response(config,true),events);
        check(Arrays.equals(saved,config)&&!mt.active(),"MT save retains complete LoRa data");
        read=mt.start("!12345678",config,false);
        mt.receiveMt(0x12345678,6,request(read),response(config,true),events);
        byte[] write=mt.next();check(Arrays.equals(field(field(adminBody(write),34),6),config),"MT restores LoRa only");
        check(Arrays.equals(field(adminBody(write),101),new byte[]{9,8,7}),"MT fresh admin key");
        mt.receiveMt(0x12345678,5,request(write),new byte[0],events);
        byte[] verify=mt.next();check(verify!=null,"MT ACK triggers read-back");
        byte[] reordered=new ProtoWire.Writer().varint(105,1).fixed32(14,Float.floatToIntBits(869.525f)).varint(9,1).varint(7,3).varint(1,1).build();
        mt.receiveMt(0x12345678,6,request(verify),response(reordered,false),events);
        check(verified,"MT field order and scalar defaults compare semantically");
        read=mt.start("!12345678",config,false);mt.receiveMt(0x12345678,6,request(read),response(config,false),events);
        check(mt.next()==null&&!mt.active()&&message.contains("session key"),"MT missing key prevents write");
        read=mt.start("!12345678",config,true);mt.receiveMt(0x12345678,6,request(read),response(new ProtoWire.Writer().varint(7,2).build(),true),events);
        check(!verified&&mt.next()==null,"MT check mismatch never writes");
        read=mt.start("!12345678",config,false);mt.receiveMt(0x12345678,5,request(read),new ProtoWire.Writer().varint(3,3).build(),events);
        check(!mt.active()&&!verified,"MT rejection not success");

        LoRaSettingsAdmin mc=new LoRaSettingsAdmin(true,()->now);
        check(Arrays.equals(mc.start(MC,null,false),new byte[]{22,3}),"MC reads capabilities first");
        mc.receiveMc(info(),events);check(Arrays.equals(mc.next(),new byte[]{1,0,0,0,0,0,0,0}),"MC fresh self-info request");
        mc.receiveMc(self(),events);byte[] profile=saved.clone();
        check(profile.length==12&&profile[10]==20&&profile[11]==1,"MC snapshot includes power and repeat");
        mc.start(MC,profile,false);mc.receiveMc(info(),events);mc.next();mc.receiveMc(self(),events);
        write=mc.next();check(write[0]==11&&write.length==12&&write[11]==1,"MC restore preserves repeat bit");
        check(mc.active(),"MC write not premature success");
        mc.receiveMc(new byte[]{0},events);check(Arrays.equals(mc.next(),new byte[]{12,20}),"MC power follows parameter ACK");
        mc.receiveMc(new byte[]{0},events);check(mc.next()[0]==22,"MC re-reads after both writes");
        mc.receiveMc(info(),events);mc.next();mc.receiveMc(self(),events);check(verified&&!mc.active(),"MC verified only after read-back");
        mc.start(MC,profile,true);mc.receiveMc(info(),events);mc.next();byte[] changed=self();changed[56]=9;mc.receiveMc(changed,events);
        check(!verified&&mc.next()==null,"MC read-only mismatch");
        byte[] tooPowerful=profile.clone();tooPowerful[10]=30;mc.start(MC,tooPowerful,false);mc.receiveMc(info(),events);mc.next();mc.receiveMc(self(),events);
        check(!mc.active()&&mc.next()==null&&message.contains("maximum"),"MC hardware power limit checked before either write");
        mc.start(MC,profile,false);mc.receiveMc(info(),events);mc.next();mc.receiveMc(self(),events);mc.next();mc.receiveMc(new byte[]{1,2},events);
        check(!verified&&mc.next()==null&&!mc.active(),"MC error stops remaining writes");
        mc.start(MC,null,false);now+=20001;mc.poll(events);check(mc.blocked()&&!mc.active(),"Timeout requires reconnect");
        check(mc.receiveMc(info(),events),"Late untagged response quarantined");
        mc.reset();mc.start(MC,null,false);mc.receiveMc(new byte[]{13,9},events);check(mc.blocked()&&!mc.active(),"Truncated new firmware capabilities fail safely");
        mc.reset();mc.start(MC,null,false);mc.receiveMc(info(),events);mc.next();byte[] wrong=self();wrong[4]=2;mc.receiveMc(wrong,events);
        check(!mc.active()&&saved==null,"Wrong radio identity cannot be saved");
        mc.reset();mc.start(MC,null,false);mc.receiveMc(new byte[]{13,8},events);mc.next();byte[] lowPower=self();lowPower[2]=-5;mc.receiveMc(lowPower,events);
        check(saved[10]==-5&&saved[11]==0,"Signed power and legacy repeat default preserved");
        mc.start(MC,profile,false);mc.receiveMc(new byte[]{13,8},events);mc.next();mc.receiveMc(self(),events);
        check(mc.next()==null&&message.contains("does not support"),"Firmware downgrade cannot silently drop client repeat");

        MeshCoreProtocol protocol=new MeshCoreProtocol(()->now,()->0);
        for(String name:new String[]{"ownKey","channelsLoaded"}){
            java.lang.reflect.Field f=MeshCoreProtocol.class.getDeclaredField(name);f.setAccessible(true);f.set(protocol,name.equals("ownKey")?MC:true);
        }
        check(protocol.loraSettings(null,false)[0]==22,"Protocol starts settings read");
        check(protocol.busyForSend()&&protocol.pollRadioUsage()==null,"Settings block sends and background polls");
        protocol.receive(info(),events);check(protocol.nextCommand()[0]==1,"Device info routed to settings, not contact sync");
        protocol.receive(self(),events);check(protocol.nextCommand()==null&&!protocol.loraAdmin().active(),"Self info completes save without restarting connection sync");
        protocol.loraSettings(null,false);now+=20001;protocol.poll(events);check(protocol.loraAdmin().blocked(),"Protocol forwards settings timeout");
        protocol.initialCommand();check(!protocol.loraAdmin().blocked(),"Reconnection clears quarantine");
        System.out.println("LoRa settings save/load/check, sequencing, identity, rejection, timeout and read-back checks passed");
    }
}
