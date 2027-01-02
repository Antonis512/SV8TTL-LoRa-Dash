package org.overmesh.android;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** "Copy to my radios": saved node details, waiting copies, and the radio commands that add the node. */
public class NodeCopySmoke {
    static void check(boolean value,String reason){if(!value)throw new AssertionError(reason);}
    static byte[] bytes(byte[] data,int field){return RadioCopyData.bytes(data,field);}
    static long request(byte[] frame){return RadioCopyData.number(bytes(frame,1),6);}
    static byte[] body(byte[] frame){return bytes(bytes(bytes(frame,1),4),2);}
    static byte[] key(int fill){byte[] key=new byte[32];Arrays.fill(key,(byte)fill);return key;}
    static byte[] user(String name,byte[] key){
        ProtoWire.Writer w=new ProtoWire.Writer().bytes(2,name.getBytes(StandardCharsets.UTF_8)).bytes(3,"PN".getBytes()).varint(5,9);
        if(key!=null)w.bytes(8,key);return w.build();
    }
    static NodeContact mt(String name,byte[] key){return NodeContact.mt(new ProtoWire.Writer().varint(1,0x12345678).bytes(2,user(name,key)).build());}
    static byte[] adminReply(long from,long request,int port,byte[] payload){
        byte[] data=new ProtoWire.Writer().varint(1,port).bytes(2,payload).fixed32(6,request).build();
        return new ProtoWire.Writer().bytes(2,new ProtoWire.Writer().fixed32(1,from).fixed32(2,from).bytes(4,data).fixed32(6,99).build()).build();
    }
    static byte[] nodeInfo(long num,byte[] user){return new ProtoWire.Writer().bytes(4,new ProtoWire.Writer().varint(1,num).bytes(2,user).build()).build();}

    static void book(){
        Map<String,String> disk=new TreeMap<>();
        NodeCopyBook.Store store=new NodeCopyBook.Store(){
            public Map<String,String> all(){return new HashMap<>(disk);}
            public void put(String k,String v){disk.put(k,v);}
            public void remove(Collection<String> keys){disk.keySet().removeAll(keys);}
        };
        NodeCopyBook book=new NodeCopyBook(store);String id="!12345678";
        book.request("mt","!AAAAAAAA",id);
        check(book.contact("mt",id)==null&&book.pending("mt","!aaaaaaaa").equals(List.of(id)),"A copy can wait for the node's details");
        book.learn(mt("Hill",null),true);check(!book.contact("mt",id).hasKey(),"Details without a key");
        book.learn(mt("Hill",key(7)),false);check(book.contact("mt",id).hasKey(),"A key heard over the air fills a missing one");
        book.learn(mt("Impostor",key(8)),false);check(book.contact("mt",id).name.equals("Hill"),"A different key over the air is refused");
        book.learn(mt("Hill",null),true);check(book.contact("mt",id).hasKey(),"A known key is never lost");
        book.learn(mt("Hill 2",key(7)),false);check(book.contact("mt",id).name.equals("Hill 2"),"A new name with the same key is taken");
        book.learn(mt("Hill 3",key(9)),true);check(book.contact("mt",id).sameKey(mt("x",key(9))),"The radio's own list is trusted");
        NodeContact mc=NodeContact.mc(key(5),1,"Λόφος");book.learn(mc,true);
        check(book.contact("mc","050505050505").id.equals(mc.id),"MeshCore found by its short ID");
        book=new NodeCopyBook(store);
        check(book.pending("mt","!aaaaaaaa",id)&&book.contact("mt",id).name.equals("Hill 3"),"Survives an app restart");
        book.failed("mt","!aaaaaaaa",id,"Full");check(book.failure("mt","!aaaaaaaa",id).equals("Full")&&book.pending("mt","!aaaaaaaa").isEmpty(),"A refused copy is not retried by itself");
        book.request("mt","!aaaaaaaa",id);check(book.failure("mt","!aaaaaaaa",id).isEmpty(),"Asking again clears the failure");
        book.prune(Set.of());check(book.contact("mt",id)!=null&&book.contact("mc","050505050505")==null,"Tidying keeps details a copy waits for");
        book.clear("mt","!aaaaaaaa",id);book.prune(Set.of("mt:!12345678"));check(book.contact("mt",id)!=null,"Tidying keeps listed nodes");
        book.request("mt","!aaaaaaaa",id);book.request("mt","!bbbbbbbb",id);book.forget("mt",id);
        check(disk.isEmpty()&&book.pending("mt","!bbbbbbbb").isEmpty(),"Forget Node removes everything");
        check(NodeCopyBook.validNode("mt",id)&&!NodeCopyBook.validNode("mt","heard-name:x")&&NodeCopyBook.validNode("mc","050505050505")&&!NodeCopyBook.validNode("xx",id),"Node IDs");
    }

