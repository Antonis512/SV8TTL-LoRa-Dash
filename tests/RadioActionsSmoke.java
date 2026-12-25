package org.overmesh.android;

import java.lang.reflect.Proxy;
import java.util.*;
import java.io.ByteArrayOutputStream;

public final class RadioActionsSmoke {
    static final List<Object[]> replies=new ArrayList<>();
    static final List<String> deliveries=new ArrayList<>();
    static final List<TraceResult> traces=new ArrayList<>();
    static final List<String> exports=new ArrayList<>();
    static final List<String> lateAcks=new ArrayList<>();
    static final RadioProtocol.Events events=(RadioProtocol.Events)Proxy.newProxyInstance(
        RadioProtocol.Events.class.getClassLoader(),new Class<?>[]{RadioProtocol.Events.class},(proxy,method,values)->{
            if(method.getName().equals("nodeReply"))replies.add(values);
            if(method.getName().equals("delivery")) deliveries.add(values[0]+":"+values[1]);
            if(method.getName().equals("trace")) traces.add((TraceResult)values[0]);
            if(method.getName().equals("advertExport")) exports.add((String)values[0]);
            if(method.getName().equals("lateRecipientAck")) lateAcks.add(values[0]+":"+values[1]);
            return null;
        });
    static void check(boolean ok,String message) {if(!ok)throw new AssertionError(message);}
    static byte[] packet(long from,long request,int port,byte[] body) {
        byte[] data=new ProtoWire.Writer().varint(1,port).bytes(2,body).fixed32(6,request).build();
        return new ProtoWire.Writer().bytes(2,new ProtoWire.Writer().fixed32(1,from).fixed32(2,0x12345678L).bytes(4,data).build()).build();
    }
    static int sentHops(byte[] toRadio) {
        ProtoWire.Reader wrapper=new ProtoWire.Reader(toRadio);wrapper.next();ProtoWire.Reader mesh=new ProtoWire.Reader(wrapper.bytes());int hops=-1;
        while(mesh.next()) {if(mesh.field==9) hops=(int)mesh.number();else mesh.skip();}
        return hops;
    }
    static void le(byte[] target,int offset,long value) {for(int i=0;i<4;i++)target[offset+i]=(byte)(value>>(i*8));}
    static byte[] packedInts(int... values) {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        for(int n:values) {byte[] encoded=new ProtoWire.Writer().varint(1,n).build();out.write(encoded,1,encoded.length-1);}
        return out.toByteArray();
    }
    static void rejects(Runnable action,String message) {
        try {action.run();throw new AssertionError(message);} catch(IllegalArgumentException expected) {}
    }
    static void textLimits() {
        MeshtasticProtocol mt=new MeshtasticProtocol();
        mt.sendChannel(0,"α".repeat(100));
        rejects(()->mt.sendChannel(0,"α".repeat(100)+"a"),"MT channel byte overflow");
        mt.nodeCommand("req","!abcdef12","",0);long infoId=mt.lastRequestId();
        mt.nodeCommand("pos","!abcdef12","",0);long posId=mt.lastRequestId();
        byte[] identity=new ProtoWire.Writer().bytes(2,"Station".getBytes()).bytes(3,"ST".getBytes()).build();
        byte[] location=new ProtoWire.Writer().fixed32(1,381000000).fixed32(2,233000000).varint(23,15).build();
        mt.receive(packet(0xabcdef13L,infoId,4,identity),events);
        mt.receive(packet(0xabcdef12L,0,4,identity),events);
        mt.receive(packet(0xabcdef12L,infoId,3,location),events);
        mt.receive(packet(0xabcdef12L,infoId,5,new byte[0]),events);
        check(replies.isEmpty(),"Wrong sender, broadcast, wrong port and ACK cannot answer an info request");
        mt.receive(packet(0xabcdef12L,posId,3,location),events);
        mt.receive(packet(0xabcdef12L,infoId,4,identity),events);
        mt.receive(packet(0xabcdef12L,infoId,4,identity),events);
        check(replies.size()==2&&replies.get(0)[1].equals("position")&&((String[])replies.get(0)[2])[0].equals("38.1")&&
                replies.get(1)[1].equals("info")&&((String[])replies.get(1)[2])[1].equals("ST"),"Reply fields and out-of-order correlation");
        mt.nodeCommand("pos","!abcdef12","",0);posId=mt.lastRequestId();
        mt.receive(packet(0xabcdef12L,posId,3,new byte[0]),events);
        check(replies.size()==3&&replies.get(2)[1].toString().contains("coordinates"),"Empty position reply");
        mt.nodeCommand("req","!abcdef12","",0);infoId=mt.lastRequestId();mt.expireRequest(infoId);
        mt.receive(packet(0xabcdef12L,infoId,4,identity),events);
        check(replies.size()==3,"Expired request cannot complete late");
        mt.nodeCommand("dm","!abcdef12","😀".repeat(50),0);
        rejects(()->mt.nodeCommand("dm","!abcdef12","😀".repeat(50)+"a",0),"MT DM byte overflow");
        MeshCoreProtocol mc=new MeshCoreProtocol();
        rejects(()->mc.sendChannel(0,"hello"),"MC must wait for own radio name");
        byte[] name="ΑΒ😀 ".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] self=new byte[58+name.length];self[0]=5;System.arraycopy(name,0,self,58,name.length);mc.receive(self,events);
        check(mc.textLimit(false)==128&&mc.textLimit(true)==138,"MC limits include UTF-8 name, timestamp, type and separator");
        mc.sendChannel(0,"a".repeat(128));mc.receive(new byte[]{0},events);
        rejects(()->mc.sendChannel(0,"a".repeat(129)),"MC channel must not exceed encrypted feedback budget");
        byte[] contact=new byte[148];contact[0]=3;Arrays.fill(contact,1,33,(byte)0xbb);mc.receive(contact,events);
        mc.nodeCommand("dm","bbbbbbbbbbbb","😀".repeat(34)+"aa",0);mc.expireRequest(mc.lastRequestId());
        rejects(()->mc.nodeCommand("dm","bbbbbbbbbbbb","😀".repeat(34)+"aaa",0),"MC DM byte overflow");
        rejects(()->mc.sendChannel(0,"a\0b"),"MC C-string truncation");
        byte[] longName=new byte[90];longName[0]=5;Arrays.fill(longName,58,90,(byte)'x');mc.receive(longName,events);
        check(mc.textLimit(false)==105,"Long sender names still impose a lower channel budget");
        deliveries.clear();
    }
    public static void main(String[] args) {
        textLimits();
        MeshtasticProtocol mt=new MeshtasticProtocol();
        mt.receive(new ProtoWire.Writer().bytes(3,new ProtoWire.Writer().varint(1,0x12345678L).build()).build(),events);
        byte[] sent=mt.sendChannel(0,"hello");long token=mt.lastRequestId();
        ProtoWire.Reader wrapper=new ProtoWire.Reader(sent);wrapper.next();ProtoWire.Reader mesh=new ProtoWire.Reader(wrapper.bytes());boolean wantAck=false;
        while(mesh.next()) {if(mesh.field==10) wantAck=mesh.number()==1;else mesh.skip();}
        check(wantAck,"Channel messages must request acknowledgments");
        mt.receive(new ProtoWire.Writer().bytes(11,new ProtoWire.Writer().varint(4,token).build()).build(),events);
        check(deliveries.get(0).equals(token+":accepted"),"Queue acceptance correlation");
        mt.receive(packet(0x12345678L,token,5,new byte[0]),events);
        check(deliveries.get(1).equals(token+":delivered_mesh"),"Broadcast confirmation is mesh-level");
        mt.nodeCommand("dm","!abcdef12","test",0);token=mt.lastRequestId();
        mt.receive(packet(0x12345678L,token,5,new byte[0]),events);
        check(deliveries.get(2).equals(token+":relayed"),"Local acknowledgment is not recipient delivery");
        mt.receive(packet(0xabcdef12L,token,5,new byte[0]),events);
        check(deliveries.get(3).equals(token+":delivered"),"Recipient acknowledgment");
        mt.receive(packet(0x12345678L,token,5,new ProtoWire.Writer().varint(3,9).build()),events);
        check(deliveries.get(4).contains("Duty-cycle"),"Delivery reason decoding");
        int count=deliveries.size(); mt.receive(packet(0x12345678L,0,5,new byte[0]),events);
        check(deliveries.size()==count,"Uncorrelated ack ignored");
        // Sends use the radio's own hop limit (up to 7), like the official app; 3 until the config is known.
        MeshtasticProtocol hopsRadio=new MeshtasticProtocol();
        check(sentHops(hopsRadio.nodeCommand("dm","!abcdef12","hi",0))==3,"Default hop limit before config");
        hopsRadio.receive(new ProtoWire.Writer().bytes(5,new ProtoWire.Writer().bytes(6,new ProtoWire.Writer().varint(1,1).varint(8,7).build()).build()).build(),events);
        check(sentHops(hopsRadio.nodeCommand("dm","!abcdef12","hi",0))==7,"DM uses the radio's hop limit");
        check(sentHops(hopsRadio.sendChannel(0,"hi"))==7,"Channel message uses the radio's hop limit");
        // After a reconnect a fresh protocol no longer knows the DM; the recipient's queued ACK must still be reported.
        MeshtasticProtocol reconnected=new MeshtasticProtocol();
        reconnected.receive(new ProtoWire.Writer().bytes(3,new ProtoWire.Writer().varint(1,0x12345678L).build()).build(),events);
        count=deliveries.size();
        reconnected.receive(packet(0x12345678L,0x0badf00dL,5,new byte[0]),events);
        check(lateAcks.isEmpty(),"A local relay ACK after reconnect is not recipient delivery");
        reconnected.receive(packet(0xabcdef12L,0x0badf00dL,5,new ProtoWire.Writer().varint(3,5).build()),events);
        check(lateAcks.isEmpty(),"A late failure is not delivery");
        reconnected.receive(packet(0xabcdef12L,0xfadedbeeL,5,new byte[0]),events);
        check(lateAcks.equals(List.of(0xfadedbeeL+":!abcdef12"))&&deliveries.size()==count,"Late recipient ACK reported once, unsigned id");
        mt.nodeCommand("tr","!abcdef12","",0);long traceId=mt.lastRequestId();
        byte[] back=new byte[4];le(back,0,0xeeeeeeeeL);
        byte[] route=new ProtoWire.Writer().fixed32(1,0x11111111).bytes(2,packedInts(-4,16)).bytes(3,back).bytes(4,packedInts(8,-128)).build();
        mt.receive(packet(0xabcdef12L,traceId+1,70,route),events);check(traces.isEmpty(),"Stale trace ignored");
        ProtoWire.Reader wrapped=new ProtoWire.Reader(packet(0xabcdef12L,traceId,70,route));wrapped.next();byte[] answer=wrapped.bytes();
        byte[] signal=new ProtoWire.Writer().fixed32(8,Float.floatToIntBits(-3.25f)).varint(12,-101).build();
        byte[] heard=Arrays.copyOf(answer,answer.length+signal.length);System.arraycopy(signal,0,heard,answer.length,signal.length);
        mt.receive(new ProtoWire.Writer().bytes(2,heard).build(),events);
        TraceResult result=traces.get(0);
        check(result.forward.equals(List.of("!12345678","!11111111","!abcdef12")),"MT forward route");
        check(result.backward.equals(List.of("!abcdef12","!eeeeeeee","!12345678")),"MT return route");
        check(result.forwardSnr.equals(List.of(-4,16))&&result.backwardSnr.equals(List.of(8,-128)),"Signed packed SNR");
        check(result.replySnr==-3.25f&&result.replyRssi==-101,"MT reply signal at the own radio");
        mt.nodeCommand("tr","!abcdef12","",0);traceId=mt.lastRequestId();
        mt.receive(packet(0xabcdef12L,traceId,70,new byte[0]),events);
        check(traces.get(1).backward.isEmpty(),"Missing return data must not invent a direct route");
        check(traces.get(1).replyRssi==null&&traces.get(1).replySnr==null,"Unreported signal stays unknown");

        MeshCoreProtocol mc=new MeshCoreProtocol();
        byte[] self=new byte[60];self[0]=5;Arrays.fill(self,4,36,(byte)0x99);mc.receive(self,events);
        byte[] contact=new byte[148];contact[0]=3;Arrays.fill(contact,1,33,(byte)0xbb);contact[33]=2;contact[35]=1;contact[36]=(byte)0xaa;
        mc.receive(contact,events);
        byte[] reset=mc.nodeCommand("reset-path","bbbbbbbbbbbb","",0);
        check(reset.length==33 && reset[0]==13 && Arrays.equals(Arrays.copyOfRange(reset,1,33),Arrays.copyOfRange(contact,1,33)),"Reset uses full contact key");
        mc.receive(new byte[]{0},events);
        rejects(()->mc.nodeCommand("trace-path","bbbbbbbbbbbb","",0),"Confirmed reset drops learned route");
        mc.receive(contact,events);
        mc.nodeCommand("reset-path","bbbbbbbbbbbb","",0);
        mc.receive(new byte[]{1,2},events); // A failed reset must preserve the learned route.
        byte[] trace=mc.nodeCommand("trace-path","bbbbbbbbbbbb","",0);traceId=mc.lastRequestId();
        check(Arrays.equals(Arrays.copyOfRange(trace,10,trace.length),new byte[]{(byte)0xaa,(byte)0xbb,(byte)0xaa}),"MC round-trip path includes destination repeater and return");
        byte[] accepted=new byte[10];accepted[0]=6;le(accepted,2,traceId);mc.receive(accepted,events);
        byte[] reply=new byte[19];reply[0]=(byte)0x89;reply[2]=3;le(reply,4,traceId);
        System.arraycopy(trace,10,reply,12,3);reply[15]=8;reply[16]=-4;reply[17]=12;reply[18]=16;
        // Reception logs: the TRACE on its way (2 of 3 hops), then the returned one, then another tag.
        byte[] log=new byte[20];log[0]=(byte)0x88;log[3]=(9<<2)|2;log[1]=40;log[2]=-50;log[4]=2;le(log,7,traceId);mc.receive(log,events);
        log=new byte[20];log[0]=(byte)0x88;log[3]=(9<<2)|2;log[1]=16;log[2]=-97;log[4]=3;le(log,8,traceId);mc.receive(log,events);
        log=log.clone();log[2]=-20;le(log,8,traceId+1);mc.receive(log,events);
        mc.receive(reply,events);result=traces.get(2);
        check(result.replyRssi==-97&&result.replySnr==4f,"MC trace RSSI comes from its own returned packet");
        check(result.forward.size()==3&&result.backward.size()==3,"MC split outward/return");
        check(result.forwardSnr.equals(List.of(8,-4))&&result.backwardSnr.equals(List.of(12,16)),"MC signed SNR and final hop");
        byte[] discovery=mc.nodeCommand("tr","bbbbbbbbbbbb","",0);traceId=mc.lastRequestId();
        check(discovery.length==34&&discovery[0]==52&&discovery[1]==0,"MC receiver path discovery command");
        mc.receive(accepted,events);
        byte[] paths=new byte[]{(byte)0x8d,0,(byte)0xbb,(byte)0xbb,(byte)0xbb,(byte)0xbb,(byte)0xbb,(byte)0xbb,1,(byte)0xaa,65,0x11,0x22};
        mc.receive(Arrays.copyOf(paths,11),events);check(traces.size()==3,"Truncated route ignored");
        // The returned path as heard: the copy over the reported route counts, a copy over another route does not.
        byte[] returned=new byte[24];returned[0]=(byte)0x88;returned[1]=-9;returned[2]=-112;returned[3]=(8<<2)|1;returned[4]=65;returned[5]=0x11;returned[6]=0x22;returned[7]=(byte)0x99;returned[8]=(byte)0xbb;
        mc.receive(returned,events);returned=returned.clone();returned[2]=-60;returned[6]=0x33;mc.receive(returned,events);
        mc.receive(paths,events);result=traces.get(3);
        check(result.replyRssi==-112&&result.replySnr==-2.25f,"MC discovery signal matched to the reported route");
        check(result.requestId==traceId&&result.forward.get(1).equals("aa")&&result.backward.get(1).equals("1122"),"MC distinct outward and return widths");
        check(result.forward.size()==3&&result.backward.size()==3&&result.forwardSnr.isEmpty(),"MC discovery endpoints without invented SNR");
        check(Arrays.equals(mc.advert("zero"),new byte[]{7,0}),"Zero hop advert command");mc.receive(new byte[]{0},events);
        check(Arrays.equals(mc.advert("flood"),new byte[]{7,1}),"Flood advert command");mc.receive(new byte[]{0},events);
        check(Arrays.equals(mc.advert("copy"),new byte[]{17}),"Self advert export command");mc.receive(new byte[]{11,1,2,(byte)255},events);
        check(exports.equals(List.of("meshcore://0102ff")),"Portable advert URI");
        mc.sendChannel(0,"test");token=mc.lastRequestId();
        try {mc.advert("zero");throw new AssertionError("Concurrent commands must not consume each other's OK");} catch(IllegalArgumentException expected) {}
        mc.receive(new byte[]{0},events);check(deliveries.get(deliveries.size()-1).equals(token+":sent_radio"),"MC channel acceptance");
        mc.nodeCommand("dm","bbbbbbbbbbbb","test",0);token=mc.lastRequestId();accepted[0]=6;le(accepted,2,42);mc.receive(accepted,events);
        byte[] ack=new byte[9];ack[0]=(byte)0x82;le(ack,1,42);mc.receive(ack,events);
        check(deliveries.get(deliveries.size()-1).equals(token+":delivered"),"MC DM acknowledgment correlation");
        int beforeOverlap=traces.size();
        mt.nodeCommand("tr","!abcdef12","",0);long earlierTrace=mt.lastRequestId();
        mt.nodeCommand("tr","!abcdef13","",0);long laterTrace=mt.lastRequestId();
        mt.receive(packet(0xabcdef13L,laterTrace,70,new byte[0]),events);
        mt.receive(packet(0xabcdef12L,earlierTrace,70,new byte[0]),events);
        check(traces.size()==beforeOverlap+2&&traces.get(beforeOverlap).requestId==laterTrace&&traces.get(beforeOverlap+1).requestId==earlierTrace,"Outstanding MT traces retain request identity when replies arrive out of order");
        System.out.println("Radio action regressions passed: acknowledgments, errors, traces, SNR, adverts, command isolation, overlapping MT trace replies.");
    }
}
