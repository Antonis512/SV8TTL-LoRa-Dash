package org.overmesh.android;
import java.util.*;
import java.lang.reflect.Proxy;
public class MeshCoreStatusSmoke {
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 static void u16(byte[] p,int o,int v){p[o]=(byte)v;p[o+1]=(byte)(v>>8);}
 static void u32(byte[] p,int o,long v){u16(p,o,(int)(v&0xffff));u16(p,o+2,(int)(v>>>16));}
 public static void main(String[] args){
  byte[] p=new byte[8+56];p[0]=(byte)0x87;
  for(int i=0;i<6;i++)p[2+i]=(byte)(0xa0+i);
  int s=8;
  u16(p,s,4123);u16(p,s+2,3);u16(p,s+4,-112);u16(p,s+6,-87);
  u32(p,s+8,1500);u32(p,s+12,700);u32(p,s+16,3725);u32(p,s+20,90061);
  u32(p,s+24,400);u32(p,s+28,300);u32(p,s+32,1000);u32(p,s+36,500);
  u16(p,s+40,2);u16(p,s+42,-30);u16(p,s+44,5);u16(p,s+46,9);u32(p,s+48,7200);u32(p,s+52,4);
  List<String> results=new ArrayList<>();
  RadioProtocol.Events events=(RadioProtocol.Events)Proxy.newProxyInstance(RadioProtocol.Events.class.getClassLoader(),new Class[]{RadioProtocol.Events.class},(o,m,v)->{if(m.getName().equals("actionResult"))results.add((String)v[0]);return null;});
  new MeshCoreProtocol().receive(p,events);
  check(results.size()==1,"One status result");
  String text=results.get(0);
  check(text.startsWith("Repeater status: a0a1a2a3a4a5\n"),"Header names the repeater: "+text);
  for(String want:new String[]{"Battery: 4.12 V","Uptime: 1d 01:01:01","Noise floor: -112 dBm","Last RSSI: -87 dBm","Last SNR: -7.50 dB",
    "Packets received: 1500","Packets sent: 700","Received flood · direct: 1000 · 500","Sent flood · direct: 400 · 300",
    "Duplicates flood · direct: 9 · 5","TX airtime: 01:02:05","RX airtime: 02:00:00","Transmit queue: 3","Receive errors: 4","Error events: 2"})
   check(text.contains("\n"+want),"Missing "+want+" in "+text);
  // Older firmware: shorter struct; only the fields present are shown, nothing is read past the end.
  String older=MeshCoreStatus.describe(Arrays.copyOf(p,8+12));
  check(older.contains("Battery: 4.12 V")&&older.contains("Packets received: 1500")&&!older.contains("Uptime")&&!older.contains("RX airtime"),"Short frame: "+older);
  check(MeshCoreStatus.describe(Arrays.copyOf(p,8)).equals("Repeater status: a0a1a2a3a4a5"),"Header only");
  System.out.println("MeshCoreStatusSmoke OK");
 }
}
