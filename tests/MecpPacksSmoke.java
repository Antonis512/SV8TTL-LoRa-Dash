package org.overmesh.android;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
/** MECP code texts from the MECP repository: versions, what is kept of a pack, and what is refused. */
public class MecpPacksSmoke {
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 static boolean refused(JSONObject pack){try{MecpPacks.slim(pack,"x");return false;}catch(Exception e){return true;}}
 public static void main(String[] args) throws Exception {
  check("1.5.0".equals(MecpPacks.version("v1.5.0"))&&MecpPacks.version("1.5.0")==null&&MecpPacks.version("v1.5")==null&&MecpPacks.version("v1.5.0-rc1")==null,"release tags");
  check(MecpPacks.compare("1.10.0","1.9.9")>0&&MecpPacks.compare("1.5.0","1.5.0")==0&&MecpPacks.compare("1.4.1","1.5.0")<0,"compare");
  check("v1.6.2".equals(MecpPacks.tagFromLocation("https://github.com/mecp-org/MECP/releases/tag/v1.6.2"))&&MecpPacks.tagFromLocation("https://github.com/mecp-org/MECP/releases")==null
   &&MecpPacks.tagFromLocation("https://evil.example/mecp-org/MECP/releases/tag/v9.9.9x")==null,"tag from redirect");
  check(MecpPacks.sameMajor("1.9.0")&&!MecpPacks.sameMajor("2.0.0"),"major");
  // The built-in packs and MecpPacks.BUNDLED name the same version.
  String bundled=new String(Files.readAllBytes(Paths.get("src/main/assets/mecp-codes.js")),StandardCharsets.UTF_8);
  check(bundled.contains("const MECP_BUNDLED={\"version\":\""+MecpPacks.BUNDLED+"\""),"bundled version "+MecpPacks.BUNDLED);
  JSONObject pack=new JSONObject("{\"language\":\"el\",\"language_name\":\"Ελληνικά\",\"language_name_en\":\"Greek\",\"text_direction\":\"ltr\",\"severities\":{\"0\":{\"local\":\"MAYDAY\",\"label\":\"MAYDAY / Απειλή\"},\"1\":{\"local\":\"ΕΠΕΙΓΟΝ\",\"label\":\"U\"},\"2\":{\"local\":\"S\",\"label\":\"S\"},\"3\":{\"local\":\"R\",\"label\":\"R\"}},"
   +"\"categories\":{\"M\":{\"name\":\"Ιατρικό\",\"icon\":\"medical\"}},\"codes\":{\"M01\":\"Τραυματισμός\\n\"},\"ui\":{\"unknown_code\":\"Άγνωστος κωδικός\"},\"extra\":{\"big\":\"dropped\"}}");
  JSONObject slim=MecpPacks.slim(pack,"abc");
  check(slim.getJSONObject("codes").getString("M01").equals("Τραυματισμός")&&!slim.has("extra")&&slim.getString("sha256").equals("abc"),"slim "+slim);
  check(slim.getString("name").equals("Ελληνικά")&&slim.getString("nameEn").equals("Greek")&&slim.getString("direction").equals("ltr"),"language names");
  JSONObject rtl=new JSONObject(pack.toString()).put("text_direction","rtl");rtl.remove("language_name");
  check(MecpPacks.slim(rtl,"x").getString("direction").equals("rtl")&&MecpPacks.slim(rtl,"x").getString("name").equals("el"),"rtl and missing name");
  check(slim.getJSONObject("severities").getJSONObject("1").getString("local").equals("ΕΠΕΙΓΟΝ")&&slim.getJSONObject("ui").getString("unknown_code").equals("Άγνωστος κωδικός"),"severities and ui");
  JSONObject badCode=new JSONObject(pack.toString());badCode.getJSONObject("codes").put("m1","x");check(refused(badCode),"bad code id");
  JSONObject strayCategory=new JSONObject(pack.toString());strayCategory.getJSONObject("codes").put("Z01","x");check(refused(strayCategory),"code without category");
  JSONObject noSeverity=new JSONObject(pack.toString());noSeverity.getJSONObject("severities").remove("3");check(refused(noSeverity),"missing severity");
  JSONObject empty=new JSONObject(pack.toString());empty.getJSONObject("codes").put("M01","  ");check(refused(empty),"empty text");
  JSONObject stored=new JSONObject().put("version","1.6.0").put("packs",new JSONObject().put("en",slim).put("el",slim));
  check(MecpPacks.usable(new JSONObject().put("version","1.6.0").put("packs",new JSONObject().put("en",slim))),"English alone is enough");
  check(!MecpPacks.usable(new JSONObject().put("version","1.6.0").put("packs",new JSONObject().put("el",slim))),"English is needed");
  check(MecpPacks.usable(stored)&&!MecpPacks.usable(new JSONObject(stored.toString()).put("version","2.0.0"))&&!MecpPacks.usable(new JSONObject().put("version","1.6.0")),"usable");
  check(MecpPacks.sha256("abc".getBytes(StandardCharsets.UTF_8)).equals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"),"sha256");
  check(SettingsBackup.deviceOnly("mecp_checked_at"),"last check stays on this phone");
  System.out.println("MECP packs: release tags, versions, slim packs, refusals, bundled version passed");
 }
}
