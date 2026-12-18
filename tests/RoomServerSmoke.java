package org.overmesh.android;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.lang.reflect.Proxy;
/** MeshCore room servers: login frame, login replies, signed posts with their author, room status. */
public class RoomServerSmoke {
 static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
 static void u16(byte[] p,int o,int v){p[o]=(byte)v;p[o+1]=(byte)(v>>8);}
 public static void main(String[] args){
  List<String> calls=new ArrayList<>();
  RadioProtocol.Events events=(RadioProtocol.Events)Proxy.newProxyInstance(RadioProtocol.Events.class.getClassLoader(),new Class[]{RadioProtocol.Events.class},(p,m,v)->{
   if(m.getName().equals("roomLogin"))calls.add("login "+v[0]+" "+v[1]+" "+v[2]);
   if(m.getName().equals("roomPost"))calls.add("post "+v[0]+" "+v[1]+" "+v[2]+" "+v[3]+" "+v[4]);
   if(m.getName().equals("directMessage"))calls.add("dm "+v[0]+" "+v[1]);
   if(m.getName().equals("actionResult"))calls.add("result "+v[0]);
   return null;});
  MeshCoreProtocol mc=new MeshCoreProtocol();
  byte[] contact=new byte[148];contact[0]=3;Arrays.fill(contact,1,33,(byte)0xcc);contact[33]=3;contact[35]=(byte)0xff;
  byte[] name="Room".getBytes(StandardCharsets.UTF_8);System.arraycopy(name,0,contact,100,name.length);
  mc.receive(contact,events);
  String room="cccccccccccc";

  // CMD_SEND_LOGIN: [26][32-byte key][password]
  byte[] login=mc.nodeCommand("login",room,"hello",0);
  check(login[0]==26&&login.length==38,"Login frame size");
  for(int i=1;i<33;i++)check(login[i]==(byte)0xcc,"Login key");
  check(new String(login,33,5,StandardCharsets.UTF_8).equals("hello"),"Login password");
  byte[] sent=new byte[10];sent[0]=6;
  mc.receive(sent,events);check(!mc.requestPending(mc.lastRequestId()),"RESP_CODE_SENT ends the login command");
  check(mc.nodeCommand("login",room,"",0).length==33,"Blank password allowed");
  mc.receive(sent,events);
  try{mc.nodeCommand("login",room,"sixteen-chars-xx",0);throw new AssertionError("Long password accepted");}catch(IllegalArgumentException expected){}

  // Login replies: newer firmware carries ACL permissions at [12].
  byte[] ok=new byte[14];ok[0]=(byte)0x85;Arrays.fill(ok,2,8,(byte)0xcc);ok[12]=2;
  mc.receive(ok,events);check(calls.remove(0).equals("login "+room+" true read-write"),"Read-write login");
  ok[1]=1;ok[12]=3;mc.receive(ok,events);check(calls.remove(0).equals("login "+room+" true admin"),"Admin login");
  ok[1]=2;ok[12]=0;mc.receive(ok,events);check(calls.remove(0).equals("login "+room+" true read-only"),"Guest login");
  byte[] legacy=Arrays.copyOf(ok,8);legacy[1]=0;mc.receive(legacy,events);check(calls.remove(0).equals("login "+room+" true read-write"),"Legacy OK login");
  byte[] fail=Arrays.copyOf(legacy,8);fail[0]=(byte)0x86;mc.receive(fail,events);check(calls.remove(0).equals("login "+room+" false "),"Refused login");

  // Signed room post (CONTACT_MSG_RECV_V3): 4-byte author prefix sits before the text.
  byte[] text="Hi all".getBytes(StandardCharsets.UTF_8);
  byte[] post=new byte[4+12+4+text.length];post[0]=16;Arrays.fill(post,4,10,(byte)0xcc);post[10]=2;post[11]=2;
  post[12]=0x10;post[13]=0x20;post[14]=0x30;post[15]=0x40;
  post[16]=(byte)0xa1;post[17]=(byte)0xb2;post[18]=(byte)0xc3;post[19]=(byte)0xd4;
  System.arraycopy(text,0,post,20,text.length);
  calls.clear();mc.receive(post,events);
  check(calls.size()==1&&calls.get(0).equals("post "+room+" a1b2c3d4 Hi all "+0x40302010L+" 2"),"Room post with author: "+calls);
  // Plain DM still goes to directMessage.
  post[11]=0;byte[] plain=new byte[16+text.length];System.arraycopy(post,0,plain,0,16);System.arraycopy(text,0,plain,16,text.length);
  calls.clear();mc.receive(plain,events);check(calls.size()==1&&calls.get(0).equals("dm "+room+" Hi all"),"Plain DM: "+calls);

  // Room status: posts counters replace the repeater's RX airtime.
  byte[] status=new byte[8+52];status[0]=(byte)0x87;Arrays.fill(status,2,8,(byte)0xcc);u16(status,8,4000);u16(status,8+48,12);u16(status,8+50,30);
  calls.clear();mc.receive(status,events);
  String result=calls.get(0);
  check(result.startsWith("result Room server status: "+room+"\n"),"Room status title: "+result);
  check(result.contains("\nPosts received: 12")&&result.contains("\nPosts delivered: 30")&&!result.contains("RX airtime"),"Room counters: "+result);
  System.out.println("Room server checks passed");
 }
}
