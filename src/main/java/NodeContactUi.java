package org.overmesh.android;

import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.text.InputFilter;
import android.widget.*;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.integration.android.IntentIntegrator;
import com.google.zxing.integration.android.IntentResult;
import com.journeyapps.barcodescanner.BarcodeEncoder;
import java.util.*;
import java.util.function.Consumer;

/** Local QR and link sharing. Public contact data never goes to an online QR service. */
final class NodeContactUi {
    static final int SCAN_REQUEST=530;
    private final Activity activity;private final Consumer<NodeContact> importer;
    Consumer<AlertDialog> onDialog; // Native UI instrumentation observer.
    NodeContactUi(Activity activity,Consumer<NodeContact> importer){this.activity=activity;this.importer=importer;}
    private String tr(String s){return AppLanguage.text(activity,s);}
    private AlertDialog.Builder dialog(String title){return new AlertDialog.Builder(activity){@Override public AlertDialog show(){AlertDialog d=super.show();if(onDialog!=null)onDialog.accept(d);return d;}}.setTitle(tr(title));}
    private void error(String text){dialog("Contact").setMessage(tr(text)).setPositiveButton(tr("OK"),null).show();}
    void openImport(){
        dialog("Import node").setItems(new String[]{tr("Scan contact QR code"),tr("Paste contact link")},(d,n)->{
            if(n==0){new IntentIntegrator(activity).setCaptureActivity(ContactScanActivity.class).setRequestCode(SCAN_REQUEST)
                .setDesiredBarcodeFormats(IntentIntegrator.QR_CODE).setPrompt(tr("Scan a Meshtastic or MeshCore contact QR code"))
                .setBeepEnabled(false).setBarcodeImageEnabled(false).setOrientationLocked(false).initiateScan();}
            else paste();
        }).setNegativeButton(tr("Cancel"),null).show();
    }
    private void paste(){
        EditText text=new EditText(activity);text.setHint(tr("Contact link"));text.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);
        text.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4096)});text.setMinLines(2);text.setMaxLines(5);
        LinearLayout content=new LinearLayout(activity);content.setPadding(24,12,24,12);content.addView(text,new LinearLayout.LayoutParams(-1,-2));
        AlertDialog d=dialog("Paste contact link").setView(content).setPositiveButton(tr("Next"),null).setNegativeButton(tr("Cancel"),null).create();
        d.setOnShowListener(v->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(w->{try{NodeContact contact=NodeContact.parse(text.getText().toString());d.dismiss();importer.accept(contact);}catch(Exception e){text.setError(tr(e.getMessage()));}}));d.show();if(onDialog!=null)onDialog.accept(d);
    }
    void importLink(String link){try{importer.accept(NodeContact.parse(link));}catch(Exception e){error(e.getMessage());}}
    boolean result(int request,int result,Intent data){
        if(request!=SCAN_REQUEST)return false;
        IntentResult scan=IntentIntegrator.parseActivityResult(result,data);
        if(scan!=null&&scan.getContents()!=null)importLink(scan.getContents());return true;
    }
    void share(NodeContact contact,Runnable zeroHop){
        List<String> options=new ArrayList<>(Arrays.asList(tr("Show QR code"),tr("Copy contact link"),tr("Share contact link")));
        if(contact.mc)options.add(tr("Share over radio — zero-hop"));
        dialog("Share contact").setItems(options.toArray(new String[0]),(d,n)->{
            if(n==0)qr(contact);else if(n==1)copy(contact);else if(n==2)send(contact);
            else dialog("Share over radio — zero-hop").setMessage(contact.name+"\n\n"+tr("Broadcasts this contact's stored signed advert to nearby radios. A received advert is required; imported contacts may not have one. The advert may include its published position."))
                .setPositiveButton(tr("Share"),(x,y)->zeroHop.run()).setNegativeButton(tr("Cancel"),null).show();
        }).setNegativeButton(tr("Cancel"),null).show();
    }
    private void copy(NodeContact c){((ClipboardManager)activity.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText(tr("Contact link"),c.link));Toast.makeText(activity,tr("Contact link copied"),Toast.LENGTH_SHORT).show();}
    private void send(NodeContact c){try{activity.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,c.link),tr("Share contact link")));}catch(ActivityNotFoundException e){error("No sharing app is available. Use Copy contact link.");}}
    private void qr(NodeContact c){try{
        Map<EncodeHintType,Object> hints=new EnumMap<>(EncodeHintType.class);hints.put(EncodeHintType.MARGIN,4);
        Bitmap bitmap=new BarcodeEncoder().encodeBitmap(c.link,BarcodeFormat.QR_CODE,768,768,hints);
        LinearLayout content=new LinearLayout(activity);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(24,16,24,16);
        TextView name=new TextView(activity);name.setText(c.name+"\n"+(c.mc?"MeshCore":"Meshtastic")+" · "+c.id);name.setTextIsSelectable(true);content.addView(name);
        ImageView image=new ImageView(activity);image.setImageBitmap(bitmap);image.setAdjustViewBounds(true);image.setContentDescription(tr("Contact QR code"));content.addView(image,new LinearLayout.LayoutParams(-1,-2));
        TextView help=new TextView(activity);help.setText(tr("Public contact details only. Scanning does not verify the public key or radio reachability."));content.addView(help);
        ScrollView scroll=new ScrollView(activity);scroll.addView(content);
        dialog("Share contact").setView(scroll).setPositiveButton(tr("Share link"),(d,n)->send(c)).setNeutralButton(tr("Copy link"),(d,n)->copy(c)).setNegativeButton(tr("Close"),null).show();
    }catch(Exception e){error("Could not create the QR code. Use Copy contact link.");}}
}
