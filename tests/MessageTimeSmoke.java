package org.overmesh.android;
public class MessageTimeSmoke {
 static void check(boolean x,String why){if(!x)throw new AssertionError(why);}
 public static void main(String[] args){
  long now=1797760000L,earlier=now-3600,later=now+60;
  check(MessageTime.incoming(now-30,now,0,true)==now-30,"A live radio time close to the phone's is kept");
  check(MessageTime.incoming(earlier,now,0,false)==earlier,"A queued message keeps its radio time");
  check(MessageTime.incoming(earlier,now,0,true)==now,"A live packet with a radio clock an hour off takes the phone's time");
  check(MessageTime.incoming(now+7200,now,0,true)==now,"A radio clock ahead is not trusted either");
  check(MessageTime.incoming(0,now,0,true)==now&&MessageTime.incoming(0,now,0,false)==now,"No radio time: the phone's time, not the start of history");
  check(MessageTime.incoming(5000,now,0,false)==now,"An uptime count is not a time");
  check(MessageTime.incoming(0,now,later,true)==later,"A reply never sorts before the message it answers");
  check(MessageTime.incoming(earlier,now,earlier-60,false)==earlier,"An older replied-to message changes nothing");
  check(MessageTime.incoming(earlier,now,earlier+5,false)==earlier+5,"Clock skew: reply moved after its message");
  System.out.println("Message time checks passed: radio time kept when sane, missing or wrong time uses phone time, replies after their message");
 }
}
