package org.overmesh.android;
import java.nio.charset.StandardCharsets;
/** Marks as CoT for ATAK (Meshtastic plugin, port 257): types, size, round trip, delete, and reading ATAK's own markers. */
public class CotMarkerSmoke {
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 public static void main(String[] args){
  check(CotMarker.type("friendly-medical").equals("a-f-G-U-S-M"),"medical type");
  check(CotMarker.type("hostile-wildfire").equals("a-h-G")&&CotMarker.event("u","hostile-wildfire",38,23,"Fire","Ridge",0,0).contains("<remarks>[Wildfire] Ridge</remarks>"),"wildfire to ATAK");
  check(CotMarker.type("hostile-drone").equals("a-h-A-M-F-Q")&&CotMarker.type("unknown").equals("a-u-G")&&CotMarker.type("mark").equals("b-m-p-s-m"),"types");
  for(String a:new String[]{"friendly","hostile","neutral","unknown"}){
   check(CotMarker.symbol(CotMarker.type(a)).equals(a),"plain round trip "+a);
   for(String f:MeshCoreMarker.FUNCTION_NAMES){
    String[] back=CotMarker.symbol(CotMarker.type(a+"-"+f),java.util.Arrays.asList(MeshCoreMarker.FUNCTION_NAMES).indexOf(f)>=13?"["+MeshCoreMarker.FUNCTION_LABELS[java.util.Arrays.asList(MeshCoreMarker.FUNCTION_NAMES).indexOf(f)]+"] Ridge":"Ridge");
    check(back[0].equals(a+"-"+f)&&back[1].equals("Ridge"),"round trip "+a+"-"+f);}}
  check(CotMarker.type("friendly-tanker").equals("a-f-G")&&CotMarker.event("u","friendly-tanker",38,23,"T1","5 t",0,0).contains("<remarks>[Water tanker] 5 t</remarks>"),"tanker to ATAK");
  check(CotMarker.symbol("a-f-G","[Fire hydrant] Square")[0].equals("friendly-hydrant")&&CotMarker.symbol("a-f-G","[Fire hydrant] Square")[1].equals("Square"),"hydrant from ATAK");
  check(CotMarker.symbol("a-f-G-U-S-M","[Fire] x")[0].equals("friendly-medical")&&CotMarker.symbol("a-f-G","[Medical] x")[0].equals("friendly"),"only incidents from remarks");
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
  System.out.println("CoT marks for ATAK: types, one-packet size, round trip, delete and ATAK markers passed");
 }
}
