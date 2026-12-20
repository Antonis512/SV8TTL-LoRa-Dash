package org.overmesh.android;

import java.lang.reflect.Proxy;
import java.util.*;

/** MeshCore DM confirmations after a reconnect, and message times from senders with a wrong clock. */
public final class MeshCoreLateAckSmoke {
    static void check(boolean value,String why) {if(!value) throw new AssertionError(why);}
    static void le(byte[] p,int at,int value) {for(int i=0;i<4;i++)p[at+i]=(byte)(value>>(8*i));}
    static final class Rig {
        long now; final MeshCoreProtocol radio=new MeshCoreProtocol(()->now,()->1000);
        final List<String> events=new ArrayList<>();
        final RadioProtocol.Events sink=(RadioProtocol.Events)Proxy.newProxyInstance(RadioProtocol.Events.class.getClassLoader(),new Class<?>[]{RadioProtocol.Events.class},(p,m,a)->{
            String n=m.getName();
            if(n.equals("delivery")||n.equals("expectedAck")||n.equals("unmatchedAck"))events.add(n+":"+Arrays.toString(a));
            return null;
        });
        Rig() {
            radio.receive(new byte[]{13,8,0,1},sink);
            byte[] self=new byte[60];self[0]=5;radio.receive(self,sink);
            byte[] contact=new byte[148];contact[0]=3;Arrays.fill(contact,1,33,(byte)0xbb);contact[35]=0;radio.receive(contact,sink);
        }
        void accepted(int ack) {byte[] p=new byte[10];p[0]=6;le(p,2,ack);le(p,6,2000);radio.receive(p,sink);}
        void ack(int ack) {byte[] p=new byte[9];p[0]=(byte)0x82;le(p,1,ack);radio.receive(p,sink);}
    }
    public static void main(String[] args) {
        Rig first=new Rig();
        first.radio.nodeCommand("dm","bbbbbbbbbbbb","hello",0);long token=first.radio.lastRequestId();
        first.accepted(0x1234);
        check(first.events.contains("expectedAck:["+token+", "+0x1234+"]"),"The expected ack code is reported with its message");
        first.ack(0x1234);
        check(first.events.get(first.events.size()-1).equals("delivery:["+token+", delivered]"),"A tracked ack still confirms as before");
        check(first.events.stream().noneMatch(e->e.startsWith("unmatchedAck")),"A tracked ack is not reported as unmatched");

        // Reconnect: a new protocol instance no longer knows the code; the app gets it to match its saved DM.
        Rig second=new Rig();
        second.ack(0x5678);
        check(second.events.equals(List.of("unmatchedAck:["+0x5678+"]")),"An ack after a reconnect is passed on, not dropped");

        long now=1797760000L;
        check(MessageTime.meshcore(now-20,now,true,0)==now-20,"A sane live sender time is kept");
        check(MessageTime.meshcore(now-90*86400L,now,true,0)==now,"A live message from a sender months behind takes the phone's time");
        check(MessageTime.meshcore(now+3600,now,false,0)==now,"A sender clock ahead of the phone is never trusted, also for queued messages");
        check(MessageTime.meshcore(0,now,false,0)==now&&MessageTime.meshcore(1000,now,true,0)==now,"No sender time: the phone's time");
        check(MessageTime.meshcore(now-7200,now,false,now-10800)==now-7200,"A queued message newer than the last saved one keeps its time");
        check(MessageTime.meshcore(now-90*86400L,now,false,now-10800)==now,"A queued message older than the last saved one had a wrong clock");
        check(MessageTime.meshcore(now-90*86400L,now,false,0)==now-90*86400L,"Room history (no lower bound) keeps old real times");
        System.out.println("MeshCore checks passed: late acks reach the app after a reconnect, wrong sender clocks use the phone's time");
    }
}
