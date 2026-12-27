package org.overmesh.android;

import android.content.SharedPreferences;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;

public final class RequestTimeoutsSmoke {
    private static void check(boolean ok,String what) {if(!ok)throw new AssertionError(what);}
    public static void main(String[] args) {
        Map<String,Object> saved=new HashMap<>();
        SharedPreferences prefs=(SharedPreferences)Proxy.newProxyInstance(RequestTimeoutsSmoke.class.getClassLoader(),new Class<?>[]{SharedPreferences.class},(proxy,method,values)->{
            if(method.getName().equals("getInt"))return saved.getOrDefault((String)values[0],values[1]);
            throw new UnsupportedOperationException(method.getName());
        });
        for(String kind:RequestTimeouts.KINDS)
            check(RequestTimeouts.seconds(prefs,kind)==(kind.equals("mtping")?15:45),"Default for "+kind);
        saved.put(RequestTimeouts.key("mcping"),70);
        check(RequestTimeouts.seconds(prefs,"mcping")==70&&RequestTimeouts.seconds(prefs,"mtping")==15,"Changing MC Ping leaves MT Ping alone");
        saved.clear();
        saved.put("request_timeout_trace",60);
        check(RequestTimeouts.seconds(prefs,"trace")==60&&RequestTimeouts.seconds(prefs,"req")==45,"A saved value is kept");
        saved.put("request_timeout_ping",90);
        check(RequestTimeouts.seconds(prefs,"mtping")==90&&RequestTimeouts.seconds(prefs,"mcping")==90,"The former shared Ping value still applies to both");
        saved.put(RequestTimeouts.key("mtping"),20);
        check(RequestTimeouts.seconds(prefs,"mtping")==20&&RequestTimeouts.seconds(prefs,"mcping")==90,"A new MT Ping value replaces only its own");
        saved.put(RequestTimeouts.key("signal"),9999);
        check(RequestTimeouts.seconds(prefs,"signal")==600,"Out-of-range value is limited");
        System.out.println("Request timeout defaults and saved values passed");
    }
}
