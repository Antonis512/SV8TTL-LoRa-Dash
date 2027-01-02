package org.overmesh.android;

import java.util.*;

/**
 * "Copy to my radios": the public contact details the user's radios have reported (so a node can be copied while the
 * radio that heard it is away) and the copies still waiting for a radio to connect. Kept on this phone only.
 * radio is "mt" or "mc"; device is the receiving radio's own ID; node is the ID the app uses for the node.
 */
final class NodeCopyBook {
    interface Store {Map<String,String> all();void put(String key,String value);void remove(Collection<String> keys);}
    static final String PENDING="pending";
    private static final String FAILED="failed:";
    private final Store store;
    private final Map<String,String> contacts=new HashMap<>(),copies=new TreeMap<>();
    NodeCopyBook(Store store){
        this.store=store;
        for(Map.Entry<String,String> e:store.all().entrySet()){
            if(e.getKey().startsWith("contact:"))contacts.put(e.getKey(),e.getValue());
            else if(e.getKey().startsWith("copy:"))copies.put(e.getKey(),e.getValue());
        }
    }
    static boolean validNode(String radio,String id){
        if(id==null)return false;
        return "mt".equals(radio)?MtPingBook.validNode(id):"mc".equals(radio)&&id.matches("[0-9a-fA-F]{12}");
    }
    private static String node(String id){return id.toLowerCase(Locale.ROOT);}
    private static String contactKey(String radio,String id){return "contact:"+radio+":"+node(id);}
    private static String copyKey(String radio,String device,String id){return "copy:"+radio+":"+node(device)+":"+node(id);}

    /**
     * stored: the details come from a radio's own node list. Details only heard over the air never replace a
     * public key we already have, because anyone can announce another node's number with a different key.
     */
    synchronized void learn(NodeContact contact,boolean stored){
        String radio=contact.mc?"mc":"mt",key=contactKey(radio,contact.nodeId()),saved=contacts.get(key);
        if(contact.link.equals(saved))return;
        NodeContact old=contact(radio,contact.nodeId());
        if(old!=null&&old.hasKey()&&(!contact.hasKey()||!stored&&!old.sameKey(contact)))return;
        contacts.put(key,contact.link);store.put(key,contact.link);
    }
    synchronized NodeContact contact(String radio,String id){
        String link=contacts.get(contactKey(radio,id));if(link==null)return null;
        try{return NodeContact.parse(link);}catch(IllegalArgumentException damaged){return null;}
    }
    private void set(String key,String value){copies.put(key,value);store.put(key,value);}
    synchronized void request(String radio,String device,String id){set(copyKey(radio,device,id),PENDING);}
    synchronized void failed(String radio,String device,String id,String reason){set(copyKey(radio,device,id),FAILED+reason);}
    synchronized void clear(String radio,String device,String id){
        String key=copyKey(radio,device,id);if(copies.remove(key)!=null)store.remove(Collections.singleton(key));
    }
    synchronized boolean pending(String radio,String device,String id){return PENDING.equals(copies.get(copyKey(radio,device,id)));}
    /** Why the last copy failed, or "". */
    synchronized String failure(String radio,String device,String id){
        String value=copies.getOrDefault(copyKey(radio,device,id),"");return value.startsWith(FAILED)?value.substring(FAILED.length()):"";
    }
    /** Nodes waiting to be added to this radio. */
    synchronized List<String> pending(String radio,String device){
        List<String> result=new ArrayList<>();String prefix=copyKey(radio,device,"");
        for(Map.Entry<String,String> e:copies.entrySet())if(e.getKey().startsWith(prefix)&&e.getValue().equals(PENDING))result.add(e.getKey().substring(prefix.length()));
        return result;
    }
    /** The user's own radio has a new ID: the copies waiting for it follow it. */
    synchronized void renumber(String radio,String from,String to){
        String prefix=copyKey(radio,from,"");List<String> gone=new ArrayList<>();
        for(String key:copies.keySet())if(key.startsWith(prefix))gone.add(key);
        for(String key:gone){String moved=copyKey(radio,to,key.substring(prefix.length())),value=copies.remove(key);if(!copies.containsKey(moved))set(moved,value);}
        if(!gone.isEmpty())store.remove(gone);
    }
    synchronized void forget(String radio,String id){
        String suffix=":"+node(id);List<String> gone=new ArrayList<>();
        for(String key:copies.keySet())if(key.startsWith("copy:"+radio+":")&&key.endsWith(suffix))gone.add(key);
        copies.keySet().removeAll(gone);
        if(contacts.remove(contactKey(radio,id))!=null)gone.add(contactKey(radio,id));
        if(!gone.isEmpty())store.remove(gone);
    }
    /** Drops details of nodes the app no longer lists anywhere ("mt:!12345678"), unless a copy still waits for them. */
    synchronized void prune(Set<String> listed){
        Set<String> keep=new HashSet<>();for(String entry:listed)keep.add("contact:"+entry.toLowerCase(Locale.ROOT));
        for(String key:copies.keySet()){String[] parts=key.split(":",4);if(parts.length==4)keep.add("contact:"+parts[1]+":"+parts[3]);}
        List<String> gone=new ArrayList<>();for(String key:contacts.keySet())if(!keep.contains(key))gone.add(key);
        contacts.keySet().removeAll(gone);if(!gone.isEmpty())store.remove(gone);
    }
}
