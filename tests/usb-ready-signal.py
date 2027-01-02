"""The real UsbRadio against a stand-in port that, like an nRF52 radio, sends nothing until DTR is on.

Needs a JDK 21 (JAVA_HOME or on PATH) and the jars of the Java tests: run `npm test -- java` once first.
"""
import os, shutil, subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'build' / 'usb-ready-signal'
HOME = os.environ.get('JAVA_HOME')
tool = lambda name: str(Path(HOME) / 'bin' / name) if HOME else name
USB = 'com/hoho/android/usbserial/driver/'
PKG = 'package com.hoho.android.usbserial.driver; '

sources = {
'android/content/Context.java': 'package android.content; public class Context {public static final String USB_SERVICE="usb";public Object getSystemService(String n){return new android.hardware.usb.UsbManager();}}',
'android/hardware/usb/UsbManager.java': 'package android.hardware.usb; public class UsbManager {public boolean hasPermission(UsbDevice d){return true;}public UsbDeviceConnection openDevice(UsbDevice d){return new UsbDeviceConnection();}}',
'android/hardware/usb/UsbDevice.java': 'package android.hardware.usb; public class UsbDevice {}',
'android/hardware/usb/UsbDeviceConnection.java': 'package android.hardware.usb; public class UsbDeviceConnection {}',
USB + 'UsbSerialPort.java': PKG + '''import java.io.IOException; public interface UsbSerialPort {int STOPBITS_1=1,PARITY_NONE=0;
 void open(android.hardware.usb.UsbDeviceConnection c)throws IOException;void setParameters(int b,int d,int s,int p)throws IOException;void setDTR(boolean on)throws IOException;void setRTS(boolean on)throws IOException;
 int read(byte[] b,int t)throws IOException;void write(byte[] b,int t)throws IOException;void close()throws IOException;}''',
USB + 'UsbSerialDriver.java': PKG + 'public interface UsbSerialDriver {android.hardware.usb.UsbDevice getDevice();java.util.List<UsbSerialPort> getPorts();}',
USB + 'UsbSerialProber.java': PKG + 'public class UsbSerialProber {public static UsbSerialProber getDefaultProber(){return new UsbSerialProber();}public java.util.List<UsbSerialDriver> findAllDrivers(android.hardware.usb.UsbManager m){return java.util.List.of();}}',
'org/overmesh/android/Main.java': '''package org.overmesh.android; import com.hoho.android.usbserial.driver.*; import java.io.IOException; import java.util.*; import java.util.concurrent.*;
public class Main {
 static class Port implements UsbSerialPort {
  final List<String> calls=Collections.synchronizedList(new ArrayList<>());final BlockingQueue<byte[]> out=new LinkedBlockingQueue<>();volatile boolean dtr;final boolean noLines;
  Port(boolean noLines){this.noLines=noLines;dtr=noLines;}
  public void open(android.hardware.usb.UsbDeviceConnection c){calls.add("open");}public void setParameters(int b,int d,int s,int p){calls.add("parameters");}
  public void setDTR(boolean on){if(noLines)throw new UnsupportedOperationException();calls.add("DTR "+on);dtr=on;}
  public void setRTS(boolean on)throws IOException{if(noLines)throw new IOException("no lines");calls.add("RTS "+on);}
  public int read(byte[] b,int t){try{byte[] m=out.poll(20,TimeUnit.MILLISECONDS);if(m==null)return 0;System.arraycopy(m,0,b,0,m.length);return m.length;}catch(InterruptedException e){return 0;}}
  // my_info with node number 7, framed; dropped while the host is not ready.
  public void write(byte[] b,int t){if(dtr&&b[0]==(byte)0x94)out.add(new byte[]{(byte)0x94,(byte)0xc3,0,4,0x1a,2,8,7});}
  public void close(){calls.add("close");}
 }
 static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);}
 static void run(Port port,List<String> expected)throws Exception{
  CountDownLatch ready=new CountDownLatch(1);List<String> status=Collections.synchronizedList(new ArrayList<>());
  UsbRadio radio=new UsbRadio(new android.content.Context(),false,new UsbRadio.Listener(){public void ready(){ready.countDown();}public void received(byte[] b){}public void status(String s){status.add(s);}});
  radio.connect(new UsbSerialDriver(){public android.hardware.usb.UsbDevice getDevice(){return new android.hardware.usb.UsbDevice();}public List<UsbSerialPort> getPorts(){return List.of(port);}});
  check(ready.await(5,TimeUnit.SECONDS),"Radio answers over USB: "+status);radio.close();check(port.calls.equals(expected),"Order of the signals: "+port.calls);
 }
 public static void main(String[] a)throws Exception{
  // Never RTS without DTR: that combination restarts ESP32 boards.
  run(new Port(false),List.of("open","parameters","DTR true","RTS true","RTS false","DTR false","close"));
  run(new Port(true),List.of("open","parameters","close"));
  System.out.println("USB: the ready signal is sent in the safe order, and ports without it still work");System.exit(0);
 }}''',
}
shutil.rmtree(OUT, ignore_errors=True)
files = []
for name, text in sources.items():
    file = OUT / 'src' / name
    file.parent.mkdir(parents=True, exist_ok=True)
    file.write_text(text, encoding='utf-8')
    files.append(str(file))
app = OUT / 'app' / 'org' / 'overmesh' / 'android'
app.mkdir(parents=True)
for file in (ROOT / 'src' / 'main' / 'java').glob('*.java'):
    shutil.copy(file, app / file.name)
# The stand-ins come before Android's own classes.
jars = list((ROOT / 'build' / 'test-deps').glob('*.jar'))
classes = OUT / 'classes'
subprocess.run([tool('javac'), '-nowarn', '-encoding', 'UTF-8', '-d', str(classes), '-cp', os.pathsep.join(map(str, jars)),
                '-sourcepath', str(OUT / 'app'), *files, str(app / 'RadioProtocol.java'), str(app / 'UsbRadio.java')], check=True)
subprocess.run([tool('java'), '-cp', os.pathsep.join(map(str, [classes, *jars])), 'org.overmesh.android.Main'], check=True)
