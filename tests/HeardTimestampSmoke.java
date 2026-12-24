package org.overmesh.android;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

public final class HeardTimestampSmoke {
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    static void little(byte[] b,int at,long n){for(int i=0;i<4;i++)b[at+i]=(byte)(n>>>(8*i));}
    public static void main(String[] args){
        List<Object> internet=new ArrayList<>();
        List<Long> heard=new ArrayList<>(),signals=new ArrayList<>(),messages=new ArrayList<>();
        RadioProtocol.Events events=(RadioProtocol.Events)Proxy.newProxyInstance(RadioProtocol.Events.class.getClassLoader(),new Class[]{RadioProtocol.Events.class},(p,m,a)->{
            if(m.getName().equals("lastHeard")){heard.add((long)a[1]);internet.add(a.length>3?a[3]:null);}
            if(m.getName().equals("signalSample"))signals.add((long)a[1]);
            if(m.getName().equals("directMessage"))messages.add((long)a[2]);
            return null;
        });
        long old=System.currentTimeMillis()/1000-6*3600;
        MeshtasticProtocol mt=new MeshtasticProtocol();
        byte[] snapshot=new ProtoWire.Writer().varint(1,456).fixed32(5,old).build();
        mt.receive(new ProtoWire.Writer().bytes(4,snapshot).build(),events);
        mt.receive(new ProtoWire.Writer().bytes(4,snapshot).build(),events);
        check(heard.equals(List.of(old,old)),"Repeated MT node downloads preserve six-hour-old radio last_heard");
        byte[] packet=new ProtoWire.Writer().fixed32(1,456).fixed32(7,old+60).fixed32(8,Float.floatToIntBits(4f)).build();
        mt.receive(new ProtoWire.Writer().bytes(2,packet).build(),events);
        check(heard.get(2)==old+60&&signals.get(0)==old+60,"Buffered MT packet retains rx_time");
        packet=new ProtoWire.Writer().fixed32(1,456).fixed32(8,Float.floatToIntBits(4f)).build();
        mt.receive(new ProtoWire.Writer().bytes(2,packet).build(),events);
        check(heard.get(3)==0&&signals.get(1)==0,"Undated MT signal remains unknown at protocol boundary");
        MeshCoreProtocol mc=new MeshCoreProtocol();
        byte[] contact=new byte[148];contact[0]=3;contact[1]=7;contact[33]=1;contact[35]=(byte)255;
        little(contact,132,old);little(contact,144,old+3600);
        mc.receive(contact,events);mc.receive(contact,events);
        check(heard.get(4)==old&&heard.get(5)==old,"MC contact download preserves advert time, not phone time or contact lastmod");
        byte[] dm=new byte[17];dm[0]=16;dm[1]=16;dm[4]=7;dm[10]=(byte)255;little(dm,12,old+120);dm[16]='x';
        mc.receive(dm,events);
        check(signals.get(2)==old+120&&messages.get(0)==old+120,"Queued MC message retains sender timestamp");
        little(dm,12,0);mc.receive(dm,events);
        check(signals.get(3)==0&&messages.get(1)==0,"Undated queued MC message remains unknown");
        int before=internet.size();
        mt.receive(new ProtoWire.Writer().bytes(4,new ProtoWire.Writer().varint(1,456).fixed32(5,old).varint(8,1).build()).build(),events);
        mt.receive(new ProtoWire.Writer().bytes(2,new ProtoWire.Writer().fixed32(1,456).fixed32(7,old).varint(14,1).build()).build(),events);
        check(internet.get(0).equals(false)&&internet.subList(before,before+2).equals(List.of(true,true)),"MQTT nodes and packets are marked as such; radio ones are not");
        System.out.println("Heard timestamps: MT snapshots/queued packets and MC contacts/queued messages preserve supplied times; missing timestamps remain zero");
    }
}
