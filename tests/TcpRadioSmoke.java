package org.overmesh.android;

import java.net.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public class TcpRadioSmoke {
    static void check(boolean value,String why){if(!value)throw new AssertionError(why);}
    static final class Events implements TcpRadio.Listener {
        final BlockingQueue<String> states=new LinkedBlockingQueue<>();
        final BlockingQueue<byte[]> packets=new LinkedBlockingQueue<>();
        volatile byte[] writtenPacket;
        public void ready(){states.add("ready");}
        public void received(byte[] bytes){packets.add(bytes);}
        public void written(byte[] bytes,boolean success,String reason){writtenPacket=bytes;states.add(success?"written":"write failed");}
        public void failed(String reason){states.add("failed");}
        void expect(String state)throws Exception{check(state.equals(states.poll(5,TimeUnit.SECONDS)),"Expected "+state);}
    }
    static byte[] read(InputStream in,int length)throws Exception{
        byte[] bytes=in.readNBytes(length);check(bytes.length==length,"Complete frame");return bytes;
    }
    static void invalid(String host,int port){try{new TcpEndpoint(host,port);throw new AssertionError("Accepted invalid endpoint");}catch(IllegalArgumentException expected){}}
    public static void main(String[] args)throws Exception{
        for(String host:new String[]{"127.0.0.1","radio.local","::1","[2001:db8::1]"}){
            TcpEndpoint endpoint=new TcpEndpoint(host,4403);
            check(TcpEndpoint.parse(endpoint.address()).address().equals(endpoint.address()),"Endpoint round trip");
        }
        invalid("",4403);invalid("https://radio",4403);invalid("radio/path",4403);invalid("radio",0);invalid("radio",65536);invalid("radio name",5000);
        Events mtEvents=new Events(),mcEvents=new Events();
        TcpRadio mt=new TcpRadio(false,mtEvents),mc=new TcpRadio(true,mcEvents);
        try(ServerSocket mtServer=new ServerSocket(0);ServerSocket mcServer=new ServerSocket(0)){
            mtServer.setSoTimeout(5000);mcServer.setSoTimeout(5000);
            mt.connect(new TcpEndpoint("127.0.0.1",mtServer.getLocalPort()));
            mc.connect(new TcpEndpoint("127.0.0.1",mcServer.getLocalPort()));
            try(Socket mtPeer=mtServer.accept();Socket mcPeer=mcServer.accept()){
                mtPeer.setSoTimeout(5000);mcPeer.setSoTimeout(5000);
                mtEvents.expect("ready");mcEvents.expect("ready");
                byte[] payload={5,12,34,56};
                mt.send(payload);mc.send(payload);
                check(Arrays.equals(read(mtPeer.getInputStream(),8),new byte[]{(byte)0x94,(byte)0xc3,0,4,5,12,34,56}),"MT framing");
                check(Arrays.equals(read(mcPeer.getInputStream(),7),new byte[]{0x3c,4,0,5,12,34,56}),"MC framing");
                mtEvents.expect("written");mcEvents.expect("written");
                check(mtEvents.writtenPacket==payload&&mcEvents.writtenPacket==payload,"Write callbacks preserve the session tracking token");
                // Force the parser to encounter every possible split, then coalesced frames.
                for(boolean core:new boolean[]{false,true}){
                    Socket peer=core?mcPeer:mtPeer;Events events=core?mcEvents:mtEvents;
                    byte[] frame=core?new byte[]{0x3e,4,0,5,12,34,56}:new byte[]{(byte)0x94,(byte)0xc3,0,4,5,12,34,56};
                    SerialFraming parser=new SerialFraming(core?SerialFraming.Kind.MESHCORE:SerialFraming.Kind.MESHTASTIC);
                    for(int split=1;split<frame.length;split++){
                        List<byte[]> got=new ArrayList<>();parser.feed(Arrays.copyOfRange(frame,0,split),got::add);check(got.isEmpty(),"Incomplete frame held");
                        parser.feed(Arrays.copyOfRange(frame,split,frame.length),got::add);check(got.size()==1&&Arrays.equals(got.get(0),payload),"Split frame reconstructed");
                    }
                    ByteArrayOutputStream batch=new ByteArrayOutputStream();batch.write(frame);batch.write(frame);
                    peer.getOutputStream().write(batch.toByteArray());
                    check(Arrays.equals(events.packets.poll(5,TimeUnit.SECONDS),payload),"First received packet");
                    check(Arrays.equals(events.packets.poll(5,TimeUnit.SECONDS),payload),"Second received packet");
                }
                mtPeer.close();mtEvents.expect("failed");
                mc.send(new byte[]{1});check(read(mcPeer.getInputStream(),4)[3]==1,"MC survives MT disconnect");mcEvents.expect("written");
                mc.close();check(mcPeer.getInputStream().read()==-1,"Manual close closes socket");
                check(mcEvents.states.poll(150,TimeUnit.MILLISECONDS)==null,"No failure callback after intentional close");
            }
            // Reconnection uses a fresh transport and parser.
            Events again=new Events();TcpRadio reconnect=new TcpRadio(false,again);
            try{reconnect.connect(new TcpEndpoint("127.0.0.1",mtServer.getLocalPort()));try(Socket peer=mtServer.accept()){again.expect("ready");}}finally{reconnect.close();}
        }finally{mt.close();mc.close();}
        int unused;try(ServerSocket server=new ServerSocket(0)){unused=server.getLocalPort();}
        Events refused=new Events();TcpRadio bad=new TcpRadio(false,refused);
        try{bad.connect(new TcpEndpoint("127.0.0.1",unused));refused.expect("failed");}finally{bad.close();}
        System.out.println("TCP endpoint, framing, simultaneous sessions, EOF, close, reconnect and refusal checks passed");
    }
}
