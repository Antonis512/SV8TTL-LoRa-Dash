package org.overmesh.android;
import java.util.*;
/** The multi-packet transfer of the Meshtastic ATAK plugin: blocks, seeds, decoding, acks. */
public class AtakFountainSmoke {
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 public static void main(String[] args){
  check(AtakFountain.seed(0x123456,0)==((0x123456*31337)&0xFFFF)&&AtakFountain.seed(5,2)==((5*31337+2*7919)&0xFFFF),"seeds");
  double[] cdf=AtakFountain.robustSoliton(10);check(Math.abs(cdf[10]-1)<1e-12&&cdf[1]>0&&cdf[1]<cdf[2],"distribution");
  check(AtakFountain.firstSend(3)==5&&AtakFountain.firstSend(20)==25&&AtakFountain.firstSend(100)==115,"overhead");
  Random r=new Random(7);
  for(int size:new int[]{150,214,600,2000,9000}){
   byte[] data=new byte[size];r.nextBytes(data);byte[] typed=AtakFountain.typed(AtakFountain.TYPE_COT,data);
   int k=AtakFountain.blocks(typed.length),id=0xABCDEF;
   // In order, with the usual extra packets: decodes.
   AtakFountain.Receiver rx=new AtakFountain.Receiver();byte[] out=null;int used=0;
   for(int i=0;i<AtakFountain.firstSend(k)+3*k&&out==null;i++){byte[] p=AtakFountain.packet(typed,id,i);check(p.length==11+214&&AtakFountain.isFountain(p)&&AtakFountain.transferId(p)==id,"header");out=rx.accept("!a",p,1000);used=i+1;}
   check(out!=null&&Arrays.equals(out,typed),"decoded "+size+" with "+used+" packets for K="+k);
   check(rx.accept("!a",AtakFountain.packet(typed,id,used),1000)==null,"late packet ignored");
   // Losing the first packets and some others still decodes with more packets.
   AtakFountain.Receiver lossy=new AtakFountain.Receiver();out=null;
   for(int i=0;i<10*k+20&&out==null;i++){if(i%3==0)continue;out=lossy.accept("!b",AtakFountain.packet(typed,id,i),1000);}
   check(out!=null&&Arrays.equals(out,typed),"decoded with loss "+size);
  }
  // The first packet holds exactly the first... one block.
  check(AtakFountain.indices(AtakFountain.seed(9,0),20,true).length==1,"first packet degree 1");
  for(int i=1;i<200;i++){int[] ix=AtakFountain.indices(AtakFountain.seed(9,i),20,false);check(ix.length>=1&&ix.length<=20,"degree");for(int j=1;j<ix.length;j++)check(ix[j]>ix[j-1],"sorted distinct");}
  byte[] ack=AtakFountain.ack(0x010203,AtakFountain.NEED_MORE,4,6,AtakFountain.hash(new byte[]{1}));
  check(ack.length==19&&AtakFountain.isAck(ack)&&AtakFountain.transferId(ack)==0x010203&&AtakFountain.needed(ack)==6,"ack");
  check(new AtakFountain.Receiver().accept("!a",ack,0)==null,"ack is not data");
  check(new AtakFountain.Receiver().accept("!a","hello".getBytes(),0)==null,"other payload");
  // A mark with the longest name and description the app allows fits MAX_MARK_BLOCKS and comes back whole.
  StringBuilder note=new StringBuilder();Random words=new Random(3);
  while(note.length()<500)note.append(Integer.toString(words.nextInt(1<<30),36)).append(' ');
  String description=note.substring(0,500),title="Checkpoint "+"ΑΒΓΔ".repeat(20);
  byte[] cot=CotMarker.compress(CotMarker.event(CotMarker.uid("!1234abcd","s1"),"friendly-medical",38.1,23.7,title,description,1700000000000L,0));
  check(cot.length>CotMarker.MAX_BYTES&&AtakFountain.blocks(cot.length+1)<=AtakFountain.MAX_MARK_BLOCKS,"long mark needs parts, within limit: "+cot.length);
  byte[] typed=AtakFountain.typed(AtakFountain.TYPE_COT,cot);AtakFountain.Receiver rx=new AtakFountain.Receiver();byte[] got=null;
  for(int i=0;i<AtakFountain.firstSend(AtakFountain.blocks(typed.length))+20&&got==null;i++)got=rx.accept("!c",AtakFountain.packet(typed,0x777,i),1000);
  check(got!=null&&got[0]==AtakFountain.TYPE_COT,"long mark decoded");
  CotMarker.Event event=CotMarker.parse(Arrays.copyOfRange(got,1,got.length));
  check(event!=null&&event.note.equals(description)&&event.title.equals(title),"long mark text kept whole");
  System.out.println("ATAK multi-packet transfer: seeds, distribution, encode/decode with loss and acks passed");
 }
}
