"""Copy Radio's waiting window and its choice of only favorites, run from the real RadioCopyUi with stand-in Android dialogs and timers.

Needs a JDK 21 (JAVA_HOME or on PATH) and the jars of the Java tests: run `npm test -- java` once first.
"""
import os, shutil, subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'build' / 'radio-copy-wait'
HOME = os.environ.get('JAVA_HOME')
tool = lambda name: str(Path(HOME) / 'bin' / name) if HOME else name

sources = {
'android/app/Activity.java': 'package android.app; public class Activity extends android.content.ContextWrapper {public Activity(){super(null);}public boolean isFinishing(){return false;}public boolean isDestroyed(){return false;}public java.io.File getNoBackupFilesDir(){return null;}}',
'android/os/Looper.java': 'package android.os; public class Looper {public static Looper getMainLooper(){return null;}}',
'android/os/SystemClock.java': 'package android.os; public class SystemClock {public static long elapsedRealtime(){return 0;}}',
'android/os/Handler.java': '''package android.os; import java.util.*; public class Handler {public static List<Runnable> waiting=new ArrayList<>();public Handler(Looper l){}
 public boolean postDelayed(Runnable r,long ms){waiting.add(r);return true;} public static void tick(){List<Runnable> now=waiting;waiting=new ArrayList<>();now.forEach(Runnable::run);}}''',
'android/view/View.java': 'package android.view; public class View {public View(android.content.Context c){}public void setPadding(int a,int b,int c,int d){}}',
'android/widget/LinearLayout.java': 'package android.widget; public class LinearLayout extends android.view.View {public static final int VERTICAL=1;public LinearLayout(android.content.Context c){super(c);}public void setOrientation(int o){}public void addView(android.view.View v){}}',
'android/widget/ProgressBar.java': 'package android.widget; public class ProgressBar extends android.view.View {public static int shown=-1;public ProgressBar(android.content.Context c,android.util.AttributeSet a,int s){super(c);}public void setMax(int m){}public void setProgress(int p){shown=p;}}',
'android/widget/ScrollView.java': 'package android.widget; public class ScrollView extends android.view.View {public ScrollView(android.content.Context c){super(c);}public void addView(android.view.View v){}}',
'android/widget/TextView.java': 'package android.widget; public class TextView extends android.view.View {public static String last="";public TextView(android.content.Context c){super(c);}public void setText(CharSequence s){last=""+s;}public void setTextIsSelectable(boolean b){}}',
'android/app/AlertDialog.java': '''package android.app; import android.content.*; import java.util.*;
public class AlertDialog implements DialogInterface {
 public static AlertDialog top;public String title="",text="";public CharSequence[] items;public OnClickListener item,cancel,yes,other;public boolean[] ticked;public OnCancelListener back;public boolean open;
 public void setCanceledOnTouchOutside(boolean b){} public void dismiss(){open=false;if(top==this)top=null;} public void cancel(){dismiss();} public void setMessage(CharSequence m){text=""+m;}
 public static class Builder {final AlertDialog d=new AlertDialog();public Builder(Context c){}
  public Builder setTitle(CharSequence t){d.title=""+t;return this;} public Builder setMessage(CharSequence t){d.text=""+t;return this;}
  public Builder setView(android.view.View v){d.text=android.widget.TextView.last;return this;} public Builder setCancelable(boolean b){return this;}
  public Builder setItems(CharSequence[] i,OnClickListener l){d.items=i;d.item=l;return this;}
  public Builder setMultiChoiceItems(CharSequence[] i,boolean[] c,OnMultiChoiceClickListener l){d.items=i;d.ticked=c;return this;}
  public Builder setPositiveButton(CharSequence t,OnClickListener l){d.yes=l;return this;} public Builder setNeutralButton(CharSequence t,OnClickListener l){d.other=l;return this;}
  public Builder setNegativeButton(CharSequence t,OnClickListener l){d.cancel=l;return this;} public Builder setOnCancelListener(OnCancelListener l){d.back=l;return this;}
  public AlertDialog show(){d.open=true;top=d;return d;}}}''',
'org/overmesh/android/AppLanguage.java': 'package org.overmesh.android; final class AppLanguage {static String text(android.content.Context c,String s){return s;}}',
'org/overmesh/android/Main.java': '''package org.overmesh.android; import android.app.*; import android.os.Handler; import java.util.*;
public class Main {
 static void check(boolean ok,String what){if(!ok)throw new AssertionError(what+"; window: "+(AlertDialog.top==null?"none":AlertDialog.top.title+" / "+AlertDialog.top.text));}
 static class R implements RadioCopyUi.Radio {String id,busy="";boolean live=true;int sent;R(String id){this.id=id;}
  public Object token(){return this;}public String id(){return id;}public String name(){return "Radio "+id;}public boolean mc(){return false;}public boolean valid(){return live;}
  public void check(){if(!live)throw new IllegalArgumentException("gone");if(!busy.isEmpty())throw new IllegalArgumentException(busy);}public void send(byte[] b){sent++;}public void disconnect(){live=false;}public int nodes(){return 10;}}
 static List<R> radios=new ArrayList<>();static String denied="";static boolean visible=true;static List<String> notices=new ArrayList<>();static List<Integer> progress=new ArrayList<>();
 static RadioCopyUi ui(){AlertDialog.top=null;Handler.waiting.clear();return new RadioCopyUi(new Activity(),new RadioCopyUi.Host(){public List<RadioCopyUi.Radio> radios(){return new ArrayList<>(radios);}
  public void checkAccess(){if(!denied.isEmpty())throw new IllegalArgumentException(denied);}public void imported(String r,Collection<String> ids){}
  public boolean visible(){return visible;}public void notice(String t,String m){notices.add(t+": "+m);}public void progress(int p){progress.add(p);}},new java.io.File("none"));}
 static void pick(String t){AlertDialog d=AlertDialog.top;for(int i=0;i<d.items.length;i++)if((""+d.items[i]).contains(t)){AlertDialog.top=null;d.item.onClick(d,i);return;}throw new AssertionError("No "+t);}
 static boolean showing(String title){return AlertDialog.top!=null&&AlertDialog.top.title.equals(title);}
 public static void main(String[] a){
  // Nothing connected: the window waits, then asks by itself.
  ui().open(false);pick("connected radio");check(showing("Waiting for a radio")&&AlertDialog.top.text.contains("Loading must finish first"),"Waits for any radio");
  Handler.tick();check(showing("Waiting for a radio"),"Still waiting");
  R r=new R("!00000001");radios.add(r);Handler.tick();check(showing("Copy FROM which radio? (source)"),"Goes on when a radio is ready");
  // A busy radio: the reason is named and kept up to date, and reading starts by itself.
  r.busy="A message is still being sent.";pick("!00000001");check(showing("Waiting for the radio")&&AlertDialog.top.text.contains("!00000001")&&AlertDialog.top.text.contains(r.busy)&&r.sent==0,"Names radio and reason");
  r.busy="A traceroute is still waiting for its reply.";Handler.tick();check(AlertDialog.top.text.contains(r.busy),"The reason follows");
  r.busy="";AlertDialog window=AlertDialog.top;Handler.tick();check(!window.open&&showing("Reading radio\\u2026"),"Reads when the radio is free");
  // Cancel, and the phone's Back, end the wait for good.
  for(boolean back:new boolean[]{false,true}){
   radios.clear();r=new R("!00000001");r.busy="A message is still being sent.";radios.add(r);ui().open(false);pick("connected radio");pick("!00000001");
   window=AlertDialog.top;AlertDialog.top=null;if(back)window.back.onCancel(window);else window.cancel.onClick(window,0);
   r.busy="";Handler.tick();check(AlertDialog.top==null&&Handler.waiting.isEmpty()&&r.sent==0,"Cancelled, nothing read or sent");
  }
  // The radio reconnects during the wait: the new connection is used.
  radios.clear();r=new R("!00000001");r.busy="A message is still being sent.";radios.add(r);ui().open(false);pick("connected radio");pick("!00000001");
  r.live=false;radios.clear();Handler.tick();check(showing("Waiting for the radio"),"Waits for it to come back");
  R again=new R("!00000001");radios.add(new R("!00000002"));radios.add(again);Handler.tick();check(showing("Reading radio\\u2026")&&r.sent==0,"Goes on with the new connection");
  // Not allowed at all: said at once, no waiting.
  radios.clear();r=new R("!00000001");r.busy="x";radios.add(r);ui().open(false);pick("connected radio");denied="Radio settings are unavailable in member mode.";pick("!00000001");
  check(showing("Radio copy")&&AlertDialog.top.text.contains("member mode")&&Handler.waiting.isEmpty(),"Refusal is not a wait");
  // Only favorites: just the source's favorites, all ticked. Older backups say that they cannot tell.
  denied="";RadioCopyUi ui=ui();List<Set<String>> chosen=new ArrayList<>();
  for(boolean old:new boolean[]{false,true}){
   RadioCopyData source=new RadioCopyData(),destination=new RadioCopyData();source.id="!00000001";destination.id="!00000002";
   for(int i=3;i<9;i++){String id="!0000000"+i;source.contacts.put(id,new byte[0]);source.retained.put(id,old?new byte[0]:new byte[]{(byte)(i%3==0?3:0),(byte)i,0,0,0});}
   destination.contacts.put("!00000003",new byte[0]);
   ui.chooseContacts(source,destination,chosen::add);AlertDialog ask=AlertDialog.top;
   check(showing("Which nodes / contacts?")&&ask.text.contains("destination: 5")&&ask.text.contains(old?"older app version":"among them: 1")&&(ask.yes==null)==old,"Counts, and the choice only when known");
   if(!old){ask.yes.onClick(ask,0);AlertDialog list=AlertDialog.top;check(list.items.length==1&&(""+list.items[0]).contains("!00000006")&&list.ticked[0],"Only the favorite, ticked");list.yes.onClick(list,0);check(chosen.size()==1&&chosen.get(0).equals(Set.of("!00000006")),"Only the favorite is copied");}
   ask.other.onClick(ask,0);check(AlertDialog.top.items.length==5&&!AlertDialog.top.ticked[0],"All nodes");
  }
  // In the background: closing the window keeps the work going, Copy Radio shows it again, and its end is announced when the app is away.
  for(boolean back:new boolean[]{false,true}){
   radios.clear();r=new R("!00000001");radios.add(r);progress.clear();notices.clear();visible=true;ui=ui();ui.open(false);pick("connected radio");pick("!00000001");
   check(showing("Reading radio\\u2026")&&ui.busy(r)&&ui.percent()==0&&android.widget.ProgressBar.shown==0,"The window shows how far it is");
   window=AlertDialog.top;AlertDialog.top=null;if(back)window.back.onCancel(window);else window.yes.onClick(window,0);
   Handler.tick();check(AlertDialog.top==null&&ui.busy(r)&&!Handler.waiting.isEmpty(),"Goes on without the window");
   ui.open(true);check(showing("Reading radio\\u2026"),"Copy Radio shows the running work");window=AlertDialog.top;AlertDialog.top=null;window.yes.onClick(window,0);
   visible=back;r.live=false;Handler.tick();check(showing("Radio read failed")&&!ui.isBusy()&&ui.percent()==-1,"The result opens by itself");
   check(notices.size()==(back?0:1)&&progress.equals(List.of(0,-1)),"Announced only when the app is away: "+notices+progress);
  }
  System.out.println("Copy Radio offers only favorites, waits with the reason shown, goes on by itself, can be cancelled, and works in the background");
 }}''',
}
shutil.rmtree(OUT, ignore_errors=True)
files = []
for name, text in sources.items():
    file = OUT / 'src' / name
    file.parent.mkdir(parents=True, exist_ok=True)
    file.write_text(text, encoding='utf-8')
    files.append(str(file))
app = OUT / 'app' / 'org' / 'overmesh' / 'android'
app.mkdir(parents=True)
for file in (ROOT / 'src' / 'main' / 'java').glob('*.java'):
    if file.name not in ('AppLanguage.java', 'MainActivity.java'):
        shutil.copy(file, app / file.name)
# The jars the Java tests use (tests/run-all.cjs downloads them); the stand-ins above come first.
jars = list((ROOT / 'build' / 'test-deps').glob('*.jar'))
classes = OUT / 'classes'
subprocess.run([tool('javac'), '-nowarn', '-encoding', 'UTF-8', '-d', str(classes), '-cp', os.pathsep.join(map(str, jars)),
                '-sourcepath', str(OUT / 'app'), *files, str(app / 'RadioProtocol.java'), str(app / 'RadioCopyUi.java')], check=True)
subprocess.run([tool('java'), '-cp', os.pathsep.join(map(str, [classes, *jars])), 'org.overmesh.android.Main'], check=True)
