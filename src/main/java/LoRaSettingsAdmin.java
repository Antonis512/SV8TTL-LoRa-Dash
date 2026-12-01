package org.overmesh.android;

import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.LongSupplier;

/** Local LoRa snapshot/read/write transactions. No remote admin or channel keys. */
final class LoRaSettingsAdmin {
    final boolean mc;
    private final LongSupplier clock;
    private int stage,repeat;
    private long deadline,requestId,ownNode;
    private String ownId;
    private byte[] target,queued;
    private boolean verifyOnly,stalled,repeatSupported;
    LoRaSettingsAdmin(boolean mc,LongSupplier clock){this.mc=mc;this.clock=clock;}
    boolean active(){return stage!=0;}
    boolean blocked(){return active()||stalled;}
    void reset(){stage=0;stalled=false;queued=null;target=null;}
    byte[] start(String device,byte[] restore,boolean verify){
        if(blocked())throw new IllegalArgumentException("Reconnect after an unconfirmed settings operation, or wait for it to finish.");
        if(restore!=null)validate(mc,restore);
        if(mc){if(!device.matches("[0-9a-fA-F]{64}"))throw new IllegalArgumentException("Wait for the radio identity.");}
        else {if(!device.matches("![0-9a-fA-F]{8}"))throw new IllegalArgumentException("Wait for the radio identity.");ownNode=Long.parseLong(device.substring(1),16);}
        ownId=device;target=restore==null?null:restore.clone();verifyOnly=verify;
        return read(false);
    }
    private void stage(int value){stage=value;deadline=clock.getAsLong()+20000;}
    private byte[] read(boolean verify){
        stage(verify?5:1);
        return mc?new byte[]{22,3}:admin(new ProtoWire.Writer().varint(5,5).build(),true);
    }
    byte[] next(){byte[] result=queued;queued=null;return result;}
    byte[] poll(RadioProtocol.Events events){
        if(active()&&clock.getAsLong()>=deadline){stalled=true;finish(events,null,false,"Settings operation unconfirmed. Reconnect, then use Check saved settings. Some values may already have changed.");}
        return next();
    }
    private void finish(RadioProtocol.Events events,byte[] snapshot,boolean verified,String message){
        stage=0;queued=null;target=null;events.loraSettingsResult(snapshot,verified,message);
    }
    private byte[] admin(byte[] body,boolean response){
        requestId=Integer.toUnsignedLong(new java.security.SecureRandom().nextInt());if(requestId==0)requestId=1;
        byte[] data=new ProtoWire.Writer().varint(1,6).bytes(2,body).varint(3,response?1:0).build();
        return new ProtoWire.Writer().bytes(1,new ProtoWire.Writer().fixed32(2,ownNode).bytes(4,data).fixed32(6,requestId).varint(9,0).varint(10,1).build()).build();
    }
    private void received(byte[] snapshot,byte[] passkey,int maxPower,RadioProtocol.Events events){
        validate(mc,snapshot);
        if(target==null){events.radioSettings(radioLabel(mc,snapshot));finish(events,snapshot,false,"Settings saved on this phone.");return;}
        if(stage>=5||verifyOnly){
            boolean equal=mc?Arrays.equals(target,snapshot):fields(target).equals(fields(snapshot));
            if(equal)events.radioSettings(radioLabel(mc,snapshot));
            finish(events,null,equal,equal?"Saved settings verified on the radio.":"Radio settings do not match this profile. Reconnect and check before retrying; some values may have changed.");return;
        }
        if(mc){
            if(target[11]!=0&&!repeatSupported){finish(events,null,false,"This firmware does not support the saved client-repeat setting. Nothing changed.");return;}
            if(target[10]>maxPower){finish(events,null,false,"Saved transmit power exceeds this radio's reported maximum. Nothing changed.");return;}
            stage(3);queued=new byte[12];queued[0]=11;System.arraycopy(target,0,queued,1,10);queued[11]=target[11];
        }else{
            if(passkey.length==0){finish(events,null,false,"Radio did not provide an admin session key. Nothing changed.");return;}
            stage(3);queued=admin(new ProtoWire.Writer().bytes(34,new ProtoWire.Writer().bytes(6,target).build()).bytes(101,passkey).build(),false);
        }
    }
    boolean receiveMc(byte[] packet,RadioProtocol.Events events){
        if(packet.length==0)return false;int type=packet[0]&255;
        if(stalled)return type==0||type==1||type==5||type==13;
        if(!active())return false;
        try{
            if(type==1){finish(events,null,false,"Radio rejected the settings operation. Some values may already have changed; check the radio before retrying.");return true;}
            if(type==13&&(stage==1||stage==5)){
                if(packet.length<2||(packet[1]&255)>=9&&packet.length<81)throw new IllegalArgumentException("Incomplete radio capabilities");
                repeatSupported=(packet[1]&255)>=9;repeat=repeatSupported?packet[80]&255:0;
                stage(stage==1?2:6);queued=new byte[8];queued[0]=1;return true;
            }
            if(type==5&&(stage==2||stage==6)){
                if(packet.length<58)throw new IllegalArgumentException("Incomplete radio settings");
                StringBuilder id=new StringBuilder();for(int i=4;i<36;i++)id.append(String.format(Locale.ROOT,"%02x",packet[i]&255));
                if(!id.toString().equalsIgnoreCase(ownId))throw new IllegalArgumentException("Radio identity changed");
                byte[] snapshot=new byte[12];System.arraycopy(packet,48,snapshot,0,10);snapshot[10]=packet[2];snapshot[11]=(byte)repeat;
                received(snapshot,new byte[0],packet[3],events);return true;
            }
            if(type==0&&stage==3){stage(4);queued=new byte[]{12,target[10]};return true;}
            if(type==0&&stage==4){queued=read(true);return true;}
        }catch(IllegalArgumentException error){stalled=true;finish(events,null,false,error.getMessage()+". Reconnect to check settings.");return true;}
        return type==0||type==5||type==13;
    }
    void receiveMt(long from,int port,long reply,byte[] body,RadioProtocol.Events events){
        if(!active()||from!=ownNode||reply!=requestId||body==null)return;
        try{
            if(port==5){
                int error=0;ProtoWire.Reader r=new ProtoWire.Reader(body);while(r.next()){if(r.field==3)error=(int)r.number();else r.skip();}
                if(error!=0){finish(events,null,false,"Radio rejected the settings operation (code "+error+").");return;}
                if(stage==3)queued=read(true);
            }else if(port==6&&(stage==1||stage==5)){
                byte[] config=null,key=new byte[0];ProtoWire.Reader r=new ProtoWire.Reader(body);
                while(r.next()){if(r.field==6)config=r.bytes();else if(r.field==101)key=r.bytes();else r.skip();}
                if(config==null)return;
                r=new ProtoWire.Reader(config);while(r.next()){if(r.field==6){received(r.bytes(),key,0,events);return;}else r.skip();}
            }
        }catch(IllegalArgumentException error){stalled=true;finish(events,null,false,"Invalid settings response. Reconnect to check the radio.");}
    }
    static void validate(boolean mc,byte[] value){
        if(value==null||value.length==0||value.length>1024)throw new IllegalArgumentException("Invalid settings profile");
        if(mc){if(value.length!=12||little(value,0)<150000||little(value,0)>2500000||little(value,4)<7000||little(value,4)>500000
                ||value[8]<5||value[8]>12||value[9]<5||value[9]>8||value[10]<-9||value[10]>36||value[11]<0||value[11]>1)
            throw new IllegalArgumentException("Invalid MeshCore settings profile");
        }else fields(value);
    }
    private static long little(byte[] b,int at){long n=0;for(int i=0;i<4;i++)n|=(long)(b[at+i]&255)<<(8*i);return n;}
    // Ignore protobuf field order and explicitly encoded scalar defaults during read-back.
    private static Map<Integer,String> fields(byte[] bytes){
        Map<Integer,String> values=new TreeMap<>();ProtoWire.Reader r=new ProtoWire.Reader(bytes);
        while(r.next()){
            if(r.wire==0||r.wire==5){long n=r.number();if(n!=0||r.field==103)values.merge(r.field,Long.toString(n),(a,b)->a+","+b);}
            else if(r.wire==2)values.merge(r.field,java.util.Base64.getEncoder().encodeToString(r.bytes()),(a,b)->a+","+b);
            else throw new IllegalArgumentException("Unsupported LoRa settings format");
        }
        return values;
    }
    private static String radioLabel(boolean mc,byte[] bytes){
        if(mc)return summary(true,bytes);
        Map<Integer,String> f=fields(bytes);String label=summary(false,bytes);
        return f.getOrDefault(1,"0").equals("1")?label.substring(0,label.indexOf(" · ")):
            "Custom · BW "+f.getOrDefault(3,"0")+" kHz · SF"+f.getOrDefault(4,"0")+" · CR4/"+f.getOrDefault(5,"0");
    }
    static String summary(boolean mc,byte[] bytes){
        validate(mc,bytes);
        if(mc)return String.format(Locale.ROOT,"%.3f MHz · BW %.3f kHz · SF%d · CR4/%d · TX %d dBm · Repeat %s",little(bytes,0)/1000.0,little(bytes,4)/1000.0,bytes[8],bytes[9],bytes[10],bytes[11]==0?"off":"on");
        Map<Integer,String> f=fields(bytes);
        String[] presets={"Long Fast","Long Slow","Very Long Slow","Medium Slow","Medium Fast","Short Slow","Short Fast","Long Moderate","Short Turbo"};
        int preset=Integer.parseInt(f.getOrDefault(2,"0"));
        String mode=f.getOrDefault(1,"0").equals("1")?(preset>=0&&preset<presets.length?presets[preset]:"Preset "+preset):"Custom · BW "+f.getOrDefault(3,"0")+" kHz · SF"+f.getOrDefault(4,"0");
        return mode+" · CR "+f.getOrDefault(5,"0")+" · Region "+f.getOrDefault(7,"0")+" · Frequency slot "+f.getOrDefault(11,"0")
                +" · Frequency override "+Float.intBitsToFloat((int)Long.parseLong(f.getOrDefault(14,"0")))+" MHz"
                +" · Offset "+Float.intBitsToFloat((int)Long.parseLong(f.getOrDefault(6,"0")))+" MHz"
                +" · TX "+f.getOrDefault(10,"0")+" dBm · TX "+(f.getOrDefault(9,"0").equals("1")?"on":"off")+" · Hops "+f.getOrDefault(8,"0");
    }
}
