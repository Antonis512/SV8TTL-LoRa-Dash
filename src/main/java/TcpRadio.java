package org.overmesh.android;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.Arrays;
import java.util.concurrent.*;

/** One connection per instance; callbacks are dispatched to the UI by RadioSession. */
final class TcpRadio {
    interface Listener {
        void ready(); void received(byte[] bytes);
        void written(byte[] bytes,boolean success,String reason);
        void failed(String reason);
    }
    private final Listener listener;
    private final SerialFraming framing;
    private final Socket socket=new Socket();
    private final ExecutorService writer=Executors.newSingleThreadExecutor();
    private final ScheduledExecutorService timer=Executors.newSingleThreadScheduledExecutor();
    private boolean closed;
    private boolean connected;
    TcpRadio(boolean meshcore,Listener listener){
        this.listener=listener;
        framing=new SerialFraming(meshcore?SerialFraming.Kind.MESHCORE:SerialFraming.Kind.MESHTASTIC);
    }
    void connect(TcpEndpoint endpoint){
        ScheduledFuture<?> deadline=timer.schedule(()->{synchronized(this){if(!connected)fail("TCP connection timed out");}},12,TimeUnit.SECONDS);
        new Thread(()->{
            try {
                socket.connect(new InetSocketAddress(endpoint.host,endpoint.port),10000);
                socket.setTcpNoDelay(true);socket.setKeepAlive(true);
                synchronized(this){if(closed)return;connected=true;deadline.cancel(false);listener.ready();}
                byte[] buffer=new byte[2048];int count;
                while((count=socket.getInputStream().read(buffer))!=-1){
                    byte[] chunk=Arrays.copyOf(buffer,count);
                    synchronized(this){if(closed)return;framing.feed(chunk,listener::received);}
                }
                fail("TCP disconnected: remote endpoint closed the connection");
            }catch(Exception error){fail("TCP disconnected: "+error.getMessage());}
        },"LoRa TCP reader").start();
    }
    synchronized void send(byte[] payload){
        if(closed){listener.written(payload,false,"TCP disconnected");return;}
        byte[] copy=payload.clone();
        writer.execute(()->{
            ScheduledFuture<?> deadline;
            synchronized(this){if(closed)return;deadline=timer.schedule(()->fail("TCP disconnected: write timed out"),10,TimeUnit.SECONDS);}
            try {
                socket.getOutputStream().write(framing.encode(copy));
                synchronized(this){if(!closed)listener.written(payload,true,"");}
            }catch(Exception error){
                synchronized(this){if(!closed)listener.written(payload,false,"TCP write failed: "+error.getMessage());}
                fail("TCP disconnected: write failed: "+error.getMessage());
            }finally{deadline.cancel(false);}
        });
    }
    private synchronized void fail(String reason){if(closed)return;close();listener.failed(reason);}
    synchronized void close(){
        if(closed)return;closed=true;
        try{socket.close();}catch(IOException ignored){}
        writer.shutdownNow();timer.shutdownNow();
    }
}
