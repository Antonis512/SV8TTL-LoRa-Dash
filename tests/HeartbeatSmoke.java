package org.overmesh.android;
import java.lang.reflect.Proxy;
import java.util.*;

/** The 30-second "phone is still here" signal to a Meshtastic radio. */
public final class HeartbeatSmoke {
    static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    static byte[] complete(long id){return new ProtoWire.Writer().varint(7,id).build();}
    /** The heartbeat's number; -1 when the frame is not a ToRadio.heartbeat (field 7). */
    static long nonce(byte[] frame){
        ProtoWire.Reader root=new ProtoWire.Reader(frame);
        if(!root.next()||root.field!=7)return -1;
        ProtoWire.Reader beat=new ProtoWire.Reader(root.bytes());
        return beat.next()&&beat.field==1?beat.number():0;
    }
    public static void main(String[] args){
        long[] clock={0};
        RadioProtocol.Events events=(RadioProtocol.Events)Proxy.newProxyInstance(RadioProtocol.Events.class.getClassLoader(),new Class[]{RadioProtocol.Events.class},(p,m,v)->{
            Class<?> t=m.getReturnType();return t==boolean.class?(Object)false:t==int.class?(Object)0:t==long.class?(Object)0L:null;
        });
        MeshtasticProtocol mt=new MeshtasticProtocol(()->clock[0]);
        mt.initialCommand();mt.receive(new ProtoWire.Writer().bytes(3,new ProtoWire.Writer().varint(1,123).build()).build(),events);
        clock[0]=40000;check(mt.heartbeat()==null,"Nothing extra while the radio is loading");
        mt.receive(complete(69420),events);
        clock[0]+=100;mt.poll(events);clock[0]+=100;mt.poll(events);
        mt.receive(complete(69421),events);
        long loaded=clock[0];mt.poll(events);
        clock[0]=loaded+29999;check(mt.heartbeat()==null,"Not before 30 seconds");
        Set<String> frames=new HashSet<>();
        for(int i=1;i<=100;i++){
            clock[0]=loaded+i*30000L;byte[] beat=mt.heartbeat();
            check(beat!=null,"One signal every 30 seconds");check(nonce(beat)>=2,"Never 1, which makes the radio broadcast over LoRa");
            check(frames.add(Arrays.toString(beat)),"Never identical to an earlier one: Bluetooth radios drop repeats");
            check(mt.heartbeat()==null,"One signal at a time");
        }
        clock[0]+=600000;check(mt.heartbeat()!=null&&mt.heartbeat()==null,"No burst after the phone slept");
        mt.loraSettings(null,false);clock[0]+=30000;check(mt.loraAdmin().blocked()&&mt.heartbeat()!=null,"Continues while settings are read");
        mt.cancelAll();clock[0]+=60000;check(mt.heartbeat()==null,"Stops with the connection");
        check(new MeshCoreProtocol().heartbeat()==null,"MeshCore is unchanged");
        System.out.println("Heartbeat checks passed: 30 s, distinct numbers, loading, settings, disconnect, MeshCore");
    }
}
