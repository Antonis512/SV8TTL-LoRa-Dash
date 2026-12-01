package org.overmesh.android;
import org.json.*;
final class RouteAssertions {
 static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
 static JSONObject node(MapData map,String device,String sender)throws Exception{
  JSONArray rows=map.nodes();for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i);if(row.getString("device").equals(device)&&row.getString("id").equals(sender))return row;}throw new AssertionError("Missing node");
 }
 static void run(ChatStore store)throws Exception{
  MapData map=new MapData(store,true);long t=System.currentTimeMillis()-10000;
  map.sharedLocation("mt","route-rx","route-one","!11111111","Walker",0,38,23,t-1000);
  map.sharedLocation("mt","route-rx","route-one","!11111111","Walker",0,38.01,23.01,t);
  check(node(map,"route-rx","!11111111").getDouble("lat")==38.01,"Shared reports update last-known node position");
  map.sharedLocation("mt","route-rx","route-old","!11111111","Walker",0,37,22,t-2000);
  check(node(map,"route-rx","!11111111").getDouble("lat")==38.01,"Late old report cannot move node backwards");
  map.sharedLocation("mt","route-other","route-two","!11111111","Walker",0,39,24,t);
  map.sharedLocation("mt","route-rx","route-three","!22222222","Other",0,40,25,t);
  map.sharedLocation("mt","route-rx","route-four","!11111111","Walker",1,38.01,23.01,t);
  JSONObject route=new JSONObject().put("radio","mt").put("device","route-rx").put("sender","!11111111").put("channel",0).put("from",t-2000).put("to",t);
  map.deleteSharedRoute(route);
  check(node(map,"route-rx","!11111111").getDouble("lat")==38.01,"Deleting route preserves latest node point");
  JSONArray reports=MapLocationHistory.read(store.getWritableDatabase());int others=0;
  for(int i=0;i<reports.length();i++){JSONObject r=reports.getJSONObject(i);if(r.getString("device").startsWith("route-")){check(!(r.getString("device").equals("route-rx")&&r.getString("sender").equals("!11111111")&&r.getInt("channel")==0),"Selected route removed");others++;}}
  check(others==3,"Deletion isolates other sender, receiver and channel");
  map.sharedLocation("mt","route-rx","route-new","!11111111","Walker",0,38.02,23.02,t+1000);
  map.deleteSharedRoute(route);
  check(node(map,"route-rx","!11111111").getDouble("lat")==38.02,"New report remains after deleting old selection");
  map.sharedLocation("mt","!33333333","sent-test","!33333333","Own",0,38,23,t);
  check(node(map,"!33333333","!33333333").getString("positionSource").equals("shared_phone_sent"),"Sent phone position has explicit provenance");
  MapLocationHistory.record(store.getWritableDatabase(),"mt","route-legacy","legacy","!44444444","Legacy",0,41,26,t,t);
  map=new MapData(store,true);
  check(node(map,"route-legacy","!44444444").getDouble("lat")==41,"Previously saved trails promote last-known position on reopen");
  map.node("mt","route-legacy","!44444444","Legacy","",new NodePosition(42,27,t+2000,0,t+2000,32,"mt_live"),false);
  map=new MapData(store,true);
  check(node(map,"route-legacy","!44444444").getDouble("lat")==42,"Promotion preserves a newer native position");
 }
}
