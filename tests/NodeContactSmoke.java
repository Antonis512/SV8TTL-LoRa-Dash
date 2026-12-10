package org.overmesh.android;

import java.util.*;
import java.nio.charset.StandardCharsets;
import java.lang.reflect.Proxy;

public final class NodeContactSmoke {
    static int checks;
    static void check(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
    static void bad(String s){try{NodeContact.parse(s);throw new AssertionError("Accepted invalid contact");}catch(IllegalArgumentException expected){checks++;}}
    public static void main(String[] args){
        byte[] key=new byte[32];Arrays.fill(key,(byte)7);
        NodeContact mc=NodeContact.mc(key,2,"Hill & Λόφος");
        check(NodeContact.parse(mc.link).name.equals(mc.name),"Unicode/query escaping round trip");
        check(mc.contact[0]==9&&mc.contact[34]==0&&(mc.contact[35]&255)==255&&mc.contact[132]==0,"MC no flags, route or heard time");
        byte[] user=new ProtoWire.Writer().bytes(1,"!12345678".getBytes()).bytes(2,"Public node".getBytes()).bytes(3,"PN".getBytes()).bytes(4,new byte[6]).bytes(8,key).build();
        byte[] shared=new ProtoWire.Writer().varint(1,0x12345678).bytes(2,user).varint(3,1).varint(4,1).bytes(99,key).build();
        NodeContact mt=NodeContact.mt(shared),round=NodeContact.parse(mt.link);
        check(round.id.equals("!12345678")&&round.name.equals("Public node"),"MT official URL round trip");
        check(RadioCopyData.bytes(round.contact,99).length==0&&RadioCopyData.number(round.contact,3)==0&&RadioCopyData.number(round.contact,4)==0,"Trust and ignore flags removed");
        check(RadioCopyData.bytes(RadioCopyData.bytes(round.contact,2),4).length==0,"Deprecated MAC not shared");
        check(Arrays.equals(RadioCopyData.bytes(RadioCopyData.bytes(round.contact,2),8),key),"Public key preserved");
        bad("https://meshtastic.org/e/#abc");bad(mt.link.replace("meshtastic.org","meshtastic.org.evil"));bad(mt.link.replace("https:","javascript:"));bad(mt.link.replace("/v/","/v/?x=y"));
        bad(mc.link+"&type=1");bad(mc.link.replace("type=2","type=7"));bad(mc.link.replace("public_key=","public_key=00"));bad(mc.link.replace("name=","name=%00"));bad(mc.link.replace("contact/add","channel/add"));bad("x".repeat(4097));bad(null);
        for(int i=0;i<shared.length;i++){byte[] partial=Arrays.copyOf(shared,i);try{NodeContact c=NodeContact.mt(partial);check(c.id.equals(mt.id),"Valid truncated-at-boundary fields keep ID");}catch(IllegalArgumentException expected){checks++;}}
        byte[] legacy=new byte[107];legacy[0]=0x11;System.arraycopy(key,0,legacy,2,32);legacy[102]=(byte)0x82;System.arraycopy("Hill".getBytes(),0,legacy,103,4);
        check(NodeContact.parse("meshcore://"+RadioCopyData.hex(legacy,0,legacy.length)).name.equals("Hill"),"Legacy advert converted to unverified public contact");
        legacy[1]=(byte)255;bad("meshcore://"+RadioCopyData.hex(legacy,0,legacy.length));
        RadioCopySmoke.Mc radio=new RadioCopySmoke.Mc();RadioCopyData before=radio.read();RadioCopyData plan=mc.snapshot().plan(before,Collections.emptySet(),Collections.singleton(mc.id));
        check(plan.values.isEmpty()&&plan.contacts.size()==1,"Import only creates one contact");radio.start();radio.engine.apply(plan,radio::done);radio.drain();check("".equals(radio.error),"MC import accepted");
        RadioCopyData actual=radio.read();check(plan.differences(actual).isEmpty(),"MC readback matches");check(mc.snapshot().plan(actual,Collections.emptySet(),Collections.singleton(mc.id)).contacts.isEmpty(),"MC duplicate skipped");
        RadioCopySmoke.Mt mtRadio=new RadioCopySmoke.Mt();RadioCopyData mtBefore=mtRadio.read(),mtPlan=mt.snapshot().plan(mtBefore,Collections.emptySet(),Collections.singleton(mt.id));
        mtRadio.start();mtRadio.engine.apply(mtPlan,mtRadio::done);mtRadio.drain();check(mtRadio.writes.equals(Arrays.asList(66)),"MT only add_contact written, no owner/settings/channel writes");check(mtPlan.differences(mtRadio.read()).isEmpty(),"MT import readback matches");
        List<String> results=new ArrayList<>();RadioProtocol.Events events=(RadioProtocol.Events)Proxy.newProxyInstance(RadioProtocol.Events.class.getClassLoader(),new Class[]{RadioProtocol.Events.class},(p,m,a)->{if(m.getName().equals("actionResult"))results.add((String)a[0]);return null;});
        MeshCoreProtocol protocol=new MeshCoreProtocol();byte[] entry=mc.contact.clone();entry[0]=3;protocol.receive(entry,events);
        check(protocol.shareContact(mc.id.substring(0,12)).link.equals(mc.link),"MC exports actual selected public key");
        byte[] command=protocol.nodeCommand("share-zero",mc.id.substring(0,12),"",0);check(command[0]==16&&Arrays.equals(Arrays.copyOfRange(command,1,33),key),"Zero-hop uses selected full key");
        protocol.receive(new byte[]{1,2},events);check(results.get(0).contains("signed advert"),"Missing advert error explains limitation");
        protocol.nodeCommand("share-zero",mc.id.substring(0,12),"",0);protocol.receive(new byte[]{0},events);check(results.get(1).contains("Reception is not confirmed"),"Ack does not assert delivery");
        MeshtasticProtocol mtProtocol=new MeshtasticProtocol();mtProtocol.receive(new ProtoWire.Writer().bytes(4,new ProtoWire.Writer().varint(1,0x12345678).bytes(2,user).build()).build(),events);check(mtProtocol.shareContact(mt.id).link.equals(mt.link),"MT sharing retains public user from snapshot");
        System.out.println("Node contact checks passed: "+checks);
    }
}
