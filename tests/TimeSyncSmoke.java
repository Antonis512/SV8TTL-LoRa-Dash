package org.overmesh.android;
import java.lang.reflect.Proxy;
/** The phone's time is sent to a Meshtastic radio once, after it has loaded. */
public final class TimeSyncSmoke {
    static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    static byte[] complete(long id){return new ProtoWire.Writer().varint(7,id).build();}
    static byte[] sub(byte[] bytes,int field){ProtoWire.Reader r=new ProtoWire.Reader(bytes);while(r.next()){if(r.field==field)return r.bytes();r.skip();}return null;}
    public static void main(String[] args){
        long[] clock={0};
        RadioProtocol.Events events=(RadioProtocol.Events)Proxy.newProxyInstance(RadioProtocol.Events.class.getClassLoader(),new Class[]{RadioProtocol.Events.class},(p,m,v)->null);
        MeshtasticProtocol mt=new MeshtasticProtocol(()->clock[0]);mt.wallClock=()->1797760000L;
        mt.initialCommand();
        mt.receive(new ProtoWire.Writer().bytes(3,new ProtoWire.Writer().varint(1,0x12345678L).build()).build(),events);
        mt.receive(complete(MeshtasticProtocol.CONFIG_ONLY),events);
        clock[0]=100;mt.poll(events);clock[0]=200;mt.poll(events);
        check(mt.poll(events)==null,"No time is sent while the radio is still loading");
        mt.receive(complete(MeshtasticProtocol.NODES_ONLY),events);
        byte[] frame=mt.poll(events);check(frame!=null,"Time sent after loading");
        byte[] packet=sub(frame,1),data=sub(packet,4),admin=sub(data,2);
        ProtoWire.Reader to=new ProtoWire.Reader(packet);long dest=0;while(to.next()){if(to.field==2)dest=to.number();else to.skip();}
        check(dest==0x12345678L,"Sent to our own radio");
        ProtoWire.Reader d=new ProtoWire.Reader(data);long port=0;while(d.next()){if(d.field==1)port=d.number();else d.skip();}
        check(port==6,"Admin port");
        ProtoWire.Reader a=new ProtoWire.Reader(admin);long t=0;int field=0;while(a.next()){field=a.field;t=a.number();}
        check(field==43&&t==1797760000L,"set_time_only carries the phone's time");
        check(mt.poll(events)==null,"Time is sent once");
        System.out.println("Time sync checks passed: phone time sent once to the own Meshtastic radio after loading");
    }
}
