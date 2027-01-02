package org.overmesh.android;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Portable, bounded snapshots. Only allowlisted configuration fields can become writes. */
final class RadioCopyData {
    static final String CHANNELS="Channels", LORA="LoRa settings", BEHAVIOUR="Device behaviour",
            POSITION="Position settings", NETWORK="Wi-Fi credentials", MQTT="MQTT settings", FIXED="Fixed coordinates";
    static final String NO_ROOM="Not enough room on this radio for the selected nodes. Nothing was sent. Select fewer, or remove some favorites on that radio first.";
    boolean mc;
    String id="", name="", firmware="", model="";
    int capacity, maxPower, protocol;
    long saved=System.currentTimeMillis();
    final Map<String,byte[]> values=new LinkedHashMap<>();
    final Map<String,byte[]> retained=new LinkedHashMap<>();
    final Map<String,byte[]> contacts=new LinkedHashMap<>();
    final List<String> unavailable=new ArrayList<>();
    // retained also marks each node as read from its radio: flags, then when it was last heard (seconds, little endian).
    private static final int FAVORITE=1,KEPT=2,UNSTAR=4;
    private static byte[] mark(int flags,long heard){byte[] m=new byte[5];m[0]=(byte)flags;for(int i=0;i<4;i++)m[i+1]=(byte)(heard>>>(8*i));return m;}
    static byte[] mtMark(byte[] node){
        boolean favorite=number(node,10)!=0;
        return mark(favorite?FAVORITE|KEPT:number(node,11)!=0||number(node,12)!=0?KEPT:0,number(node,5));
    }
    static byte[] mcMark(byte[] packet){long heard=0;for(int i=0;i<4;i++)heard|=(packet[132+i]&255L)<<(8*i);return mark(packet[34]&FAVORITE,heard);}
    private int flags(String key){byte[] m=retained.get(key);return m!=null&&m.length==5?m[0]:0;}
    /** Backups saved before 0.11.14 do not say which nodes were favorites. */
    boolean knowsFavorites(Collection<String> ids){for(String key:ids){byte[] m=retained.get(key);if(m!=null&&m.length==5)return true;}return false;}
    boolean favorite(String key){return (flags(key)&FAVORITE)!=0;}
    /** Favorite, ignored or verified: the Meshtastic firmware never drops these to make room. */
    private boolean kept(String key){return (flags(key)&KEPT)!=0;}
    /**
     * In a plan: copied nodes that are not favorites on the source. Meshtastic stars every node it is given, so these
     * lose the star, but only after all nodes are added: a full radio would otherwise drop them for the next one.
     */
    List<String> unstar(){List<String> ids=new ArrayList<>();for(String key:retained.keySet())if((flags(key)&UNSTAR)!=0)ids.add(key);return ids;}
    private long heard(String key){byte[] m=retained.get(key);long v=0;if(m!=null&&m.length==5)for(int i=0;i<4;i++)v|=(m[i+1]&255L)<<(8*i);return v;}
    /** Favorites first, then the most recently heard. Backups made before these marks keep their order. */
    List<String> ranked(Collection<String> ids){
        List<String> result=new ArrayList<>(ids);
        result.sort(Comparator.comparing((String key)->!favorite(key)).thenComparing(key->-heard(key)));return result;
    }
    private int modelNumber(){try{return Integer.parseInt(model);}catch(NumberFormatException unknown){return 0;}}
    /** How many more contacts this radio can take without giving up any of its favorites. */
    int room(){
        if(mc)return Math.max(0,capacity-contacts.size());
        int kept=0;for(String key:retained.keySet())if(!key.equals(id)&&kept(key))kept++;
        return NodeRoom.free(modelNumber(),firmware,retained.size(),kept);
    }
    /** How many older nodes that are not favorites a Meshtastic radio may drop to take this many new ones. */
    int replaced(int added){return mc?0:Math.max(0,retained.size()+added-NodeRoom.limit(modelNumber(),firmware,retained.size()));}
    static byte[] bytes(byte[] value,int field){byte[] b=ConnectivityAdmin.bytes(value,field);return b==null?new byte[0]:b;}
    static long number(byte[] value,int field){return ConnectivityAdmin.number(value,field);}
    static String text(byte[] value,int field){return new String(bytes(value,field),StandardCharsets.UTF_8);}
    static String hex(byte[] value,int start,int length){StringBuilder s=new StringBuilder();for(int i=start;i<start+length;i++)s.append(String.format(Locale.ROOT,"%02x",value[i]&255));return s.toString();}
    static byte[] pick(byte[] value,int... allowed){
        Set<Integer> fields=new HashSet<>();for(int f:allowed)fields.add(f);
        ByteArrayOutputStream out=new ByteArrayOutputStream();ProtoWire.Reader r=new ProtoWire.Reader(value);int start=0;
        while(r.next()){int field=r.field;r.skip();int end=r.position();if(fields.contains(field))out.write(value,start,end-start);start=end;}
        return out.toByteArray();
    }
    static int[] fields(String key){
        switch(key){
            case "c0":return new int[]{1,6,7,10,11,12}; // No managed mode, pins or device name.
            case "c1":return new int[]{1,2,4,5,6,7,10,11,13}; // Preserve fixed-position mode and hardware pins.
            case "c2":return new int[]{1,2,4,6,7,8}; // Preserve ADC calibration and battery hardware.
            case "c3":return new int[]{1,3,4}; // Never clone static IP, Ethernet or device-local network data.
            case "c5":return new int[]{1,2,3,4,5,7,8,9,10,11,14,104,105}; // Preserve radio calibration/hardware.
            case "m0":return new int[]{1,2,3,4,5,6,7,8,9,10,11};
            default:throw new IllegalArgumentException("Unsupported settings category");
        }
    }
    static String category(String key){
        if(key.startsWith("ch"))return CHANNELS;
        if(key.equals("c5")||key.equals("lora"))return LORA;
        if(key.equals("c0")||key.equals("c2")||key.equals("behaviour"))return BEHAVIOUR;
        if(key.equals("c1"))return POSITION;
        if(key.equals("c3")||key.equals("wifi"))return NETWORK;
        if(key.equals("m0"))return MQTT;
        if(key.equals("fixed"))return FIXED;
        return "";
    }
    static byte[] merge(byte[] destination,byte[] source,int[] fields){
        Map<Integer,byte[]> changes=new HashMap<>();for(int field:fields)changes.put(field,pick(source,field));
        return ConnectivityAdmin.replace(destination,changes);
    }
    List<String> categories(RadioCopyData destination){
        List<String> result=new ArrayList<>();if(mc!=destination.mc)return result;
        for(String category:Arrays.asList(CHANNELS,LORA,BEHAVIOUR,POSITION,NETWORK,MQTT,FIXED)){
            boolean present=false,complete=true;
            for(String key:values.keySet())if(category(key).equals(category)){present=true;if(!destination.values.containsKey(key))complete=false;}
            // Hardware-dependent configuration requires matching reported hardware and firmware.
            if(!category.equals(CHANNELS)&&(!firmware.equals(destination.firmware)||firmware.isEmpty()||!model.equals(destination.model)||model.isEmpty()||model.equals("0")))complete=false;
            if(present&&complete)result.add(category);
        }
        return result;
    }
    RadioCopyData plan(RadioCopyData destination,Set<String> selected,Set<String> selectedContacts){
        if(mc!=destination.mc)throw new IllegalArgumentException("Choose radios of the same family.");
        if(!categories(destination).containsAll(selected))throw new IllegalArgumentException("Some selected settings are not compatible with this destination.");
        RadioCopyData plan=new RadioCopyData();plan.mc=mc;plan.id=destination.id;plan.name=destination.name;plan.firmware=destination.firmware;plan.model=destination.model;plan.protocol=destination.protocol;
        for(Map.Entry<String,byte[]> entry:values.entrySet())if(selected.contains(category(entry.getKey()))){
            String k=entry.getKey();byte[] value=entry.getValue().clone();
            if(k.startsWith("c")&&!k.startsWith("ch")||k.startsWith("m"))value=merge(destination.values.get(k),value,fields(k));
            if(k.equals("lora")&&value[10]>destination.maxPower)throw new IllegalArgumentException("Source transmit power exceeds destination capability.");
            plan.values.put(k,value);
        }
        if(selected.contains(CHANNELS))for(String k:destination.values.keySet())if(k.startsWith("ch")&&!plan.values.containsKey(k)){
            int slot=Integer.parseInt(k.substring(2));
            plan.values.put(k,mc?emptyMcChannel(slot):new ProtoWire.Writer().varint(1,slot).varint(3,0).build());
        }
        if(!mc&&selected.contains(FIXED)&&destination.values.containsKey("c1")){
            byte[] current=plan.values.containsKey("c1")?plan.values.get("c1"):destination.values.get("c1");
            plan.values.put("c1",merge(current,new ProtoWire.Writer().varint(3,1).build(),new int[]{3}));
            byte[] position=plan.values.remove("fixed");plan.values.put("fixed",position);
        }
        for(String key:selectedContacts){
            byte[] contact=contacts.get(key);if(contact==null)throw new IllegalArgumentException("Contact is no longer available.");
            if(!destination.contacts.containsKey(key)&&!destination.retained.containsKey(key)&&!key.equals(destination.id)&&!key.equals(id))plan.contacts.put(key,contact.clone());
        }
        if(!mc&&!plan.contacts.isEmpty()&&!MeshtasticProtocol.canAddContacts(destination.firmware))throw new IllegalArgumentException("This radio needs Meshtastic firmware 2.6.8 or newer.");
        if(plan.contacts.size()>destination.room())throw new IllegalArgumentException(NO_ROOM);
        plan.retained.putAll(destination.retained);if(mc)plan.retained.putAll(destination.contacts);
        // Older backups do not say which nodes were favorites; those keep the star.
        else for(String key:plan.contacts.keySet())if(retained.containsKey(key)&&retained.get(key).length==5&&!favorite(key))plan.retained.put(key,mark(UNSTAR,0));
        return plan;
    }
    static byte[] emptyMcChannel(int slot){byte[] b=new byte[50];b[0]=18;b[1]=(byte)slot;return b;}
    static byte[] mcContact(byte[] packet){
        if(packet.length<136)throw new IllegalArgumentException("Incomplete contact");
        byte[] value=Arrays.copyOf(packet,136);value[0]=9;value[34]=0;value[35]=(byte)255;
        Arrays.fill(value,36,100,(byte)0);Arrays.fill(value,132,136,(byte)0);return value;
    }
    static byte[] mtContact(byte[] node){
        long num=number(node,1);byte[] user=pick(bytes(node,2),1,2,3,5,6,7,8,9);
        if(num==0||num==0xffffffffL||user.length==0)return null;
        return new ProtoWire.Writer().varint(1,num).bytes(2,user).build();
    }
    String contactName(String key){byte[] b=contacts.get(key);return mc?cString(b,100,132):text(bytes(b,2),2);}
    static String cString(byte[] b,int start,int end){end=Math.min(end,b.length);int n=start;while(n<end&&b[n]!=0)n++;return new String(b,start,Math.max(0,n-start),StandardCharsets.UTF_8);}
    static Map<Integer,String> canonical(byte[] value){
        Map<Integer,String> m=new TreeMap<>();ProtoWire.Reader r=new ProtoWire.Reader(value);
        while(r.next()){String v;if(r.wire==0||r.wire==5){long n=r.number();if(n==0)continue;v=Long.toString(n);}else if(r.wire==2){byte[] b=r.bytes();if(b.length==0)continue;v=Base64.getEncoder().encodeToString(b);}else{r.skip();continue;}m.merge(r.field,v,(a,b)->a+","+b);}
        return m;
    }
    static boolean equal(boolean mc,String key,byte[] a,byte[] b){
        if(a==null||b==null)return false;
        if(key.startsWith("ch")&&!mc){return number(a,1)==number(b,1)&&number(a,3)==number(b,3)&&canonical(bytes(a,2)).equals(canonical(bytes(b,2)));}
        if(key.startsWith("c")&&!key.startsWith("ch")||key.startsWith("m"))return canonical(a).equals(canonical(b));
        if(key.equals("fixed")&&!mc)return canonical(a).equals(canonical(b));
        return Arrays.equals(a,b);
    }
    /** The part of this copy that a radio does not have yet, in the same order. */
    RadioCopyData remaining(RadioCopyData actual){
        RadioCopyData rest=new RadioCopyData();rest.mc=mc;rest.id=id;rest.name=name;rest.firmware=firmware;rest.model=model;rest.protocol=protocol;
        for(Map.Entry<String,byte[]> e:contacts.entrySet())if(!actual.contacts.containsKey(e.getKey())&&!actual.retained.containsKey(e.getKey()))rest.contacts.put(e.getKey(),e.getValue());
        for(String key:unstar())if(rest.contacts.containsKey(key)||actual.favorite(key))rest.retained.put(key,retained.get(key));
        return rest;
    }
    /** Meshtastic 2.8 keeps about 25 bytes of a long name, 12 Greek letters. */
    static boolean shortened(String want,String got){
        if(want.getBytes(StandardCharsets.UTF_8).length<=24)return false;
        String kept=got.replaceAll("[?\uFFFD]+$",""); // What the first 2.8 versions leave of a letter cut in the middle.
        return kept.getBytes(StandardCharsets.UTF_8).length>=20&&want.startsWith(kept);
    }
    /**
     * Why a contact of this plan is not accepted as copied; empty when it is. Its number and public key must match.
     * Its name, role and model do not count: the radio takes them from the node itself whenever it hears it.
     */
    String problem(String key,RadioCopyData actual){
        byte[] a=contacts.get(key),b=actual.contacts.get(key);
        if(b==null)return actual.retained.containsKey(key)?"The radio holds no details for it.":"Not on the radio.";
        if(mc)return Arrays.equals(Arrays.copyOfRange(a,1,33),Arrays.copyOfRange(b,1,33))?"":"Its public key differs.";
        byte[] want=bytes(bytes(a,2),8);
        return want.length==0||Arrays.equals(want,bytes(bytes(b,2),8))?"":"Its public key differs.";
    }
    /** Copied contacts that the radio shows under another name: theirs and the radio's. Shortened names are left out. */
    List<String> renamed(RadioCopyData actual){
        List<String> lines=new ArrayList<>();
        for(String key:contacts.keySet())if(problem(key,actual).isEmpty()){
            String want=contactName(key),got=actual.contactName(key);
            if(!want.equals(got)&&!shortened(want,got))lines.add(want+" → "+(got.isEmpty()?"—":got)+" · "+key);
        }
        return lines;
    }
    List<String> differences(RadioCopyData actual){
        List<String> diff=new ArrayList<>();if(mc!=actual.mc||!id.equals(actual.id)){diff.add("Destination identity changed");return diff;}
        for(String key:values.keySet())if(!equal(mc,key,values.get(key),actual.values.get(key)))diff.add(key);
        for(String key:contacts.keySet())if(!problem(key,actual).isEmpty())diff.add("Contact "+key);
        for(String key:unstar())if(actual.favorite(key))diff.add("Star not removed: "+key);
        // A full Meshtastic radio replaces older nodes by itself, but never the ones it keeps.
        for(String key:retained.keySet())if((mc||kept(key))&&!actual.contacts.containsKey(key)&&!actual.retained.containsKey(key))diff.add("Previously existing contact missing: "+key);
        return diff;
    }
    void save(File file)throws IOException{
        try(FileOutputStream raw=new FileOutputStream(file);DataOutputStream out=new DataOutputStream(raw)){
            out.writeInt(0x52435031);out.writeBoolean(mc);out.writeUTF(id);out.writeUTF(name);out.writeUTF(firmware);out.writeUTF(model);out.writeInt(capacity);out.writeInt(maxPower);out.writeInt(protocol);out.writeLong(saved);writeMap(out,values);writeMap(out,contacts);writeMap(out,retained);out.flush();raw.getFD().sync();
        }
    }
    static RadioCopyData load(File file)throws IOException{
        if(file.length()>4*1024*1024)throw new IOException("Snapshot is too large");
        try(DataInputStream in=new DataInputStream(new FileInputStream(file))){
            if(in.readInt()!=0x52435031)throw new IOException("Unknown snapshot format");RadioCopyData s=new RadioCopyData();s.mc=in.readBoolean();s.id=in.readUTF();s.name=in.readUTF();s.firmware=in.readUTF();s.model=in.readUTF();s.capacity=in.readInt();s.maxPower=in.readInt();s.protocol=in.readInt();s.saved=in.readLong();readMap(in,s.values);readMap(in,s.contacts);readMap(in,s.retained);if(in.read()!=-1)throw new IOException("Invalid snapshot data");return s;
        }
    }
    private static void writeMap(DataOutputStream out,Map<String,byte[]> values)throws IOException{out.writeInt(values.size());for(Map.Entry<String,byte[]> e:values.entrySet()){out.writeUTF(e.getKey());out.writeInt(e.getValue().length);out.write(e.getValue());}}
    private static void readMap(DataInputStream in,Map<String,byte[]> values)throws IOException{int n=in.readInt();if(n<0||n>5000)throw new IOException("Invalid entry count");for(int i=0;i<n;i++){String key=in.readUTF();int len=in.readInt();if(len<0||len>8192||values.containsKey(key))throw new IOException("Invalid snapshot entry");byte[] b=new byte[len];in.readFully(b);values.put(key,b);}}
}
