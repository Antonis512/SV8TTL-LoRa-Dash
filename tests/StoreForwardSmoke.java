package org.overmesh.android;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.*;
public class StoreForwardSmoke {
 static void check(boolean x,String why){if(!x)throw new AssertionError(why);}
 static byte[] packet(long from,long to,int channel,int port,byte[] body,long id,long rxTime){
  byte[] data=new ProtoWire.Writer().varint(1,port).bytes(2,body).build();
  return new ProtoWire.Writer().bytes(2,new ProtoWire.Writer().fixed32(1,from).fixed32(2,to).varint(3,channel).bytes(4,data).fixed32(6,id).fixed32(7,rxTime).build()).build();
 }
 public static void main(String[] args){
  final long me=0x12345678L,server=0xabcdef12L,other=0x0badf00dL;
  MeshtasticProtocol mt=new MeshtasticProtocol();
  List<Object[]> channel=new ArrayList<>(),directs=new ArrayList<>(),replays=new ArrayList<>();
  RadioProtocol.Events events=(RadioProtocol.Events)Proxy.newProxyInstance(RadioProtocol.Events.class.getClassLoader(),new Class[]{RadioProtocol.Events.class},(p,m,v)->{
   if(m.getName().equals("channelMessage"))channel.add(v);
   if(m.getName().equals("directPacket")&&v.length==7)directs.add(v);
   if(m.getName().equals("storeForwardText"))replays.add(v);
   return m.getReturnType()==boolean.class?false:null;});
  mt.receive(new ProtoWire.Writer().bytes(3,new ProtoWire.Writer().varint(1,me).build()).build(),events);
  // History summary sent to us by the server
  byte[] history=new ProtoWire.Writer().varint(1,StoreForward.ROUTER_HISTORY).bytes(3,new ProtoWire.Writer().varint(1,2).varint(2,240L*60*1000).varint(3,0).build()).build();
  mt.receive(packet(server,me,1,65,history,500,1000),events);
  check(directs.size()==1&&directs.get(0)[1].equals("!abcdef12"),"History summary is a DM from the server");
  check(((String)directs.get(0)[2]).contains("Total messages: 2")&&((String)directs.get(0)[2]).contains("History window: 240 min"),"History summary text: "+directs.get(0)[2]);
  // Replayed broadcast: shown in its channel, from the original sender, original id and time
  byte[] bcast=new ProtoWire.Writer().varint(1,StoreForward.ROUTER_TEXT_BROADCAST).bytes(5,"hello all".getBytes(StandardCharsets.UTF_8)).varint(6,777).build();
  mt.receive(packet(other,me,1,65,bcast,501,900),events);
  // storeForwardText(channel,sender,direct,text,time,hops,packetId,replyId)
  check(replays.size()==1&&replays.get(0)[0].equals(1)&&replays.get(0)[1].equals("!0badf00d")&&replays.get(0)[2].equals(false)&&replays.get(0)[3].equals("hello all"),"Replayed broadcast goes to its channel, marked as a replay");
  check((long)replays.get(0)[4]==900&&(long)replays.get(0)[6]==777,"Time and original packet id kept");
  // Replayed DM
  byte[] dm=new ProtoWire.Writer().varint(1,StoreForward.ROUTER_TEXT_DIRECT).bytes(5,"for you".getBytes(StandardCharsets.UTF_8)).varint(6,778).build();
  mt.receive(packet(other,me,1,65,dm,502,901),events);
  check(replays.size()==2&&replays.get(1)[1].equals("!0badf00d")&&replays.get(1)[2].equals(true)&&replays.get(1)[3].equals("for you")&&(long)replays.get(1)[6]==778,"Replayed DM from the original sender");
  check(channel.isEmpty()&&directs.size()==1,"Replays are not reported as live messages");
  // A live message is not marked as a replay
  mt.receive(packet(other,0xffffffffL,1,1,"live".getBytes(StandardCharsets.UTF_8),510,950),events);
  check(channel.size()==1&&replays.size()==2,"Live channel message stays a normal message");
  // Stats and busy replies
  byte[] stats=new ProtoWire.Writer().varint(1,StoreForward.ROUTER_STATS).bytes(2,new ProtoWire.Writer().varint(1,300).varint(2,12).varint(3,300).varint(4,3700).varint(8,25).varint(9,240).build()).build();
  mt.receive(packet(server,me,1,65,stats,503,1001),events);
  String s=(String)directs.get(1)[2];check(s.contains("Messages saved: 12 of 300")&&s.contains("Uptime: 01:01:40"),"Stats text: "+s);
  mt.receive(packet(server,me,1,65,new ProtoWire.Writer().varint(1,StoreForward.ROUTER_BUSY).build(),504,1002),events);
  check(((String)directs.get(2)[2]).contains("busy"),"Busy reply shown");
  // Heartbeats to everyone and replies meant for other nodes stay hidden
  int before=directs.size()+channel.size()+replays.size();
  byte[] beat=new ProtoWire.Writer().varint(1,StoreForward.ROUTER_HEARTBEAT).bytes(4,new ProtoWire.Writer().varint(1,900).build()).build();
  mt.receive(packet(server,0xffffffffL,0,65,beat,505,1003),events);
  mt.receive(packet(server,other,1,65,history,506,1004),events);
  mt.receive(packet(server,me,1,65,new byte[]{(byte)0xff,(byte)0xff},507,1005),events);
  check(directs.size()+channel.size()+replays.size()==before,"Heartbeats, other nodes' replies and junk are not shown");
  System.out.println("Store & Forward checks passed: history summary, replays marked (broadcast/DM), stats, busy, heartbeat hidden");
 }
}
