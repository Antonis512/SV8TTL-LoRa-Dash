package org.overmesh.android;
public final class ReceptionSettingsSmoke {
 static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
 public static void main(String[] args){
  long now=1800000000L,since=now-60;
  String custom="869.500 MHz · BW 125 kHz · SF9 · CR4/5";
  check(ReceptionSettings.observed(custom,2,2,since,now-2*86400,now).isEmpty(),"Days-old cached reception cannot inherit today's settings");
  check(ReceptionSettings.observed(custom,2,2,since,since-1,now).isEmpty(),"Before settings change stays unknown");
  check(ReceptionSettings.observed(custom,2,2,since,since,now).equals(custom),"Reception at known settings start");
  check(ReceptionSettings.observed(custom,2,2,since,now,now).equals(custom),"Fresh reception records custom settings");
  check(ReceptionSettings.observed(custom,3,2,since,now,now).isEmpty(),"Reconnect cannot reuse unconfirmed settings");
  check(ReceptionSettings.observed(custom,2,2,since,now+1,now).isEmpty(),"Future report cannot be attributed");
  check(ReceptionSettings.observed(custom,2,2,0,now,now).isEmpty(),"Unknown settings interval cannot be attributed");
  check(ReceptionSettings.observed(custom,2,2,since,0,now).isEmpty(),"Undated report cannot be attributed");
  check(ReceptionSettings.signalObserved("Long Fast",2,2,since,0,now).equals("Long Fast"),"Undated signal uses its displayed phone receipt time and confirmed receiving preset");
  check(ReceptionSettings.signalObserved("Long Fast",3,2,since,0,now).isEmpty(),"Undated signal cannot reuse settings from a previous connection");
  check(ReceptionSettings.signalObserved("Long Fast",2,2,0,0,now).isEmpty(),"Undated signal still requires confirmed settings");
  check(ReceptionSettings.signalObserved("Long Fast",2,2,since,since-1,now).isEmpty(),"Dated old signal must not inherit current preset");
  check(ReceptionSettings.signalObserved("Long Fast",2,2,since,now+1,now).isEmpty(),"Future signal remains unknown");
  check(ReceptionSettings.signalObserved("Long Fast",2,2,since,now,now).equals("Long Fast"),"Fresh dated signal retains receiving preset");
  System.out.println("ReceptionSettingsSmoke: 14 checks passed");
 }
}
