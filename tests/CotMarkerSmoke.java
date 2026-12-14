package org.overmesh.android;
import java.nio.charset.StandardCharsets;
/** Marks as CoT for ATAK (Meshtastic plugin, port 257): types, size, round trip, delete, and reading ATAK's own markers. */
public class CotMarkerSmoke {
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 public static void main(String[] args){
  check(CotMarker.type("friendly-medical").equals("a-f-G-U-S-M"),"medical type");
  check(CotMarker.type("hostile-drone").equals("a-h-A-M-F-Q")&&CotMarker.type("unknown").equals("a-u-G")&&CotMarker.type("mark").equals("b-m-p-s-m"),"types");
  for(String a:new String[]{"friendly","hostile","neutral","unknown"}){
   check(CotMarker.symbol(CotMarker.type(a)).equals(a),"plain round trip "+a);
   for(String f:MeshCoreMarker.FUNCTION_NAMES)check(CotMarker.symbol(CotMarker.type(a+"-"+f)).equals(a+"-"+f),"round trip "+a+"-"+f);}
  long now=1_797_000_000_000L;
  String uid=CotMarker.uid("!a1b2c3d4","k3z");
  String xml=CotMarker.event(uid,"friendly-medical",37.9822,23.7215,"Aid tent","Water and first aid",now,now+6*3600000L);
  byte[] packed=CotMarker.compress(xml);
  check(packed.length<=CotMarker.MAX_BYTES,"typical mark fits one packet: "+packed.length);
  CotMarker.Event back=CotMarker.parse(packed);
  check(back!=null&&back.uid.equals("SV8-a1b2c3d4-k3z")&&back.type.equals("a-f-G-U-S-M")&&back.title.equals("Aid tent")&&back.note.equals("Water and first aid"),"round trip");
  check(Math.abs(back.latitude-37.9822)<1e-6&&back.stale==now+6*3600000L,"point and stale");
  // Escaping survives the round trip.
  CotMarker.Event esc=CotMarker.parse(CotMarker.compress(CotMarker.event(uid,"mark",1,2,"A<B>","x & \"y\" 'z'",now,0)));
  check(esc.title.equals("A<B>")&&esc.note.equals("x & \"y\" 'z'")&&esc.type.equals("b-m-p-s-m"),"escaping");
  CotMarker.Event del=CotMarker.parse(CotMarker.compress(CotMarker.delete(uid,now)));
  check(del!=null&&del.deleteUid.equals(uid),"delete");
  // A marker as ATAK writes it (plain XML, single quotes, extra detail).
  String atak="<?xml version='1.0' encoding='UTF-8' standalone='yes'?><event version='2.0' uid='ANDROID-1-m1' type='a-h-G-E-V' time='2026-12-14T20:00:00.000Z' start='2026-12-14T20:00:00.000Z' stale='2026-12-15T20:00:00.000Z' how='h-g-i-g-o'><point lat='-33.9' lon='-58.4' hae='12.0' ce='9999999.0' le='9999999.0' /><detail><contact callsign='Truck'/><remarks source='x'>Two men</remarks><color argb='-1'/></detail></event>";
  CotMarker.Event a=CotMarker.parse(atak.getBytes(StandardCharsets.UTF_8));
  check(a!=null&&CotMarker.symbol(a.type).equals("hostile-vehicle")&&a.title.equals("Truck")&&a.note.equals("Two men")&&Math.abs(a.longitude+58.4)<1e-9,"ATAK marker");
  check(CotMarker.symbol("u-d-f")==null&&CotMarker.symbol("a-f-G-U-C").equals("friendly"),"non-mark types");
  check(CotMarker.parse(new byte[]{(byte)0xC2,1,2,3})==null&&CotMarker.parse("hello".getBytes())==null,"other payloads ignored");
  check(CotMarker.parse("<!DOCTYPE x [<!ENTITY e SYSTEM 'file:///etc/passwd'>]><event uid='u' type='a-f-G'><point lat='1' lon='2'/><detail><contact callsign='&e;'/></detail></event>".getBytes()).title.equals("&e;"),"entities are not resolved");
  // Too long: the description is cut with an ellipsis so the mark still fits one packet.
  String longNote="Two cars parked behind the old school, engines running, about six people waiting near the gate with bags";
  byte[] cut=CotMarker.fitted(uid,"hostile-vehicle",37.9,23.7,"Checkpoint North",longNote,now,0);
  check(cut!=null&&cut.length<=CotMarker.MAX_BYTES,"fitted size");
  CotMarker.Event c=CotMarker.parse(cut);
  check(c.title.equals("Checkpoint North")&&c.note.endsWith("…")&&longNote.startsWith(c.note.substring(0,c.note.length()-1).trim())&&c.note.length()>10,"description cut: "+c.note);
  byte[] same=CotMarker.fitted(uid,"friendly",37.9,23.7,"Aid","Water",now,0);
  check(CotMarker.parse(same).note.equals("Water"),"short description unchanged");
  StringBuilder names=new StringBuilder();for(int i=0;i<100;i++)names.appendCodePoint(0x391+(i*7)%25);String longName=names.toString();
  CotMarker.Event n=CotMarker.parse(CotMarker.fitted(uid,"friendly",37.9,23.7,longName,"x",now,0));
  check(n.title.endsWith("…")&&n.note.isEmpty(),"name cut when needed");
  System.out.println("CoT marks for ATAK: types, one-packet size, round trip, delete and ATAK markers passed");
 }
}
