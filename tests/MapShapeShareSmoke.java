package org.overmesh.android;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.*;
/** Overlays and geofences as text messages: encoding, splitting, reassembly. */
public class MapShapeShareSmoke {
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 public static void main(String[] args) throws Exception {
  // Google's published polyline example.
  List<double[]> sample=Arrays.asList(new double[]{-120.2,38.5},new double[]{-120.95,40.7},new double[]{-126.453,43.252});
  check(MapShapeShare.encodePoints(sample).equals("_p~iF~ps|U_ulLnnqC_mqNvxq`@"),"polyline "+MapShapeShare.encodePoints(sample));
  List<double[]> back=MapShapeShare.decodePoints("_p~iF~ps|U_ulLnnqC_mqNvxq`@");
  check(back.size()==3&&Math.abs(back.get(2)[0]+126.453)<1e-9&&Math.abs(back.get(2)[1]-43.252)<1e-9,"decode");
  // A closed area: the closing point is not sent and comes back on receipt.
  JSONArray ring=new JSONArray();
  double[][] corners={{23.72,37.98},{23.73,37.98},{23.73,37.99},{23.725,37.995},{23.72,37.99},{23.72,37.98}};
  for(double[] c:corners)ring.put(new JSONArray().put(c[0]).put(c[1]));
  JSONObject geometry=new JSONObject().put("type","Polygon").put("coordinates",new JSONArray().put(ring));
  List<double[]> points=MapShapeShare.points(geometry);
  check(points.size()==5,"ring without closing point");
  String data=MapShapeShare.data("geofence","Polygon","Πλατεία | North",points);
  check(data.startsWith("G|Πλατεία / North|"),"kind and clean name "+data);
  List<String> one=MapShapeShare.messages("abc",data,125);
  check(one.size()==1&&one.get(0).startsWith("ov:abc:1/1:G|"),"one message "+one);
  // Shared fixture with tests/map-shapes.cjs: the browser must count the same.
  check(one.get(0).equals("ov:abc:1/1:G|Πλατεία / North|_~xfF_ywoC?o}@o}@?g^f^f^f^"),"fixture "+one.get(0));
  List<String> many=MapShapeShare.messages("abc",data,30);
  check(many.size()>1,"split");
  StringBuilder joined=new StringBuilder();
  for(String m:many){
   check(MapShapeShare.bytes(m)<=30,"part fits "+m);
   MapShapeShare.Part p=MapShapeShare.parse(m);check(p!=null,"part parses "+m);
   check(!p.chunk.startsWith(" ")&&!p.chunk.endsWith(" "),"no edge space '"+p.chunk+"'");
   joined.append(p.chunk);
  }
  check(joined.toString().equals(data),"chunks join");
  // Parts can arrive out of order; other senders do not mix in.
  MapShapeShare.Assembler a=new MapShapeShare.Assembler();
  String result=null;
  for(int i=many.size()-1;i>=0;i--){
   if(i>0)check(a.accept("other",MapShapeShare.parse(many.get(i)),1000)==null,"other sender");
   String r=a.accept("alpha",MapShapeShare.parse(many.get(i)),1000);if(i>0)check(r==null,"incomplete");else result=r;
  }
  check(data.equals(result),"reassembled");
  // Old parts expire.
  MapShapeShare.Assembler b=new MapShapeShare.Assembler();
  b.accept("alpha",MapShapeShare.parse(many.get(0)),0);
  for(int i=1;i<many.size();i++)check(b.accept("alpha",MapShapeShare.parse(many.get(i)),MapShapeShare.PART_TIMEOUT_MS+1)==null,"expired");
  MapShapeShare.Shape shape=MapShapeShare.decode(result);
  check(shape.kind.equals("geofence")&&shape.name.equals("Πλατεία / North"),"shape kind/name");
  JSONArray outer=shape.geometry.getJSONArray("coordinates").getJSONArray(0);
  check(outer.length()==6&&outer.getJSONArray(0).toString().equals(outer.getJSONArray(5).toString()),"ring closed again");
  check(MapShapeShare.decode("L|Road|"+MapShapeShare.encodePoints(sample)).geometry.getString("type").equals("LineString"),"line");
  // Expiry and unknown options in the kind field.
  String timed=MapShapeShare.data("overlay","LineString","Road",sample,1_800_000_000_000L);
  check(timed.startsWith("L,x"+Long.toString(30_000_000L,36)+"|Road|"),"expiry option "+timed);
  check(MapShapeShare.decode(timed).expires==1_800_000_000_000L,"expiry decoded");
  check(MapShapeShare.decode("L,q7,x"+Long.toString(30_000_000L,36)+"|Road|"+MapShapeShare.encodePoints(sample)).expires==1_800_000_000_000L,"unknown options ignored");
  // Circle and style: the centre and radius go over the radio; the receiver rebuilds the polygon.
  JSONObject circle=new JSONObject().put("lon",23.72).put("lat",37.98).put("r",250);
  JSONObject style=new JSONObject().put("c","r").put("s","d");
  String zone=MapShapeShare.data("overlay","Polygon","Zone",points,0,style,circle);
  check(zone.equals("A,r250,cr,sd|Zone|_~xfF_ywoC"),"circle data "+zone);
  MapShapeShare.Shape round=MapShapeShare.decode(zone);
  check(round.circle!=null&&round.circle.getLong("r")==250&&round.style.getString("c").equals("r")&&round.style.getString("s").equals("d"),"circle and style decoded");
  JSONArray rim=round.geometry.getJSONArray("coordinates").getJSONArray(0);
  check(rim.length()==49&&Math.abs(rim.getJSONArray(0).getDouble(0)-(23.72+250/(111320*Math.cos(Math.toRadians(37.98)))))<1e-9,"circle ring");
  check(MapShapeShare.decode("G,w3,cb|Fence|"+MapShapeShare.encodePoints(points)).style.getInt("w")==3,"width");
  boolean lineCircle=false;try{MapShapeShare.decode("L,r100|Bad|_~xfF_ywoC");}catch(RuntimeException e){lineCircle=true;}check(lineCircle,"a line cannot be a circle");
  for(String bad:new String[]{"A|x|_p~iF~ps|U","X|x|_p~iF~ps|U_ulLnnqC","G||_p~iF~ps|U_ulLnnqC_mqNvxq`@","G|x|_p~iF~ps|"}){
   boolean failed=false;try{MapShapeShare.decode(bad);}catch(RuntimeException e){failed=true;}check(failed,"rejects "+bad);
  }
  // A mark too long for one message goes in the same parts; the joined text is the usual marker.
  String note="Νερό και σκιά δίπλα στο εκκλησάκι, η πηγή τρέχει όλο το χρόνο, προσοχή στον κατήφορο";
  check(MeshCoreMarker.fitsParts("Πηγή",note)&&!MeshCoreMarker.fitsParts("Πηγή",note+note+note),"mark part limits");
  String marker=MeshCoreMarker.encode(37.985,23.727,"Πηγή","friendly-medical",note,"k3p",1_800_000_000_000L);
  List<String> markParts=MapShapeShare.messages("k3p",marker,120);
  check(markParts.size()>1&&markParts.size()<=MapShapeShare.MAX_MESSAGES,"mark parts "+markParts.size());
  MapShapeShare.Assembler m=new MapShapeShare.Assembler();String markJoined=null;
  for(int i=markParts.size()-1;i>=0;i--)markJoined=m.accept("alpha",MapShapeShare.parse(markParts.get(i)),0);
  check(marker.equals(markJoined),"mark joined");
  MeshCoreMarker fromParts=MeshCoreMarker.parse("Alpha",markJoined,true);
  check(fromParts!=null&&fromParts.note.equals(note)&&fromParts.symbol.equals("friendly-medical")&&fromParts.share.equals("k3p"),"mark from parts");
  check(MapShapeShare.parse("ov:abc:3/2:x")==null&&MapShapeShare.parse("hello")==null&&MapShapeShare.parse("ov:ABC:1/1:x")==null,"bad headers");
  System.out.println("Map shape share: polyline, split without edge spaces, out-of-order reassembly, expiry and decode passed");
 }
}
