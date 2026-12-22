package org.overmesh.android;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Public contact interchange only. Never accepts settings, private keys or trust flags. */
final class NodeContact {
    final boolean mc;
    final String id,name,link;
    final byte[] contact;
    private NodeContact(boolean mc,String id,String name,String link,byte[] contact){this.mc=mc;this.id=id;this.name=name;this.link=link;this.contact=contact;}
    /** The ID the app uses for this node: MeshCore nodes go by the first 6 bytes of their public key. */
    String nodeId(){return mc?id.substring(0,12):id;}
    private byte[] key(){return mc?Arrays.copyOfRange(contact,1,33):RadioCopyData.bytes(RadioCopyData.bytes(contact,2),8);}
    boolean hasKey(){return key().length==32;}
    boolean sameKey(NodeContact other){return Arrays.equals(key(),other.key());}
    static NodeContact mt(byte[] shared){
        if(shared==null||shared.length>1024)throw invalid();
        long num=RadioCopyData.number(shared,1);
        if(num<=0||num>=0xffffffffL)throw invalid();
        byte[] raw=RadioCopyData.bytes(shared,2);
        String id=String.format(Locale.ROOT,"!%08x",num),reported=RadioCopyData.text(raw,1);
        if(!reported.isEmpty()&&!reported.equalsIgnoreCase(id))throw invalid();
        String name=RadioCopyData.text(raw,2),shortName=RadioCopyData.text(raw,3);
        validName(name,40);validName(shortName,5);
        if(name.isEmpty()&&shortName.isEmpty())throw new IllegalArgumentException("This node has no public contact details yet.");
        byte[] key=RadioCopyData.bytes(raw,8);if(key.length!=0&&key.length!=32)throw invalid();
        // Strip MAC addresses, unknown fields, ignore and manually-verified flags.
        byte[] user=RadioCopyData.pick(raw,2,3,5,6,7,8,9);
        user=ConnectivityAdmin.replace(user,Collections.singletonMap(1,new ProtoWire.Writer().bytes(1,id.getBytes(StandardCharsets.UTF_8)).build()));
        byte[] contact=new ProtoWire.Writer().varint(1,num).bytes(2,user).build();
        return new NodeContact(false,id,name.isEmpty()?shortName:name,"https://meshtastic.org/v/#"+Base64.getUrlEncoder().withoutPadding().encodeToString(contact),contact);
    }
    static NodeContact mc(byte[] key,int type,String name){
        if(key==null||key.length!=32||type<1||type>4)throw invalid();
        boolean nonzero=false;for(byte b:key)nonzero|=b!=0;if(!nonzero)throw invalid();
        validName(name,32);if(name.isEmpty())throw invalid();
        String id=RadioCopyData.hex(key,0,32);
        byte[] contact=new byte[136];contact[0]=9;System.arraycopy(key,0,contact,1,32);contact[33]=(byte)type;contact[35]=(byte)255;
        byte[] text=name.getBytes(StandardCharsets.UTF_8);System.arraycopy(text,0,contact,100,text.length);
        return new NodeContact(true,id,name,"meshcore://contact/add?name="+encode(name)+"&public_key="+id+"&type="+type,contact);
    }
    static NodeContact parse(String input){
        if(input==null||input.length()>4096)throw invalid();
        try{
            URI u=new URI(input.trim());
            if(u.getUserInfo()!=null||u.getPort()!=-1)throw invalid();
            if("https".equalsIgnoreCase(u.getScheme())&&"meshtastic.org".equalsIgnoreCase(u.getHost())&&"/v/".equalsIgnoreCase(u.getPath())&&u.getRawQuery()==null){
                String payload=u.getRawFragment();if(payload==null||!payload.matches("[A-Za-z0-9_=-]+")||payload.length()>1400)throw invalid();
                return mt(Base64.getUrlDecoder().decode(payload));
            }
            if("meshcore".equalsIgnoreCase(u.getScheme())&&"contact".equalsIgnoreCase(u.getHost())&&"/add".equals(u.getPath())&&u.getRawFragment()==null){
                Map<String,String> p=new HashMap<>();if(u.getRawQuery()==null)throw invalid();
                for(String part:u.getRawQuery().split("&",-1)){String[] pair=part.split("=",2);if(pair.length!=2||p.put(decode(pair[0]),decode(pair[1]))!=null)throw invalid();}
                if(!p.keySet().equals(new HashSet<>(Arrays.asList("name","public_key","type"))))throw invalid();
                return mc(unhex(p.get("public_key"),32),Integer.parseInt(p.get("type")),p.get("name"));
            }
            // Legacy exported MeshCore advert links: extract public contact data only.
            // No signature/trust assertion, location, heard time or route is imported.
            if(input.trim().matches("(?i)meshcore://[0-9a-f]{204,510}"))return advert(unhex(input.trim().substring(11),-1));
        }catch(Exception e){if(e instanceof IllegalArgumentException)throw (IllegalArgumentException)e;}
        throw invalid();
    }
    private static NodeContact advert(byte[] p){
        int header=p[0]&255;if((header>>>6)!=0||((header>>>2)&15)!=4)throw invalid();
        int route=header&3,offset=(route==0||route==3)?5:1;
        if(offset>=p.length)throw invalid();int path=p[offset++]&255,width=(path>>>6)+1,count=path&63;
        if(width==4||width*count>64)throw invalid();offset+=width*count;
        if(offset+101>p.length)throw invalid();byte[] key=Arrays.copyOfRange(p,offset,offset+32);
        int flags=p[offset+100]&255,start=offset+101+((flags&0x10)!=0?8:0)+((flags&0x20)!=0?2:0)+((flags&0x40)!=0?2:0);
        if(start>p.length||(flags&0x80)==0)throw invalid();
        return mc(key,flags&15,new String(p,start,p.length-start,StandardCharsets.UTF_8));
    }
    static byte[] unhex(String text,int length){
        if(text==null||text.length()%2!=0||!text.matches("[0-9a-fA-F]+")||(length>=0&&text.length()!=length*2))throw invalid();
        byte[] b=new byte[text.length()/2];for(int i=0;i<b.length;i++)b[i]=(byte)Integer.parseInt(text.substring(i*2,i*2+2),16);return b;
    }
    private static String encode(String s){try{return URLEncoder.encode(s,"UTF-8");}catch(Exception e){throw invalid();}}
    private static String decode(String s){try{return URLDecoder.decode(s,"UTF-8");}catch(Exception e){throw invalid();}}
    private static void validName(String s,int max){if(s==null||s.getBytes(StandardCharsets.UTF_8).length>max||s.codePoints().anyMatch(Character::isISOControl))throw invalid();}
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("Invalid or unsupported contact link. Use a Meshtastic or MeshCore contact QR code or link, not a channel link.");}
    RadioCopyData snapshot(){RadioCopyData s=new RadioCopyData();s.mc=mc;s.name=name;s.contacts.put(id,contact.clone());return s;}
}