    public static void main(String[] args){
        book();
        long[] now={0};List<String> log=new ArrayList<>();
        RadioProtocol.Events e=(RadioProtocol.Events)Proxy.newProxyInstance(RadioProtocol.Events.class.getClassLoader(),new Class[]{RadioProtocol.Events.class},(p,m,v)->{
            if(Arrays.asList("radioAdded","favorite").contains(m.getName()))log.add(m.getName()+":"+v[0]+":"+v[1]+(v.length>2?":"+v[2]:""));
            if(m.getName().equals("node"))log.add("node:"+v[0]+":"+v[1]);
            if(m.getName().equals("publicContact"))log.add("contact:"+((NodeContact)v[0]).nodeId()+":"+v[1]);
            return m.getReturnType()==boolean.class?false:null;
        });
        for(String old:new String[]{"2.5.20.4c97351","2.6.7.x","1.9.9","2.6.7"})check(!MeshtasticProtocol.canAddContacts(old),"Too old: "+old);
        for(String ok:new String[]{"2.6.8.ef9d0d7","2.6.11.60ec05e","2.7.0","3.0.0","","custom"})check(MeshtasticProtocol.canAddContacts(ok),"New enough: "+ok);

        // Meshtastic: a second radio that never heard the node.
        long own=0x0a0b0c0dL;NodeContact node=mt("Hill",key(7));
        MeshtasticProtocol mt=new MeshtasticProtocol(()->now[0]);
        mt.receive(new ProtoWire.Writer().bytes(3,new ProtoWire.Writer().varint(1,own).build()).build(),e);
        check(!mt.hasContact(node),"Node unknown to this radio");
        mt.receive(new ProtoWire.Writer().bytes(13,new ProtoWire.Writer().bytes(1,"2.7.15.567b8ea".getBytes()).varint(9,9).build()).build(),e);
        check(mt.hasNodeRoom(68)&&!mt.hasNodeRoom(69),"nRF52 before 2.8.0: 80 nodes, itself and 10 spare places taken off");
        mt.receive(nodeInfo(0x12345678,user("Hill",null)),e);
        check(!mt.hasContact(node)&&mt.hasContact(mt("Hill",null)),"Known without its public key is not enough to message it");
        mt.forgetNode(node.id);log.clear();
        byte[] ask=mt.addToRadio(node);
        check(RadioCopyData.number(bytes(ask,1),2)==own&&RadioCopyData.number(body(ask),3)==1,"Asks its own radio for the session key first");
        byte[] owner=new ProtoWire.Writer().bytes(4,new byte[0]).bytes(101,new byte[]{7,8}).build();
        mt.receive(adminReply(own,request(ask),6,owner),e);byte[] write=mt.nextCommand();
        check(Arrays.equals(bytes(body(write),66),node.contact)&&Arrays.equals(bytes(body(write),101),new byte[]{7,8}),"add_contact with the node and its key");
        check(log.isEmpty(),"Nothing claimed before the radio confirms");
        mt.receive(adminReply(own,request(write),5,new byte[0]),e);
        check(log.equals(List.of("radioAdded:!12345678:true:")),"Confirmed by the radio: "+log);
        log.clear();mt.contactAdded(node,false,e);
        check(mt.hasContact(node)&&log.contains("node:!12345678:Hill")&&log.contains("favorite:!12345678:true"),"Listed at once, starred like the firmware does: "+log);
        ask=mt.addToRadio(node);mt.receive(adminReply(own,request(ask),6,owner),e);write=mt.nextCommand();log.clear();
        mt.receive(adminReply(own,request(write),5,new ProtoWire.Writer().varint(3,3).build()),e);
        check(log.equals(List.of("radioAdded:!12345678:false:Radio rejected node copy (code 3).")),"Refusal reported: "+log);
        mt.addToRadio(node);now[0]+=16000;log.clear();mt.poll(e);
        check(log.equals(List.of("radioAdded:!12345678:false:Node copy unconfirmed. Reconnect to check the radio.")),"No answer reported: "+log);
        mt.receive(new ProtoWire.Writer().bytes(13,new ProtoWire.Writer().bytes(1,"2.6.4.b89355f".getBytes()).build()).build(),e);
        try{mt.addToRadio(node);throw new AssertionError("Old firmware must be refused");}catch(UnsupportedOperationException expected){}

        // MeshCore: missing contact is written and read back.
        NodeContact person=NodeContact.mc(key(5),1,"Λόφος");byte[] stored=Arrays.copyOf(person.contact,148);stored[0]=3;
        FavoriteAdmin mc=new FavoriteAdmin(true,()->now[0]);
        byte[] read=mc.startAdd(person);check(read.length==33&&read[0]==30,"First asks whether the radio has it");
        check(mc.receiveMc(new byte[]{1,2},e),"Not found is part of the copy");write=mc.next();
        check(Arrays.equals(write,person.contact)&&write[0]==9&&(write[35]&255)==255,"Contact written without a route");
        mc.receiveMc(new byte[]{0},e);check(mc.next()[0]==30&&mc.active(),"OK needs a read-back");log.clear();
        check(!mc.receiveMc(stored,e)&&!mc.active()&&log.equals(List.of("radioAdded:050505050505:true:")),"Read-back confirms and reaches the contact list");
        mc.startAdd(person);log.clear();mc.receiveMc(stored,e);check(mc.next()==null&&log.size()==1,"An existing contact is left alone");
        mc.startAdd(person);mc.receiveMc(new byte[]{1,2},e);mc.next();log.clear();mc.receiveMc(new byte[]{1,3},e);
        check(log.equals(List.of("radioAdded:050505050505:false:The radio's contact list is full.")),"Full list reported: "+log);
        mc.start("050505050505",true,key(5));stored[34]=0;mc.receiveMc(stored,e);check(mc.next()[0]==9,"Favorites still work after a copy");

        // Through the MeshCore receive loop the new contact is listed and offered to other radios.
        MeshCoreProtocol live=new MeshCoreProtocol(()->now[0],()->1000);live.initialCommand();
        byte[] channel=new byte[50];channel[0]=18;live.receive(channel,e);live.nextCommand();live.receive(new byte[]{10},e);
        check(!live.hasContact(person),"Not there yet");live.addToRadio(person);
        live.receive(new byte[]{1,2},e);check(live.nextCommand()[0]==9,"Loop emits the write");
        live.receive(new byte[]{0},e);check(live.nextCommand()[0]==30,"Loop emits the read-back");log.clear();
        live.receive(stored,e);
        check(live.hasContact(person)&&log.contains("node:050505050505:Λόφος")&&log.contains("contact:050505050505:true"),"Listed: "+log);
        System.out.println("Node copy checks passed");
    }
}
