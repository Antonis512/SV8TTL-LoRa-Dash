package org.overmesh.android;

import java.lang.reflect.Proxy;
import java.util.*;
import org.json.*;

/** MT Ping: wire format, reply matching (recipient only), signed ACKs, and the schedule/log book. */
public final class MtPingSmoke {
    static final List<Object[]> pings=new ArrayList<>();
    static final List<String> deliveries=new ArrayList<>(),late=new ArrayList<>();
    static final RadioProtocol.Events events=(RadioProtocol.Events)Proxy.newProxyInstance(
        RadioProtocol.Events.class.getClassLoader(),new Class<?>[]{RadioProtocol.Events.class},(proxy,method,values)->{
            if(method.getName().equals("mtPing"))pings.add(values);
            if(method.getName().equals("delivery"))deliveries.add(values[0]+":"+values[1]);
            if(method.getName().equals("lateRecipientAck")&&values.length==3)late.add(values[0]+":"+values[1]+":"+values[2]);
            return null;
        });
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    /** A routing ACK (port 5) from `from` to `to` for request id, with an optional ack_proof_status (MeshPacket field 23). */
    static byte[] ack(long from,long to,long request,int error,int proof,int hopStart,int hopLimit) {
        byte[] routing=new ProtoWire.Writer().varint(3,error).build();
        byte[] data=new ProtoWire.Writer().varint(1,5).bytes(2,routing).fixed32(6,request).build();
        ProtoWire.Writer mesh=new ProtoWire.Writer().fixed32(1,from).fixed32(2,to).bytes(4,data).fixed32(8,Float.floatToIntBits(6.5f)).varint(9,hopLimit).varint(12,-92).varint(15,hopStart);
        if(proof!=0)mesh.varint(23,proof);
        return new ProtoWire.Writer().bytes(2,mesh.build()).build();
    }
    static MeshtasticProtocol radio() {
        MeshtasticProtocol mt=new MeshtasticProtocol();
        mt.receive(new ProtoWire.Writer().bytes(3,new ProtoWire.Writer().varint(1,0x87654321L).build()).build(),events);
        return mt;
    }
    public static void main(String[] args) throws Exception {
        MeshtasticProtocol mt=radio();
        byte[] sent=mt.nodeCommand("mtping","!12345678","",0);long id=mt.lastRequestId();
        ProtoWire.Reader wrapper=new ProtoWire.Reader(sent);wrapper.next();ProtoWire.Reader mesh=new ProtoWire.Reader(wrapper.bytes());
        long to=0;boolean wantAck=false;byte[] data=null;
        while(mesh.next()){if(mesh.field==2)to=mesh.number();else if(mesh.field==10)wantAck=mesh.number()==1;else if(mesh.field==4)data=mesh.bytes();else mesh.skip();}
        check(to==0x12345678L&&wantAck,"Ping is a want_ack DM to the node");
        ProtoWire.Reader d=new ProtoWire.Reader(data);int port=0;boolean wantResponse=true;int bodyLength=-1;
        while(d.next()){if(d.field==1)port=(int)d.number();else if(d.field==3)wantResponse=d.number()!=0;else if(d.field==2)bodyLength=d.bytes().length;else d.skip();}
        check(port==256&&!wantResponse&&bodyLength==0,"Empty PRIVATE_APP packet without want_response");
        check(mt.requestPending(id),"Ping is pending");

        // A relay's implicit ACK is not a reply; the node's own ACK is.
        mt.receive(ack(0x87654321L,0x87654321L,id,0,0,3,3),events);
        mt.receive(ack(0x11111111L,0x87654321L,id,0,0,3,2),events);
        check(pings.isEmpty(),"Implicit or relay ACKs do not answer a ping");
        mt.receive(ack(0x12345678L,0x87654321L,id,0,0,3,1),events);
        check(pings.size()==1,"Recipient ACK answers the ping");
        Object[] r=pings.get(0);
        check(r[1].equals("!12345678")&&r[2].equals("")&&(int)r[3]==2&&r[4]==null&&((int)r[6])==0,"Reply carries hops; no last-hop signal for relayed replies");
        check(!mt.requestPending(id)&&deliveries.isEmpty()&&late.isEmpty(),"A ping never touches chat delivery or late DM ACKs");
        mt.receive(ack(0x12345678L,0x87654321L,id,0,0,3,1),events);
        check(pings.size()==1,"A duplicate ACK is ignored");

        // Direct reply with a valid proof carries SNR/RSSI and the proof.
        mt.nodeCommand("mtping","!12345678","",0);id=mt.lastRequestId();
        mt.receive(ack(0x12345678L,0x87654321L,id,0,1,3,3),events);
        r=pings.get(1);check((int)r[3]==0&&Math.abs((Float)r[4]-6.5f)<0.01&&(Integer)r[5]==-92&&(int)r[6]==1,"Direct verified reply");

        // A recipient ACK whose signature check failed is a failure, not a reply.
        mt.nodeCommand("mtping","!12345678","",0);id=mt.lastRequestId();
        mt.receive(ack(0x12345678L,0x87654321L,id,0,2,3,3),events);
        check(!pings.get(2)[2].equals(""),"Invalid proof fails the ping");

        // Firmware gives up: NAK from our own radio.
        mt.nodeCommand("mtping","!12345678","",0);id=mt.lastRequestId();
        mt.receive(ack(0x87654321L,0x87654321L,id,5,0,0,0),events);
        check(pings.get(3)[2].toString().contains("retries"),"Max retransmit NAK fails the ping");
        mt.nodeCommand("mtping","!12345678","",0);id=mt.lastRequestId();mt.expireRequest(id);
        mt.receive(ack(0x12345678L,0x87654321L,id,0,0,3,3),events);
        check(pings.size()==4,"Expired ping cannot complete late");

        // DMs: a signed recipient ACK marks the message verified; a failed signature check is ignored.
        mt.nodeCommand("dm","!12345678","hi",0);long dm=mt.lastRequestId();
        mt.receive(ack(0x12345678L,0x87654321L,dm,0,2,3,3),events);
        check(deliveries.isEmpty(),"Forged recipient ACK is not delivery");
        mt.receive(ack(0x12345678L,0x87654321L,dm,0,1,3,3),events);
        check(deliveries.equals(List.of(dm+":delivered_verified")),"Signed recipient ACK: "+deliveries);
        mt.nodeCommand("dm","!12345678","hi",0);dm=mt.lastRequestId();
        mt.receive(ack(0x12345678L,0x87654321L,dm,0,0,3,3),events);
        check(deliveries.get(1).equals(dm+":delivered"),"Unsigned recipient ACK stays delivered");
        MeshtasticProtocol fresh=radio();
        fresh.receive(ack(0x12345678L,0x87654321L,dm,0,1,3,3),events);
        check(late.get(late.size()-1).equals(dm+":!12345678:true"),"Late signed ACK after reconnect: "+late);

        // Book: schedule limits, due/missed, log order and cap.
        long now=1_800_000_000_000L;
        MtPingBook book=new MtPingBook("");
        rejects(()->book.schedule("!87654321","!12345678",now+30_000,now),"Too soon");
        rejects(()->book.schedule("!87654321","!12345678",now+31L*24*3600_000,now),"Too far");
        rejects(()->book.schedule("!87654321","!87654321",now+120_000,now),"Own radio");
        rejects(()->book.schedule("!87654321","!ffffffff",now+120_000,now),"Broadcast");
        JSONObject first=book.schedule("!87654321","!12345678",now+120_000,now);
        rejects(()->book.schedule("!87654321","!12345678",now+150_000,now),"Same minute");
        book.schedule("!87654321","!12345678",now+3_600_000,now);
        book.schedule("!87654321","!AAAAAAAA",now+600_000,now);
        check(book.schedules("!87654321","!12345678").length()==2&&book.schedules("!87654321","!aaaaaaaa").length()==1,"Per-node schedules, case-insensitive");
        for(int i=2;i<10;i++)book.schedule("!87654321","!12345678",now+3_600_000+i*120_000L,now);
        rejects(()->book.schedule("!87654321","!12345678",now+9_000_000,now),"10 per node");
        check(book.takeDue(now+60_000).isEmpty(),"Nothing due yet");
        List<JSONObject> due=book.takeDue(now+130_000);
        check(due.size()==1&&due.get(0).getString("id").equals(first.getString("id"))&&!MtPingBook.missed(due.get(0),now+130_000),"First ping due on time");
        check(MtPingBook.missed(due.get(0),now+120_000+MtPingBook.MISSED_AFTER+1),"Old schedule counts as missed");
        String id2=book.schedules("!87654321","!aaaaaaaa").getJSONObject(0).getString("id");
        check(book.cancel(id2)&&!book.cancel(id2)&&book.schedules("!87654321","!aaaaaaaa").length()==0,"Cancel");
        for(int i=0;i<55;i++)book.record("!87654321","!12345678",MtPingBook.entry(now+i,i%2==0?"ok":"skipped",false));
        JSONArray log=book.log("!87654321","!12345678");
        check(log.length()==50&&log.getJSONObject(0).getLong("time")==now+54,"Newest 50, newest first");
        check(book.last("!87654321","!12345678").getLong("time")==now+54,"Last ping is the newest answered or failed ping");
        book.record("!87654321","!12345678",MtPingBook.entry(now+99,"missed",true));
        check(book.last("!87654321","!12345678").getLong("time")==now+54,"Last ping ignores missed/skipped");
        MtPingBook restored=new MtPingBook(book.save());
        check(restored.log("!87654321","!12345678").length()==51-1&&restored.schedules("!87654321","!12345678").length()==9,"Save and restore");
        restored.record("!0000000b","!12345678",MtPingBook.entry(now,"ok",false));restored.record("!0000000c","!aaaaaaaa",MtPingBook.entry(now,"ok",false));
        check(restored.radios("!12345678").toString().equals("[!0000000b, !87654321]"),"The radios that pinged a node");
        restored.clearLog("!87654321","!12345678");
        check(restored.log("!87654321","!12345678").length()==0&&restored.last("!87654321","!12345678")==null,"Clear log");
        check(new MtPingBook("not json").save().contains("schedules"),"Corrupt storage starts empty");
        System.out.println("MT Ping: wire format, recipient-only replies, signed ACKs, schedules and log passed");
    }
    interface Action{void run() throws Exception;}
    static void rejects(Action action,String message) {
        try{action.run();}catch(IllegalArgumentException expected){return;}catch(Exception other){throw new AssertionError(message+": "+other);}
        throw new AssertionError(message);
    }
}
