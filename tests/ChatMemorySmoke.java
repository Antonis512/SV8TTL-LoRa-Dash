package org.overmesh.android;
import java.util.*;
public class ChatMemorySmoke {
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 static final class Msg{final long time,id;final boolean pending;Msg(long time,long id,boolean pending){this.time=time;this.id=id;this.pending=pending;}}
 public static void main(String[] args){
  Comparator<Msg> order=Comparator.comparingLong((Msg m)->m.time).thenComparingLong(m->m.id);
  List<Msg> chat=new ArrayList<>();
  for(int i=1;i<=ChatMemory.LIMIT+ChatMemory.SLACK;i++)chat.add(new Msg(i,i,false));
  check(ChatMemory.trim(chat,ChatMemory.LIMIT,order,m->m.pending)==0&&chat.size()==550,"Small overshoot is left alone");
  chat.add(new Msg(551,551,false));
  check(ChatMemory.trim(chat,ChatMemory.LIMIT,order,m->m.pending)==51&&chat.size()==500,"Trimmed back to the limit");
  check(chat.get(0).id==52&&chat.get(499).id==551,"The newest 500 stay, in order");
  // Out-of-order list (a backdated radio packet appended last) and a pending send among the oldest.
  List<Msg> mixed=new ArrayList<>();
  mixed.add(new Msg(1,1,true));
  for(int i=2;i<=600;i++)mixed.add(new Msg(i+10,i,false));
  mixed.add(new Msg(5,601,false));
  int removed=ChatMemory.trim(mixed,ChatMemory.LIMIT,order,m->m.pending);
  check(removed==101&&mixed.size()==500,"Removes exactly the excess: "+removed);
  check(mixed.stream().anyMatch(m->m.id==1),"A message waiting for delivery is never dropped");
  check(mixed.stream().noneMatch(m->m.id==601),"The backdated packet counts by its time, so it is among the oldest");
  check(mixed.stream().noneMatch(m->m.id>=2&&m.id<=101),"Oldest by time are dropped");
  // Older pages the user loaded raise that chat's cap, so "Load older" results survive new messages.
  Map<String,Integer> loaded=new HashMap<>();loaded.put("c:2",300);
  check(ChatMemory.cap(loaded,"c:2")==800&&ChatMemory.cap(loaded,"d:!abc")==500,"Per-chat cap");
  List<Msg> browsed=new ArrayList<>();for(int i=1;i<=850;i++)browsed.add(new Msg(i,i,false));
  check(ChatMemory.trim(browsed,ChatMemory.cap(loaded,"c:2"),order,m->false)==0,"Loaded history within slack is kept");
  browsed.add(new Msg(851,851,false));
  check(ChatMemory.trim(browsed,ChatMemory.cap(loaded,"c:2"),order,m->false)==51&&browsed.size()==800,"Then trimmed to 800");
  System.out.println("ChatMemorySmoke OK");
 }
}
