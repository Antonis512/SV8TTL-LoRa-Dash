package org.overmesh.android;
import java.lang.reflect.Proxy;
import java.util.*;
/** Map marks on the wire: MeshCore marker text with optional symbol and text, Meshtastic waypoint icon. */
public class MarkerWireSmoke {
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 public static void main(String[] args){
  // Plain MeshCore Open form stays unchanged and readable.
  check(MeshCoreMarker.encode(37.9,23.7,"Camp","mark","").equals("m:37.900000,23.700000|Camp|poi"),"plain marker");
  MeshCoreMarker plain=MeshCoreMarker.parse("a","m:37.9,23.7|Camp|poi",false);
  check(plain!=null&&plain.title.equals("Camp")&&plain.symbol.equals("mark")&&plain.note.isEmpty(),"old marker readable");
  // Extra fields after poi.
  String wire=MeshCoreMarker.encode(37.9,23.7,"Gate","hostile","Two cars | parked");
  check(wire.equals("m:37.900000,23.700000|Gate|poi|h|Two cars / parked"),"extended marker "+wire);
  MeshCoreMarker extended=MeshCoreMarker.parse("a",wire,false);
  check(extended!=null&&extended.symbol.equals("hostile")&&extended.note.equals("Two cars / parked"),"extended marker parsed");
  check(MeshCoreMarker.encode(1,2,"N","mark","note").endsWith("|poi||note"),"text without symbol");
  MeshCoreMarker channel=MeshCoreMarker.parse("MeshCore","Alpha: m:37.9,23.7|Post|poi|f|",true);
  check(channel!=null&&channel.sender.equals("Alpha")&&channel.symbol.equals("friendly")&&channel.note.isEmpty(),"channel prefix with symbol");
  MeshCoreMarker future=MeshCoreMarker.parse("a","m:37.9,23.7|Post|poi|zz9|note",false);
  check(future!=null&&future.symbol.equals("mark")&&future.note.equals("note"),"unknown symbol code reads as a plain mark");
  // Share id and expiry: the same id updates the mark; mx:<id> deletes it.
  long expires=1_800_000_000_000L;
  String shared=MeshCoreMarker.encode(37.9,23.7,"Gate","hostile","","k3z",expires);
  check(shared.equals("m:37.900000,23.700000|Gate|poi|h||k3z|"+Long.toString(30_000_000L,36)),"shared marker "+shared);
  MeshCoreMarker withShare=MeshCoreMarker.parse("a",shared,false);
  check(withShare.share.equals("k3z")&&withShare.expires==expires,"share and expiry parsed");
  check(MeshCoreMarker.encode(37.9,23.7,"Gate","mark","","k3z",0).endsWith("|poi|||k3z"),"share without expiry");
  check("k3z".equals(MeshCoreMarker.deleted("mx:k3z",false))&&"k3z".equals(MeshCoreMarker.deleted("Alpha: mx:k3z",true)),"delete message");
  check(MeshCoreMarker.deleted("Alpha: mx:k3z",false)==null&&MeshCoreMarker.deleted("mx:k3zz",false)==null,"delete message strict");
  check(MeshCoreMarker.parse("a","m:37.9,23.7|Post|poix",false)==null,"no loose suffix");
  // Meshtastic: the symbol travels as the waypoint emoji icon and comes back.
  for(String s:MeshCoreMarker.SYMBOL_NAMES)check(MeshtasticProtocol.waypointSymbol(MeshtasticProtocol.waypointIcon(s)).equals(s),"icon round trip "+s);
  check(MeshtasticProtocol.waypointSymbol(0x1F600).equals("mark"),"other emoji is a plain mark");
  byte[] body=new ProtoWire.Writer().varint(1,77).fixed32(2,(int)Math.round(37.9e7)).fixed32(3,(int)Math.round(23.7e7))
    .varint(4,1_800_000_000L).bytes(6,"Gate".getBytes()).bytes(7,"Two cars".getBytes()).fixed32(8,MeshtasticProtocol.waypointIcon("hostile")).build();
  List<Object[]> seen=new ArrayList<>();
  RadioProtocol.Events events=(RadioProtocol.Events)Proxy.newProxyInstance(RadioProtocol.Events.class.getClassLoader(),new Class[]{RadioProtocol.Events.class},(o,m,v)->{
   if(m.getName().equals("waypoint")&&v.length==11)seen.add(v);
   if(m.isDefault())return java.lang.reflect.InvocationHandler.invokeDefault(o,m,v);
   return m.getReturnType()==boolean.class?false:null;});
  new MeshtasticProtocol().receive(RadioActionsSmoke.packet(0x0badcafeL,0,8,body),events);
  check(seen.size()==1&&((Integer)seen.get(0)[9])==0x1F534,"waypoint icon reaches the app");
  check(((Long)seen.get(0)[10])==1_800_000_000L&&!((Boolean)seen.get(0)[6]),"waypoint expiry reaches the app, not as a delete");
  byte[] delete=new MeshtasticProtocol().waypointCommand("x","Gate","",37.9,23.7,0,"",0,1);
  check(java.util.Arrays.toString(delete).contains("32, 1,"),"delete waypoint carries expire=1");
  // Symbol types: affiliation letter + 2-letter type; older codes unchanged.
  check(MeshCoreMarker.symbolCode("unknown-wildfire").equals("uwf")&&MeshCoreMarker.symbolName("hfi").equals("hostile-fire")&&MeshCoreMarker.waypointDescription("unknown-smoke","Valley").equals("[Smoke] Valley"),"fire types");
  check(MeshCoreMarker.FUNCTIONS.length==MeshCoreMarker.FUNCTION_NAMES.length&&MeshCoreMarker.FUNCTIONS.length==MeshCoreMarker.FUNCTION_LABELS.length&&new java.util.HashSet<>(java.util.Arrays.asList(MeshCoreMarker.FUNCTIONS)).size()==MeshCoreMarker.FUNCTIONS.length,"type lists line up, codes unique");
  check(MeshCoreMarker.symbolCode("friendly-waterpoint").equals("fwp")&&MeshCoreMarker.symbolName("ftk").equals("friendly-tanker")&&MeshCoreMarker.symbolName("hfe").equals("hostile-engine"),"firefighting codes");
  String[] wp=MeshCoreMarker.fromWaypoint("friendly",MeshCoreMarker.waypointDescription("friendly-evacuation","North gate"));
  check(wp[0].equals("friendly-evacuation")&&wp[1].equals("North gate"),"two-word type tag round trip");
  check(MeshCoreMarker.fromWaypoint("friendly","[Not a type] x")[0].equals("friendly"),"unknown tag kept as text");
  check(MeshCoreMarker.symbolCode("friendly-medical").equals("fmd")&&MeshCoreMarker.symbolName("fmd").equals("friendly-medical"),"typed symbol code");
  check(MeshCoreMarker.symbolName("hlc").equals("hostile-police")&&MeshCoreMarker.symbolName("f").equals("friendly"),"typed and plain codes");
  check(MeshCoreMarker.symbolName("fzz").equals("mark")&&MeshCoreMarker.symbolCode("mark-medical").isEmpty()&&MeshCoreMarker.symbolCode("friendly-cat").isEmpty(),"unknown types");
  for(int i=0;i<MeshCoreMarker.FUNCTIONS.length;i++)for(String a:new String[]{"friendly","hostile","neutral","unknown"}){
   String name=a+"-"+MeshCoreMarker.FUNCTION_NAMES[i];check(MeshCoreMarker.symbolName(MeshCoreMarker.symbolCode(name)).equals(name),"round trip "+name);}
  String typed=MeshCoreMarker.encode(37.9,23.7,"Aid","neutral-medical","Tent");
  check(typed.equals("m:37.900000,23.700000|Aid|poi|nmd|Tent"),"typed marker "+typed);
  check(MeshCoreMarker.parse("a",typed,false).symbol.equals("neutral-medical"),"typed marker parsed");
  // Meshtastic: the affiliation is the icon; the type is a readable tag in the description.
  check(MeshtasticProtocol.waypointIcon("hostile-drone")==0x1F534,"typed icon");
  check(MeshCoreMarker.waypointDescription("friendly-medical","Tent").equals("[Medical] Tent")&&MeshCoreMarker.waypointDescription("friendly","Tent").equals("Tent"),"waypoint tag");
  String[] back=MeshCoreMarker.fromWaypoint("friendly","[medical] Tent");check(back[0].equals("friendly-medical")&&back[1].equals("Tent"),"waypoint tag read");
  back=MeshCoreMarker.fromWaypoint("mark","[Medical] Tent");check(back[0].equals("mark")&&back[1].equals("[Medical] Tent"),"no tag without affiliation");
  back=MeshCoreMarker.fromWaypoint("friendly","[Note] x");check(back[0].equals("friendly")&&back[1].equals("[Note] x"),"unknown tag kept as text");
  System.out.println("Marker wire: plain, extended and shared MeshCore markers, delete messages, Meshtastic waypoint icons and expiry passed");
 }
}
