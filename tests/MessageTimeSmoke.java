package org.overmesh.android;
public class MessageTimeSmoke {
 static void check(boolean x,String why){if(!x)throw new AssertionError(why);}
 public static void main(String[] args){
  long now=1797760000L,earlier=now-3600,later=now+60;
  check(MessageTime.incoming(earlier,now,0)==earlier,"A radio time is kept");
  check(MessageTime.incoming(0,now,0)==now,"No radio time: the phone's time, not the start of history");
  check(MessageTime.incoming(5000,now,0)==now,"An uptime count is not a time");
  check(MessageTime.incoming(0,now,later)==later,"A reply never sorts before the message it answers");
  check(MessageTime.incoming(earlier,now,earlier-60)==earlier,"An older replied-to message changes nothing");
  check(MessageTime.incoming(earlier,now,0)==earlier&&MessageTime.incoming(earlier,now,earlier+5)==earlier+5,"Clock skew: reply moved after its message");
  System.out.println("Message time checks passed: radio time kept, missing time uses phone time, replies after their message");
 }
}
