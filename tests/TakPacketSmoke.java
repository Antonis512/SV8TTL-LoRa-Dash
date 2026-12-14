package org.overmesh.android;
import java.lang.reflect.Proxy;
import java.util.*;
/** Meshtastic ATAK plugin packets (port 72): position and chat from ATAK users. */
public class TakPacketSmoke {
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 public static void main(String[] args){
  byte[] contact=new ProtoWire.Writer().bytes(1,"BRAVO-1".getBytes()).bytes(2,"ANDROID-1".getBytes()).build();
  byte[] group=new ProtoWire.Writer().varint(1,2).varint(2,9).build();
  byte[] pli=new ProtoWire.Writer().fixed32(1,379800000).fixed32(2,237200000).varint(3,120).build();
  TakPacket p=TakPacket.parse(new ProtoWire.Writer().bytes(2,contact).bytes(3,group).bytes(5,pli).build());
  check(p!=null&&!p.compressed&&p.position&&p.callsign.equals("BRAVO-1")&&p.team==9,"pli packet");
  check(Math.abs(p.latitude-37.98)<1e-9&&Math.abs(p.longitude-23.72)<1e-9,"pli coordinates");
  // Southern/western coordinates are signed.
  byte[] south=new ProtoWire.Writer().fixed32(1,-339000000&0xffffffffL).fixed32(2,-584000000&0xffffffffL).build();
  TakPacket s=TakPacket.parse(new ProtoWire.Writer().bytes(5,south).build());
  check(s.position&&Math.abs(s.latitude+33.9)<1e-9&&Math.abs(s.longitude+58.4)<1e-9&&s.name().equals("ATAK"),"negative coordinates "+s.latitude);
  byte[] chat=new ProtoWire.Writer().bytes(1,"On my way".getBytes()).bytes(2,"All Chat Rooms".getBytes()).build();
  TakPacket c=TakPacket.parse(new ProtoWire.Writer().bytes(2,contact).bytes(6,chat).build());
  check(c.message.equals("On my way")&&c.to.equals("All Chat Rooms")&&!c.position,"chat packet");
  check(TakPacket.parse(new ProtoWire.Writer().varint(1,1).bytes(2,contact).build()).compressed,"compressed flag");
  check(TakPacket.parse(new byte[]{(byte)0xff,(byte)0xff})==null,"bad packet");
  System.out.println("TAK packets: position, signed coordinates, chat and compressed flag passed");
 }
}
