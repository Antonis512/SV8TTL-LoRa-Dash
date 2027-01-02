package org.overmesh.android;

import java.util.*;
import java.io.*;

public final class RadioCopySmoke {
    static int checks;
    static void check(boolean value,String why){checks++;if(!value)throw new AssertionError(why);}
    static byte[] b(byte[] data,int field){return RadioCopyData.bytes(data,field);}
    static long n(byte[] data,int field){return RadioCopyData.number(data,field);}
    static byte[] ch(int slot,String name,int role){return new ProtoWire.Writer().varint(1,slot).bytes(2,new ProtoWire.Writer().bytes(2,new byte[]{1}).bytes(3,name.getBytes()).build()).varint(3,role).build();}
    static byte[] node(long id,String name){return new ProtoWire.Writer().varint(1,id).bytes(2,new ProtoWire.Writer().bytes(1,String.format("!%08x",id).getBytes()).bytes(2,name.getBytes()).bytes(8,new byte[32]).build()).varint(5,1234567).varint(9,3).build();}
    static final class Mt {
        ArrayDeque<byte[]> tx=new ArrayDeque<>();long[] clock={0};RadioCopyEngine engine;
        Map<Integer,byte[]> channels=new TreeMap<>(),configs=new TreeMap<>();Map<Long,byte[]> nodes=new TreeMap<>();
        RadioCopyData result;String error;List<Integer> writes=new ArrayList<>();boolean omitAck,omitCommitAck;int hardware=43;
        Mt(){
            for(int i=0;i<8;i++)channels.put(i,ch(i,i==0?"Primary":"",i==0?1:0));
            for(int i:new int[]{0,1,2,3,5})configs.put(i,new ProtoWire.Writer().varint(1,1).varint(99,123).build());nodes.put(9L,node(9,"Old contact"));
        }
        void start(){engine=new RadioCopyEngine(false,"!00000001",tx::add,()->clock[0]);result=null;error=null;}
        void done(RadioCopyData data,String error){this.result=data;this.error=error;}
        byte[] response(byte[] command,int port,byte[] body){long req=n(b(command,1),6);return new ProtoWire.Writer().bytes(2,new ProtoWire.Writer().fixed32(1,1).bytes(4,new ProtoWire.Writer().varint(1,port).bytes(2,body).fixed32(6,req).build()).build()).build();}
        void drain(){int guard=0;while(!tx.isEmpty()){check(++guard<200,"Bounded transaction");byte[] command=tx.remove();if(n(command,3)==69421){for(byte[] nd:nodes.values())engine.receive(new ProtoWire.Writer().bytes(4,nd).build());engine.receive(new ProtoWire.Writer().varint(7,69421).build());continue;}
            byte[] body=b(b(b(command,1),4),2),reply=null;int field=0;ProtoWire.Reader r=new ProtoWire.Reader(body);while(r.next()){if(r.field!=101)field=r.field;r.skip();}
            if(field==12)reply=new ProtoWire.Writer().bytes(13,new ProtoWire.Writer().bytes(1,"2.7.20".getBytes()).varint(4,1).varint(9,hardware).build()).build();
            else if(field==1)reply=new ProtoWire.Writer().bytes(2,channels.get((int)n(body,1)-1)).build();
            else if(field==5){int c=(int)n(body,5);reply=new ProtoWire.Writer().bytes(6,new ProtoWire.Writer().bytes(c+1,configs.get(c)).build()).build();}
            else if(field==7)reply=new ProtoWire.Writer().bytes(8,new ProtoWire.Writer().bytes(1,new ProtoWire.Writer().varint(1,1).build()).build()).build();
            else if(field==3)reply=new ProtoWire.Writer().bytes(4,new byte[0]).build();
            else {
                check(n(body,32)==0&&b(body,32).length==0,"Never set owner");writes.add(field);
                if(field==33){byte[] channel=b(body,33);channels.put((int)n(channel,1),channel);}
                if(field==34){byte[] cfg=b(body,34);ProtoWire.Reader c=new ProtoWire.Reader(cfg);c.next();check(c.field!=8&&c.field!=9,"Never write identity/security config");configs.put(c.field-1,c.bytes());}
                if(field==66){byte[] contact=b(body,66);nodes.put(n(contact,1),RadioCopyEngine.concat(contact,new ProtoWire.Writer().varint(10,1).build()));}
                if(field==40){long id=n(body,40);nodes.put(id,RadioCopyData.merge(nodes.get(id),new byte[0],new int[]{10}));}
                if(!omitAck&&!(omitCommitAck&&field==65))engine.receive(response(command,5,new byte[0]));continue;
            }
            engine.receive(response(command,6,RadioCopyEngine.concat(reply,new ProtoWire.Writer().bytes(101,new byte[]{4,5,6}).build())));
        }}
        RadioCopyData read(){start();engine.read("MT",false,this::done);drain();check("".equals(error),"MT snapshot completes: "+error);return result;}
    }
    static byte[] mcContact(int key,String name){byte[] c=new byte[148];c[0]=3;Arrays.fill(c,1,33,(byte)key);c[33]=1;c[34]=3;c[35]=2;c[36]=5;c[37]=6;System.arraycopy(name.getBytes(),0,c,100,name.length());Arrays.fill(c,132,148,(byte)7);return c;}
    static final class Mc {
        ArrayDeque<byte[]> tx=new ArrayDeque<>();RadioCopyEngine engine;RadioCopyData result;String error;
        String ssid="Test WiFi",password="test-password";boolean wifi=true;
        final byte[] info=new byte[82],self=new byte[58];Map<Integer,byte[]> channels=new TreeMap<>();Map<String,byte[]> contacts=new TreeMap<>();
        Mc(){info[0]=13;info[1]=10;info[2]=10;info[3]=2;System.arraycopy("Board".getBytes(),0,info,20,5);System.arraycopy("1.18".getBytes(),0,info,60,4);self[0]=5;self[2]=10;self[3]=22;Arrays.fill(self,4,36,(byte)1);little(self,48,868000);little(self,52,125000);self[56]=9;self[57]=5;for(int i=0;i<2;i++)channels.put(i,RadioCopyData.emptyMcChannel(i));}
        void start(){engine=new RadioCopyEngine(true,RadioCopyData.hex(self,4,32),tx::add,()->0);result=null;error=null;}
        void done(RadioCopyData data,String error){result=data;this.error=error;}
        void drain(){int guard=0;while(!tx.isEmpty()){check(++guard<100,"Bounded MC transaction");byte[] cmd=tx.remove();switch(cmd[0]&255){
            case 22:engine.receive(info);break;
            case 1:engine.receive(self);break;
            case 31:engine.receive(channels.get(cmd[1]&255));break;
            case 4:engine.receive(new byte[]{2});for(byte[] c:contacts.values()){byte[] reply=c.clone();reply[0]=3;engine.receive(reply);}engine.receive(new byte[]{4});break;
            case 66:
                String text=new String(cmd,1,cmd.length-1,java.nio.charset.StandardCharsets.UTF_8),prefix=text.substring(0,3),cli=text.substring(3),reply;
                if(cli.equals("get wifi.enabled"))reply="> "+(wifi?1:0);
                else if(cli.equals("get wifi.ssid"))reply="> "+ssid;
                else if(cli.equals("get wifi.pwd"))reply="> "+password;
                else if(cli.startsWith("set wifi.ssid ")){ssid=cli.substring(14);reply="> wifi.ssid is now "+ssid;}
                else if(cli.startsWith("set wifi.pwd ")){password=cli.substring(13);reply="> wifi.pwd updated";}
                else if(cli.startsWith("set wifi.enabled ")){wifi=cli.endsWith("1");reply="> wifi.enabled is now "+(wifi?1:0);}
                else throw new AssertionError("Unexpected CLI command");
                engine.receive(RadioCopyEngine.concat(new byte[]{29},(prefix+reply).getBytes(java.nio.charset.StandardCharsets.UTF_8)));break;
            case 19:engine.written(cmd,true);break;
            case 14:System.arraycopy(cmd,1,self,36,8);engine.receive(new byte[]{0});break;
            case 32:byte[] ch=cmd.clone();ch[0]=18;channels.put(ch[1]&255,ch);engine.receive(new byte[]{0});break;
            case 9:contacts.put(RadioCopyData.hex(cmd,1,32),cmd);engine.receive(new byte[]{0});break;
            case 11:System.arraycopy(cmd,1,self,48,10);info[80]=cmd[11];engine.receive(new byte[]{0});break;
            case 12:self[2]=cmd[1];engine.receive(new byte[]{0});break;
            case 38:self[47]=cmd[1];self[46]=cmd[2];self[45]=cmd[3];self[44]=cmd[4];engine.receive(new byte[]{0});break;
            default:throw new AssertionError("Unexpected MC command "+cmd[0]);
        }}}
        RadioCopyData read(){start();engine.read("MC",false,this::done);drain();check("".equals(error),"MC snapshot completes: "+error);return result;}
    }
    static void little(byte[] b,int at,long v){for(int i=0;i<4;i++)b[at+i]=(byte)(v>>>(8*i));}
    static byte[] marked(long id,String name,int mark,long heard){return RadioCopyEngine.concat(RadioCopyData.pick(node(id,name),1,2),new ProtoWire.Writer().varint(5,heard).varint(mark,1).build());}
    /** An nRF52 radio before firmware 2.8.0 holds 80 nodes, itself included, and crashes when all are favorites and one more comes. */
    static void room()throws Exception{
        check(NodeRoom.limit(9,"2.7.15.567b8ea",5)==80&&NodeRoom.limit(9,"2.8.0.47db0e3",5)==120&&NodeRoom.limit(9,"3.0.1",5)==120,"nRF52 by firmware");
        check(NodeRoom.limit(4,"2.7.15",5)==100&&NodeRoom.limit(4,"2.8.4",5)==120,"ESP32 by firmware");
        check(NodeRoom.limit(43,"2.7.15",5)==100&&NodeRoom.limit(43,"2.8.4",5)==100&&NodeRoom.limit(43,"2.7.15",180)==180,"ESP32-S3: safe number unless it already holds more");
        check(NodeRoom.limit(0,"",5)==80&&NodeRoom.limit(255,"2.7.0",5)==80&&NodeRoom.limit(255,"2.8.1",5)==100&&NodeRoom.limit(9,"custom",5)==80,"Unknown model or firmware: smallest limit");
        check(NodeRoom.free(9,"2.7.15",80,79)==0&&NodeRoom.free(9,"2.7.15",80,20)==49,"Kept nodes, itself and the reserve are taken off");
        Mt target=new Mt();target.hardware=9;target.nodes.clear();target.nodes.put(1L,node(1,"Own"));
        for(int i=0;i<20;i++)target.nodes.put(100L+i,marked(100+i,"Kept "+i,i==0?11:i==1?12:10,50));
        for(int i=0;i<59;i++)target.nodes.put(200L+i,marked(200+i,"Passing "+i,8,60));
        RadioCopyData before=target.read();check(before.room()==49&&before.replaced(49)==49,"Room next to 20 kept nodes");
        Mt from=new Mt();from.nodes.clear();for(int i=0;i<60;i++)from.nodes.put(1000L+i,marked(1000+i,"New "+i,i>=50?10:8,i));
        RadioCopyData source=from.read();source.id="!00000002";
        List<String> ranked=source.ranked(source.contacts.keySet());
        check(source.favorite(ranked.get(0))&&source.favorite(ranked.get(9))&&!source.favorite(ranked.get(10))&&ranked.get(0).equals("!00000423")&&ranked.get(10).equals("!00000419"),"Favorites first, then the most recently heard");
        try{source.plan(before,new HashSet<>(),new LinkedHashSet<>(ranked));throw new AssertionError("Radio overfilled");}catch(IllegalArgumentException expected){check(expected.getMessage().equals(RadioCopyData.NO_ROOM),"Too many nodes refused before any write");}
        RadioCopyData plan=source.plan(before,new HashSet<>(),new LinkedHashSet<>(ranked.subList(0,49)));check(plan.contacts.keySet().iterator().next().equals(ranked.get(0))&&plan.contacts.size()==49,"Favorites are sent first");
        for(int i=0;i<49;i++)target.nodes.remove(200L+i); // Firmware drops the oldest nodes that it does not keep.
        target.start();target.engine.apply(plan,target::done);target.drain();RadioCopyData after=target.read();
        check("".equals(target.error)&&target.nodes.size()==80&&plan.differences(after).isEmpty(),"Dropped passing nodes are not an error");check(after.room()==39,"The 39 copied nodes without a star leave their places replaceable");
        check(target.writes.lastIndexOf(66)<target.writes.indexOf(40)&&Collections.frequency(target.writes,40)==39,"Stars come off only after every node is added");
        int starred=0;for(String id:plan.contacts.keySet()){check(after.favorite(id)==source.favorite(id),"Star as on the source: "+id);if(after.favorite(id))starred++;}check(starred==10&&after.favorite("!00000066"),"Source favorites and earlier destination favorites keep the star");
        File saved=File.createTempFile("radio-copy-test",".rcp");RadioCopyData pending;try{plan.save(saved);pending=RadioCopyData.load(saved);}finally{saved.delete();}
        String unstarred=ranked.get(20),gone=ranked.get(21);long lostId=Long.parseLong(gone.substring(1),16),starId=Long.parseLong(unstarred.substring(1),16);
        byte[] lostNode=target.nodes.remove(lostId);target.nodes.put(starId,RadioCopyEngine.concat(target.nodes.get(starId),new ProtoWire.Writer().varint(10,1).build()));
        RadioCopyData cut=target.read(),left=pending.remaining(cut);check(pending.differences(cut).size()==2&&left.contacts.size()==1&&left.unstar().size()==2,"An interrupted copy knows the node and the stars still to do");
        target.start();target.engine.apply(left,target::done);target.drain();check("".equals(target.error)&&pending.differences(target.read()).isEmpty(),"And finishes them");
        source.retained.put(ranked.get(30),new byte[0]);Mt empty=new Mt();check(!source.plan(empty.read(),new HashSet<>(),new HashSet<>(ranked.subList(30,31))).unstar().contains(ranked.get(30)),"Unknown on an older backup: star stays");
        target.nodes.remove(105L);check(plan.differences(target.read()).size()==1,"A lost favorite is an error");
        RadioCopyData old=target.read();old.firmware="2.6.7";try{source.plan(old,new HashSet<>(),new HashSet<>(ranked.subList(55,56)));throw new AssertionError("Old firmware ignores nodes");}catch(IllegalArgumentException expected){check(expected.getMessage().contains("2.6.8"),"Firmware that ignores added nodes");}
    }
    static void restart(RadioCopyData plan){
        Mt lost=new Mt();lost.start();lost.engine.apply(plan,lost::done);check(!lost.engine.restarting()&&lost.engine.active(),"A drop before the commit is a failure");
        lost.omitCommitAck=true;lost.drain();check(lost.engine.active()&&lost.engine.committing,"Radio left before confirming the commit");
        check(lost.engine.restarting()&&"".equals(lost.error)&&!lost.engine.restarting(),"Expected restart, reported once");
    }
    /** The percentage starts at 0, never goes back, moves while the node list comes in, and ends near 100. */
    static void percentages(){
        Mt mt=new Mt();for(long i=10;i<90;i++)mt.nodes.put(i,node(i,"Node "+i));List<Integer> seen=new ArrayList<>();
        mt.start();mt.engine=new RadioCopyEngine(false,"!00000001",mt.tx::add,()->{if(mt.engine!=null)seen.add(mt.engine.percent());return 0;});
        check(mt.engine.percent()==-1,"Nothing runs yet");mt.engine.expected=81;mt.engine.read("MT",false,mt::done);mt.drain();
        check("".equals(mt.error)&&mt.engine.percent()==-1,"Ends");List<Integer> sorted=new ArrayList<>(seen);Collections.sort(sorted);
        check(seen.equals(sorted)&&seen.get(0)==0&&seen.get(seen.size()-1)>=90&&new HashSet<>(seen).size()>20,"Read percentages: "+seen);
        RadioCopyData before=mt.result,source=mt.result;RadioCopyData plan=new RadioCopyData();plan.id="!00000001";plan.firmware=before.firmware;
        for(long i=100;i<120;i++)plan.contacts.put(String.format("!%08x",i),RadioCopyData.mtContact(node(i,"New "+i)));
        seen.clear();mt.start();mt.engine=new RadioCopyEngine(false,"!00000001",mt.tx::add,()->{seen.add(mt.engine.percent());return 0;});mt.engine.apply(plan,mt::done);mt.drain();
        sorted=new ArrayList<>(seen);Collections.sort(sorted);check("".equals(mt.error)&&seen.equals(sorted)&&seen.get(seen.size()-1)>=90,"Copy percentages: "+seen);
    }
    /** A copied node is its number and key. Names shortened by Meshtastic 2.8 pass silently; other names are listed, not refused. */
    static void longNames(){
        String greek="Σταθμός Θεσσαλονίκης",flag="🔱PASIXERA 18SV8295🇬🇷";RadioCopyData plan=new RadioCopyData(),radio=new RadioCopyData();plan.id=radio.id="!00000001";
        plan.contacts.put("!00000003",RadioCopyData.mtContact(node(3,greek)));
        for(String kept:new String[]{greek,"Σταθμός Θεσ","Σταθμός Θεσ??","Σταθμός Θεσ\uFFFD"}){radio.contacts.put("!00000003",RadioCopyData.mtContact(node(3,kept)));check(plan.differences(radio).isEmpty()&&plan.renamed(radio).isEmpty(),"Accepted: "+kept);}
        for(int cut=20;cut<29;cut++)check(RadioCopyData.shortened(flag,new String(Arrays.copyOf(flag.getBytes(java.nio.charset.StandardCharsets.UTF_8),cut),java.nio.charset.StandardCharsets.UTF_8)),"Cut inside a flag at "+cut);
        for(String other:new String[]{"Σταθμός","Κάποιος Άλλος",""}){radio.contacts.put("!00000003",RadioCopyData.mtContact(node(3,other)));
            check(plan.differences(radio).isEmpty()&&plan.renamed(radio).equals(Arrays.asList(greek+" → "+(other.isEmpty()?"—":other)+" · !00000003")),"Listed: "+other+plan.renamed(radio));}
        byte[] key=new byte[32];key[0]=1;radio.contacts.put("!00000003",new ProtoWire.Writer().varint(1,3).bytes(2,new ProtoWire.Writer().bytes(1,"!00000003".getBytes()).bytes(2,"Σταθμός Θεσ".getBytes()).bytes(8,key).build()).build());
        check(plan.differences(radio).size()==1&&plan.problem("!00000003",radio).contains("key"),"Another key is never accepted");
        radio.contacts.clear();check(plan.problem("!00000003",radio).equals("Not on the radio."),"Missing");radio.retained.put("!00000003",new byte[0]);check(plan.problem("!00000003",radio).contains("no details"),"Held without details");
    }
    public static void main(String[] args)throws Exception{
        percentages();longNames();
        Mt mt=new Mt();RadioCopyData before=mt.read(),source=mt.read();source.id="!00000002";
        source.values.put("c0",new ProtoWire.Writer().varint(1,5).varint(4,99).varint(9,1).varint(99,666).build());
        source.values.put("ch0",ch(0,"NewPrimary",1));source.contacts.put("!00000003",RadioCopyData.mtContact(node(3,"Needed")));
        RadioCopyData plan=source.plan(before,new LinkedHashSet<>(Arrays.asList(RadioCopyData.CHANNELS,RadioCopyData.BEHAVIOUR)),new LinkedHashSet<>(source.contacts.keySet()));
        check(n(plan.values.get("c0"),1)==5,"Role copied");check(n(plan.values.get("c0"),4)==0&&n(plan.values.get("c0"),9)==0,"Pins/managed mode excluded");check(n(plan.values.get("c0"),99)==123,"Destination unknown fields preserved");check(plan.contacts.size()==1,"Existing contacts skipped");check(n(plan.contacts.values().iterator().next(),5)==0,"No heard timestamp copied");
        mt.start();mt.engine.apply(plan,mt::done);mt.drain();check("".equals(mt.error),"MT copy acknowledged");check(mt.engine.committing&&mt.writes.get(0)==64&&!mt.writes.contains(66)&&mt.writes.get(mt.writes.size()-1)==65,"MT settings and channels go first and commit; nodes wait for the restart");
        RadioCopyData restarted=mt.read(),rest=plan.remaining(restarted);check(rest.contacts.size()==1&&rest.values.isEmpty()&&plan.differences(restarted).size()==1,"After the restart only the node is left");
        mt.writes.clear();mt.start();mt.engine.apply(rest,mt::done);mt.drain();check("".equals(mt.error)&&!mt.engine.committing&&mt.writes.equals(Arrays.asList(66)),"Remaining node added without another restart");
        check(plan.differences(mt.read()).isEmpty(),"MT persisted read-back matches");
        RadioCopyData mismatch=mt.read();mismatch.mc=true;try{source.plan(mismatch,new HashSet<>(),new HashSet<>());throw new AssertionError("Mixed family accepted");}catch(IllegalArgumentException expected){checks++;}
        mismatch.mc=false;mismatch.firmware="other";check(!source.categories(mismatch).contains(RadioCopyData.BEHAVIOUR)&&source.categories(mismatch).contains(RadioCopyData.CHANNELS),"Hardware/firmware capability gating");
        File file=File.createTempFile("radio-copy-test", ".rcp");try{plan.save(file);check(RadioCopyData.load(file).retained.keySet().equals(plan.retained.keySet())&&Arrays.equals(RadioCopyData.load(file).values.get("ch0"),plan.values.get("ch0")),"Durable snapshot roundtrip");}finally{file.delete();}
        mt.start();mt.engine.apply(plan,mt::done);mt.omitAck=true;mt.drain();mt.clock[0]=40000;mt.engine.tick();check(mt.error.contains("timed out")&&!mt.engine.active()&&mt.tx.isEmpty(),"Timeout stops without replay");
        Mt correlation=new Mt();correlation.start();correlation.engine.read("MT",true,correlation::done);byte[] request=correlation.tx.peek();byte[] unrelated=new ProtoWire.Writer().bytes(2,new ProtoWire.Writer().fixed32(1,99).bytes(4,new ProtoWire.Writer().varint(1,1).bytes(2,"chat".getBytes()).build()).build()).build();check(!correlation.engine.receive(unrelated),"Unrelated chat is not swallowed");
        byte[] wrong=correlation.response(request,6,new ProtoWire.Writer().bytes(13,new byte[0]).build());wrong= new ProtoWire.Writer().bytes(2,RadioCopyData.merge(b(wrong,2),new ProtoWire.Writer().fixed32(1,99).build(),new int[]{1})).build();correlation.engine.receive(wrong);check(correlation.tx.size()==1,"Wrong-source admin response ignored");
        Mc mc=new Mc();RadioCopyData mcBefore=mc.read(),mcSource=mc.read();mcSource.id="source";byte[] contact=RadioCopyData.mcContact(mcContact(8,"Rescue"));String id=RadioCopyData.hex(contact,1,32);mcSource.contacts.put(id,contact);mcSource.values.get("ch0")[2]='A';
        check(contact[35]==(byte)255&&contact[34]==0&&contact[36]==0&&contact[132]==0,"MC paths, flags, advert time stripped");
        RadioCopyData mcPlan=mcSource.plan(mcBefore,new HashSet<>(Arrays.asList(RadioCopyData.CHANNELS,RadioCopyData.LORA,RadioCopyData.BEHAVIOUR)),new HashSet<>(Arrays.asList(id)));
        mc.start();mc.engine.apply(mcPlan,mc::done);mc.drain();check("".equals(mc.error),"MC writes acknowledged");check(mcPlan.differences(mc.read()).isEmpty(),"MC read-back verifies contacts and settings");
        mcBefore.capacity=0;try{mcSource.plan(mcBefore,new HashSet<>(),new HashSet<>(Arrays.asList(id)));throw new AssertionError("Capacity exceeded");}catch(IllegalArgumentException expected){checks++;}
        Mc network=new Mc();network.info[1]=14;RadioCopyData wifiBefore=network.read(),wifiSource=network.read();wifiSource.id="wifi-source";
        wifiSource.values.put("wifi",new ProtoWire.Writer().varint(1,1).bytes(3,"New WiFi".getBytes()).bytes(4,"new-password".getBytes()).build());
        RadioCopyData wifiPlan=wifiSource.plan(wifiBefore,new HashSet<>(Arrays.asList(RadioCopyData.NETWORK)),new HashSet<>());
        network.start();network.engine.apply(wifiPlan,network::done);network.drain();check("".equals(network.error)&&network.engine.committing,"WiFi restart keeps verification pending");check(wifiPlan.differences(network.read()).isEmpty(),"MC WiFi read-back verifies credentials");
        RadioCopyData lost=network.read();wifiPlan.retained.put("missing",new byte[0]);check(!wifiPlan.differences(lost).isEmpty(),"Evicted previous contacts cannot pass verification");
        Mt failed=new Mt();failed.start();failed.engine.apply(plan,failed::done);byte[] first=failed.tx.remove();failed.engine.receive(failed.response(first,5,new ProtoWire.Writer().varint(3,3).build()));check(!failed.engine.active()&&failed.tx.isEmpty()&&failed.error.contains("rejected"),"Rejected authorization performs no writes");
        room();restart(plan);
        System.out.println("RadioCopySmoke: "+checks+" checks passed");
    }
}
