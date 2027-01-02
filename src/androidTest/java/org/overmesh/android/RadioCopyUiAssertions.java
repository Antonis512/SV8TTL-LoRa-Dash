package org.overmesh.android;

import android.app.*;
import android.content.Intent;
import android.os.*;
import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import java.io.File;
import java.util.*;

/** Fake radios exercise real native dialogs and storage; never connects to physical hardware. */
final class RadioCopyUiAssertions {
    private static Instrumentation instrumentation;
    private static RadioCopyUi ui;
    private static final Handler main=new Handler(Looper.getMainLooper());
    private static void check(boolean value,String why){if(!value)throw new AssertionError(why);}
    static final class Radio implements RadioCopyUi.Radio {
        final int key;boolean connected=true;final byte[] self=new byte[58],info=new byte[82];
        final Map<Integer,byte[]> channels=new TreeMap<>();final Map<String,byte[]> contacts=new TreeMap<>();
        Radio(int key){this.key=key;info[0]=13;info[1]=10;info[2]=10;info[3]=2;System.arraycopy("TestBoard".getBytes(),0,info,20,9);System.arraycopy("1.18".getBytes(),0,info,60,4);self[0]=5;self[2]=10;self[3]=22;Arrays.fill(self,4,36,(byte)key);little(self,48,868000);little(self,52,125000);self[56]=9;self[57]=5;
            for(int i=0;i<2;i++){byte[] c=RadioCopyData.emptyMcChannel(i);c[2]=(byte)(key==1?'A':'B');channels.put(i,c);}
            byte[] c=new byte[136];c[0]=3;Arrays.fill(c,1,33,(byte)(key+5));c[33]=1;c[35]=(byte)255;System.arraycopy("Contact".getBytes(),0,c,100,7);contacts.put(RadioCopyData.hex(c,1,32),c);
        }
        public Object token(){return this;}public String id(){return RadioCopyData.hex(self,4,32);}public String name(){return key==1?"Test source":"Test destination";}public boolean mc(){return true;}public boolean valid(){return connected;}public void check(){if(!connected)throw new IllegalArgumentException("Disconnected");}public void disconnect(){connected=false;}
        private void reply(byte[] packet){main.post(()->ui.receive(this,packet));}
        public void send(byte[] cmd){switch(cmd[0]&255){
            case 22:reply(info);break;case 1:reply(self);break;case 31:reply(channels.get(cmd[1]&255));break;
            case 4:reply(new byte[]{2});for(byte[] c:contacts.values()){byte[] copy=c.clone();copy[0]=3;reply(copy);}reply(new byte[]{4});break;
            case 32:byte[] ch=cmd.clone();ch[0]=18;channels.put(ch[1]&255,ch);reply(new byte[]{0});break;
            case 9:contacts.put(RadioCopyData.hex(cmd,1,32),cmd.clone());reply(new byte[]{0});break;
            default:throw new AssertionError("Unexpected test write "+cmd[0]);
        }}
    }
    static void little(byte[] b,int at,long v){for(int i=0;i<4;i++)b[at+i]=(byte)(v>>>(8*i));}
    private static volatile AlertDialog visible;
    private static <T extends android.view.View> T viewOf(android.view.View view,Class<T> type){
        if(type.isInstance(view)&&(!(view instanceof android.widget.ImageView)||((android.widget.ImageView)view).getDrawable() instanceof android.graphics.drawable.BitmapDrawable))return type.cast(view);
        if(view instanceof android.view.ViewGroup){android.view.ViewGroup g=(android.view.ViewGroup)view;for(int i=0;i<g.getChildCount();i++){T result=viewOf(g.getChildAt(i),type);if(result!=null)return result;}}return null;
    }
    private static boolean contains(android.view.View view,String text){
        if(view instanceof android.widget.TextView&&((android.widget.TextView)view).getText().toString().toLowerCase(Locale.ROOT).contains(text.toLowerCase(Locale.ROOT)))return true;
        if(view instanceof android.view.ViewGroup){android.view.ViewGroup group=(android.view.ViewGroup)view;for(int i=0;i<group.getChildCount();i++)if(contains(group.getChildAt(i),text))return true;}
        return false;
    }
    private static void find(String text)throws Exception{
        long until=SystemClock.uptimeMillis()+20000;
        while(SystemClock.uptimeMillis()<until){boolean[] found={false};instrumentation.runOnMainSync(()->{if(visible!=null&&visible.isShowing())found[0]=contains(visible.getWindow().getDecorView(),text);});if(found[0])return;Thread.sleep(100);}
        throw new AssertionError("Missing UI text: "+text);
    }
    private static void click(String text)throws Exception{
        long until=SystemClock.uptimeMillis()+20000;
        while(SystemClock.uptimeMillis()<until){boolean[] clicked={false};instrumentation.runOnMainSync(()->{
            AlertDialog d=visible;if(d==null||!d.isShowing())return;
            for(int which:new int[]{AlertDialog.BUTTON_POSITIVE,AlertDialog.BUTTON_NEGATIVE,AlertDialog.BUTTON_NEUTRAL}){
                android.widget.Button b=d.getButton(which);if(b!=null&&b.getVisibility()==android.view.View.VISIBLE&&b.getText().toString().equalsIgnoreCase(text)){clicked[0]=b.performClick();return;}
            }
            android.widget.ListView list=d.getListView();if(list!=null)for(int i=0;i<list.getAdapter().getCount();i++)if(list.getAdapter().getItem(i).toString().contains(text)){
                list.setSelection(i);clicked[0]=list.performItemClick(list.getAdapter().getView(i,null,list),i,list.getAdapter().getItemId(i));return;
            }
        });if(clicked[0]){instrumentation.waitForIdleSync();Thread.sleep(200);return;}Thread.sleep(100);}
        throw new AssertionError("Could not click: "+text);
    }
    static void run(Instrumentation test)throws Exception{
        instrumentation=test;
        android.content.SharedPreferences prefs=test.getTargetContext().getSharedPreferences("MainActivity",0);
        String previousLanguage=prefs.getString("app_language",null);prefs.edit().putString("app_language","en").commit();
        Intent launch=new Intent(test.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);Activity activity=test.startActivitySync(launch);test.waitForIdleSync();Thread.sleep(1500);
        Radio source=new Radio(1),destination=new Radio(2);File folder=new File(activity.getCacheDir(),"copy-ui-test-"+System.nanoTime());
        Set<String> imported=new HashSet<>();
        test.runOnMainSync(()->{ui=new RadioCopyUi(activity,new RadioCopyUi.Host(){public List<RadioCopyUi.Radio> radios(){return Arrays.asList(source,destination);}public void checkAccess(){}public void imported(String radio,Collection<String> ids){imported.addAll(ids);}},folder);ui.onDialog=d->visible=d;ui.open(false);});
        try{
            click("Copy from a connected radio");find("Copy FROM which radio?");click("Test source");find("Copy TO which radio?");click("Test destination");
            click("Channels");click("Include missing nodes / contacts");click("Next");click("Select all");click("Next");
            find("Device identity and identity keys will remain unchanged");
            // Android's dialog layout must place the action above the bottom system navigation inset.
            test.runOnMainSync(()->{android.view.View decor=visible.getWindow().getDecorView();int[] xy=new int[2];decor.getLocationOnScreen(xy);android.util.DisplayMetrics metrics=new android.util.DisplayMetrics();activity.getWindowManager().getDefaultDisplay().getRealMetrics(metrics);check(xy[1]>0&&xy[1]+decor.getHeight()<metrics.heightPixels,"Dialog inside status and navigation bars");});
            click("Copy");find("Settings and selected contacts were read back");
            check(!destination.connected,"Verified copy reconnects to refresh caches");check(destination.channels.get(0)[2]=='A',"Channel overwrite reached destination");check(destination.contacts.size()==2,"Existing contact preserved and missing contact added");check(imported.size()==1,"Imported provenance recorded");check(destination.self[4]==2,"Destination identity retained");
            File[] files=folder.listFiles((d,n)->n.endsWith(".rcp"));check(files!=null&&files.length==2,"Source and destination backups retained, pending verification cleared");
            click("OK");
            // Contact import has its own confirmation, duplicate and family checks.
            byte[] publicKey=new byte[32];Arrays.fill(publicKey,(byte)10);NodeContact contact=NodeContact.mc(publicKey,2,"Imported repeater");
            test.runOnMainSync(()->{destination.connected=true;ui.importContact(contact);});click("Test destination");find("Adds public contact details only");click("Cancel");
            check(destination.contacts.size()==2,"Cancel import leaves radio unchanged");
            test.runOnMainSync(()->ui.importContact(contact));click("Test destination");click("Add to radio");find("Settings and selected contacts were read back");click("OK");
            check(destination.contacts.size()==3&&destination.channels.get(0)[2]=='A'&&destination.self[4]==2,"Import adds one contact, preserves channels and identity");
            test.runOnMainSync(()->{destination.connected=true;ui.importContact(contact);});click("Test destination");find("already exists");click("OK");
            check(destination.contacts.size()==3,"Duplicate import does not write");
            NodeContact mt=NodeContact.mt(new ProtoWire.Writer().varint(1,123).bytes(2,new ProtoWire.Writer().bytes(2,"MT contact".getBytes()).build()).build());
            test.runOnMainSync(()->ui.importContact(mt));find("Connect a Meshtastic radio first");click("OK");
            NodeContact[] pasted={null};NodeContactUi contactUi=new NodeContactUi(activity,c->pasted[0]=c);
            test.runOnMainSync(()->{contactUi.onDialog=d->visible=d;contactUi.share(contact,()->{});});click("Show QR code");
            test.runOnMainSync(()->{
                android.widget.ImageView image=viewOf(visible.getWindow().getDecorView(),android.widget.ImageView.class);check(image!=null,"Contact QR image shown");
                android.graphics.Bitmap bitmap=((android.graphics.drawable.BitmapDrawable)image.getDrawable()).getBitmap();int[] pixels=new int[bitmap.getWidth()*bitmap.getHeight()];bitmap.getPixels(pixels,0,bitmap.getWidth(),0,0,bitmap.getWidth(),bitmap.getHeight());
                try{com.google.zxing.BinaryBitmap binary=new com.google.zxing.BinaryBitmap(new com.google.zxing.common.HybridBinarizer(new com.google.zxing.RGBLuminanceSource(bitmap.getWidth(),bitmap.getHeight(),pixels)));check(new com.google.zxing.qrcode.QRCodeReader().decode(binary).getText().equals(contact.link),"Rendered QR decodes to interoperable contact link");}catch(Exception e){throw new AssertionError(e);}
                int[] xy=new int[2];visible.getWindow().getDecorView().getLocationOnScreen(xy);android.util.DisplayMetrics metrics=new android.util.DisplayMetrics();activity.getWindowManager().getDefaultDisplay().getRealMetrics(metrics);check(xy[1]>0&&xy[1]+visible.getWindow().getDecorView().getHeight()<metrics.heightPixels,"QR dialog respects navigation insets");
            });click("Copy link");
            test.runOnMainSync(()->{android.content.ClipboardManager clipboard=(android.content.ClipboardManager)activity.getSystemService(Activity.CLIPBOARD_SERVICE);check(clipboard.getPrimaryClip().getItemAt(0).getText().toString().equals(contact.link),"Clipboard contains importable link");contactUi.openImport();});click("Paste contact link");
            test.runOnMainSync(()->viewOf(visible.getWindow().getDecorView(),android.widget.EditText.class).setText("https://meshtastic.org/e/#bad"));click("Next");
            check(pasted[0]==null,"Channel link rejected before destination selection");
            test.runOnMainSync(()->viewOf(visible.getWindow().getDecorView(),android.widget.EditText.class).setText(contact.link));click("Next");check(pasted[0]!=null&&pasted[0].id.equals(contact.id),"Valid pasted contact parsed");
            Intent scan=new Intent(activity,ContactScanActivity.class).setAction("com.google.zxing.client.android.SCAN").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("SCAN_FORMATS","QR_CODE").putExtra("BEEP_ENABLED",false).putExtra("ORIENTATION_LOCKED",false);
            Activity scanner=test.startActivitySync(scan);test.waitForIdleSync();Thread.sleep(1500);
            test.runOnMainSync(()->{android.view.View content=scanner.findViewById(android.R.id.content);check(content.getPaddingTop()>0&&content.getPaddingBottom()>0,"Scanner content respects status/navigation insets");scanner.finish();});
        }finally{test.runOnMainSync(activity::finish);if(previousLanguage==null)prefs.edit().remove("app_language").commit();else prefs.edit().putString("app_language",previousLanguage).commit();}
    }
}
