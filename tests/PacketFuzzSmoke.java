package org.overmesh.android;
import java.util.*;
import java.lang.reflect.Proxy;
/** Feeds random and half-valid frames to both radio protocols; none may throw (a throw would close the app). */
public class PacketFuzzSmoke {
    static byte[] proto(Random rnd,int depth){
        ProtoWire.Writer w=new ProtoWire.Writer();int n=rnd.nextInt(6);
        for(int i=0;i<n;i++){int f=1+rnd.nextInt(12);int k=rnd.nextInt(4);
            if(k==0)w.varint(f,rnd.nextInt(4)==0?rnd.nextLong():rnd.nextInt(300));
            else if(k==1&&depth>0)w.bytes(f,proto(rnd,depth-1));
            else if(k==2)w.fixed32(f,rnd.nextInt());
            else{byte[] r=new byte[rnd.nextInt(40)];rnd.nextBytes(r);w.bytes(f,r);}}
        return w.build();
    }
    public static void main(String[] a){
        RadioProtocol.Events ev=(RadioProtocol.Events)Proxy.newProxyInstance(RadioProtocol.Events.class.getClassLoader(),new Class[]{RadioProtocol.Events.class},(p,m,v)->{
            if(m.isDefault())return java.lang.reflect.InvocationHandler.invokeDefault(p,m,v);
            Class<?> r=m.getReturnType(); if(r==boolean.class)return false; if(r==int.class)return 0; if(r==long.class)return 0L; return null;});
        Random rnd=new Random(a.length>0?Long.parseLong(a[0]):20261214L);
        Map<String,Integer> crashes=new TreeMap<>();Map<String,String> sample=new TreeMap<>();
        for(int round=0;round<20000;round++){
            boolean mc=rnd.nextBoolean();
            RadioProtocol p=mc?new MeshCoreProtocol():new MeshtasticProtocol();
            for(int k=0;k<5;k++){
                byte[] b;
                if(!mc&&rnd.nextInt(4)>0){
                    int top=new int[]{2,3,4,5,10,11,2,2,2}[rnd.nextInt(9)];
                    byte[] inner;
                    if(top==2){
                        byte[] data=new ProtoWire.Writer().varint(1,new int[]{1,3,4,5,6,8,10,32,33,34,65,66,67,70,71,72,73,0,256}[rnd.nextInt(19)]).bytes(2,proto(rnd,3)).varint(6,rnd.nextInt(5)).varint(7,rnd.nextInt(5)).varint(8,rnd.nextInt(3)).build();
                        inner=new ProtoWire.Writer().varint(1,rnd.nextInt(4)==0?0:rnd.nextInt()&0xffffffffL).varint(2,rnd.nextBoolean()?0xffffffffL:rnd.nextInt(10)).varint(3,rnd.nextInt(10)).bytes(4,data).varint(6,rnd.nextInt(10)).varint(9,rnd.nextInt(8)).varint(15,rnd.nextInt(8)).build();
                    } else inner=proto(rnd,3);
                    b=new ProtoWire.Writer().bytes(top,inner).build();
                } else {b=new byte[rnd.nextInt(mc?200:300)];rnd.nextBytes(b);}
                if(mc&&b.length>0&&rnd.nextInt(3)>0)b[0]=(byte)new int[]{0,1,2,3,4,5,6,7,8,10,11,12,13,16,17,18,24,27,0x80,0x82,0x83,0x84,0x85,0x86,0x87,0x88,0x89,0x8a,0x8b,0x8c,0x8d,0x8e}[rnd.nextInt(32)];
                try{p.receive(b,ev);p.nextCommand();}catch(Throwable t){
                    StackTraceElement e=t.getStackTrace().length>0?t.getStackTrace()[0]:null;
                    String key=(mc?"MC ":"MT ")+t.getClass().getSimpleName()+" @ "+(e==null?"?":e.getFileName()+":"+e.getLineNumber());
                    crashes.merge(key,1,Integer::sum);sample.putIfAbsent(key,b.length>0?"type="+(b[0]&255)+" len="+b.length:"len=0");break;}
            }
        }
        crashes.forEach((k,v)->System.out.println(v+"  "+k+"  "+sample.get(k)));
        if(!crashes.isEmpty())throw new AssertionError("Radio protocol threw on malformed frames");
        System.out.println("20000 rounds of malformed MeshCore and Meshtastic frames handled without errors");
    }
}
