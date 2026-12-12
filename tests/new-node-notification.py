"""Run production notification-name update methods against a fake Android host; no APK."""
from pathlib import Path
import os, subprocess, tempfile
root=Path(__file__).resolve().parents[1]
source=(root/'src/main/java/MessageNotifications.java').read_text(encoding='utf-8')
methods='    static String newNodeText'+source.split('    static String newNodeText',1)[1].split('    static boolean allowed',1)[0]
methods=methods.replace('android.service.notification.StatusBarNotification','StatusBarNotification')
harness=r"""
import java.util.*;
public class NewNodeNotificationProbe {
 static class Extras {String text="";CharSequence getCharSequence(String key,String fallback){return text;}}
 static class Notification {
  static final String EXTRA_TEXT="text";
  Extras extras=new Extras();boolean once;String expanded="",intent="open-original-node";
  static class BigTextStyle {String text;BigTextStyle bigText(String t){text=t;return this;}}
  static class Builder {
   Notification n;
   static Builder recoverBuilder(Context c,Notification prior){Builder b=new Builder();b.n=new Notification();b.n.intent=prior.intent;return b;}
   Builder setContentText(String t){n.extras.text=t;return this;}
   Builder setStyle(BigTextStyle s){n.expanded=s.text;return this;}
   Builder setOnlyAlertOnce(boolean v){n.once=v;return this;}
   Notification build(){return n;}
  }
 }
 static class StatusBarNotification {
  String tag;int id=204;Notification n=new Notification();
  StatusBarNotification(String tag,String text){this.tag=tag;n.extras.text=text;}
  int getId(){return id;}String getTag(){return tag;}Notification getNotification(){return n;}
 }
 static class NotificationManager {
  List<StatusBarNotification> active=new ArrayList<>();int posts;Notification last;String tag;boolean denied;
  StatusBarNotification[] getActiveNotifications(){if(denied)throw new SecurityException();return active.toArray(new StatusBarNotification[0]);}
  void notify(String t,int id,Notification n){posts++;tag=t;last=n;for(StatusBarNotification a:active)if(a.tag.equals(t))a.n=n;}
 }
 static class Context {NotificationManager manager=new NotificationManager();NotificationManager getSystemService(Class<NotificationManager> c){return manager;}}
 __METHODS__
 static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
 public static void main(String[] args){
  check(newNodeText("!12345678",null).equals("!12345678"),"Missing name uses node ID");
  check(newNodeText("!12345678","  ").equals("!12345678"),"Whitespace is missing");
  check(newNodeText("!12345678"," Station ").equals("Station · !12345678"),"Reported name and ID both shown");
  Context c=new Context();NotificationManager m=c.manager;
  m.active.add(new StatusBarNotification("new-node:receiver-b:!12345678","!12345678"));
  updateNewNodeName(c,"receiver-a","!12345678","Station");check(m.posts==0,"Receiver isolation");
  m.active.add(new StatusBarNotification("new-node:receiver-a:!12345678","!12345678"));
  updateNewNodeName(c,"receiver-a","!12345678","Station");
  check(m.posts==1&&m.last.extras.text.equals("Station · !12345678")&&m.last.expanded.equals(m.last.extras.text),"Late name updates collapsed and expanded text");
  check(m.last.once&&m.last.intent.equals("open-original-node"),"Silent update preserves original tap action");
  updateNewNodeName(c,"receiver-a","!12345678","Station");check(m.posts==1,"Same identity does not repost");
  updateNewNodeName(c,"receiver-a","!12345678","!12345678");check(m.posts==1,"Partial report does not remove name");
  updateNewNodeName(c,"receiver-a","!12345678","Renamed");check(m.posts==2&&m.last.once,"Later rename stays silent");
  m.active.clear();updateNewNodeName(c,"receiver-a","!12345678","Again");check(m.posts==2,"Dismissed notification is not resurrected");
  m.denied=true;updateNewNodeName(c,"receiver-a","!12345678","Again");check(m.posts==2,"Permission race is safe");
  System.out.println("New node notification: name/ID formatting, late identity, silent update, receiver isolation, no downgrade, dismissal and tap action passed");
 }
}
""".replace('__METHODS__',methods)
jdk=Path(os.environ['JAVA_HOME'])/'bin'
with tempfile.TemporaryDirectory(prefix='node-notification-') as tmp:
 java=Path(tmp)/'NewNodeNotificationProbe.java';java.write_text(harness,encoding='utf-8')
 subprocess.run([str(jdk/'javac'),'-encoding','UTF-8','-d',tmp,str(java)],check=True)
 subprocess.run([str(jdk/'java'),'-cp',tmp,'NewNodeNotificationProbe'],check=True)
