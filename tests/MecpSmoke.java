package org.overmesh.android;
/** MECP outside the page: priority, codes, first valid position, "Name: " prefix, and the ATAK marker. */
public class MecpSmoke {
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 public static void main(String[] args) throws Exception {
  Mecp m=Mecp.parse("MECP/0/M01 M07 2pax 47.3769,8.5417 trapped\n");
  check(m!=null&&m.severity==0&&m.codes.length==2&&m.codes[1].equals("M07")&&m.hasPosition&&m.latitude==47.3769&&m.longitude==8.5417,"position");
  check(m.text.equals("MECP/0/M01 M07 2pax 47.3769,8.5417 trapped"),"one line ending removed");
  Mecp spaced=Mecp.parse("MECP/1/P05 +48.8566, 2.3522.");
  check(spaced.hasPosition&&spaced.latitude==48.8566&&spaced.longitude==2.3522,"spaced and punctuated");
  Mecp skipped=Mecp.parse("MECP/1/P05 99.5,10.0 then 37.98,23.72");
  check(skipped.hasPosition&&skipped.latitude==37.98,"out of range skipped");
  check(!Mecp.parse("MECP/3/L02 Great view 2,5 km").hasPosition,"no decimal point, no position");
  check(!Mecp.parse("MECP/3/L02 x47.37,8.54").hasPosition,"needs a boundary");
  for(String bad:new String[]{"MECP/4/M01","mecp/0/M01","MECP/0/m01","MECP/0/M01 a\nb","see MECP/0/M01","MECP/0/M01\n\n","MECP/0/ M01"})check(Mecp.parse(bad)==null,"not MECP: "+bad);
  // MECP 1.6.0: any run of spaces separates, trailing ones are dropped; the kept text has single spaces for mecp.js.
  for(String loose:new String[]{"MECP/0/M01  M07 37.98,23.72 near  bridge","MECP/0/M01\tM07\u00A0 37.98,23.72 near  bridge","MECP/0/M01 M07 37.98,23.72 near  bridge \u3000\n"}){
   Mecp l=Mecp.parse(loose);
   check(l!=null&&l.codes.length==2&&l.codes[1].equals("M07")&&l.hasPosition&&l.latitude==37.98&&l.longitude==23.72,"extra spaces: "+loose);
   check(l.text.equals("MECP/0/M01 M07 37.98,23.72 near  bridge"),"single spaces kept: "+l.text);
  }
  check(Mecp.parse("MECP/0/M01 ").text.equals("MECP/0/M01"),"trailing space");
  check(Mecp.parse("MECP/1/M01  M07x").codes.length==1,"a code ends at a space");
  check("MECP/0/M01".equals(Mecp.messageText("MECP/0/M01"))&&"MECP/0/M01 x".equals(Mecp.messageText("ALPHA-1: MECP/0/M01 x"))&&Mecp.messageText("hello: there")==null,"name prefix");
  String xml=CotMarker.colouredEvent("SV8-a-mecp",0xFFF85149,37.98,23.72,"MAYDAY: Injury & <cold>","MECP/0/M01 37.98,23.72",0,3600000);
  check(xml.contains("type=\"b-m-p-s-m\"")&&xml.contains("<color argb=\"-503479\"/>")&&xml.contains("callsign=\"MAYDAY: Injury &amp; &lt;cold&gt;\""),"coloured CoT "+xml);
  int size=CotMarker.compress(xml).length;check(size<=CotMarker.MAX_BYTES||AtakFountain.blocks(size+1)<=AtakFountain.MAX_MARK_BLOCKS,"fits ATAK sending "+size);
  System.out.println("MECP outside the page: parse, position, name prefix and coloured ATAK marker passed");
 }
}
