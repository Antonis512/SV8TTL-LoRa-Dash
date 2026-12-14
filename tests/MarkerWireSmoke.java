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
  check(MeshCoreMarker.parse("a","m:37.9,23.7|Post|poi|x|bad",false)==null,"unknown symbol code rejected");
  check(MeshCoreMarker.parse("a","m:37.9,23.7|Post|poix",false)==null,"no loose suffix");
  // Meshtastic: the symbol travels as the waypoint emoji icon and comes back.
  for(String s:MeshCoreMarker.SYMBOL_NAMES)check(MeshtasticProtocol.waypointSymbol(MeshtasticProtocol.waypointIcon(s)).equals(s),"icon round trip "+s);
  check(MeshtasticProtocol.waypointSymbol(0x1F600).equals("mark"),"other emoji is a plain mark");
  byte[] body=new ProtoWire.Writer().varint(1,77).fixed32(2,(int)Math.round(37.9e7)).fixed32(3,(int)Math.round(23.7e7))
    .bytes(6,"Gate".getBytes()).bytes(7,"Two cars".getBytes()).fixed32(8,MeshtasticProtocol.waypointIcon("hostile")).build();
  List<Object[]> seen=new ArrayList<>();
  RadioProtocol.Events events=(RadioProtocol.Events)Proxy.newProxyInstance(RadioProtocol.Events.class.getClassLoader(),new Class[]{RadioProtocol.Events.class},(o,m,v)->{
   if(m.getName().equals("waypoint")&&v.length==10)seen.add(v);
   if(m.isDefault())return java.lang.reflect.InvocationHandler.invokeDefault(o,m,v);
   return m.getReturnType()==boolean.class?false:null;});
  new MeshtasticProtocol().receive(RadioActionsSmoke.packet(0x0badcafeL,0,8,body),events);
  check(seen.size()==1&&((Integer)seen.get(0)[9])==0x1F534,"waypoint icon reaches the app");
  System.out.println("Marker wire: plain and extended MeshCore markers, Meshtastic waypoint icons passed");
 }
}
