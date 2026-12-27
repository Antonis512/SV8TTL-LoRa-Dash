package org.overmesh.android;

import android.content.SharedPreferences;
import java.util.Arrays;
import java.util.List;

/** Seconds to wait for a reply, per request type. A value the user saved always wins over the default. */
final class RequestTimeouts {
    static final List<String> KINDS=Arrays.asList("signal","mtping","mcping","trace","req","pos");
    static final int MIN=5,MAX=600;
    /** One setting for both pings up to 0.11.12; only read now, so a value chosen there still applies. */
    private static final String SHARED_PING="request_timeout_ping";

    private RequestTimeouts() {}

    static String key(String kind) {return "request_timeout_"+kind;}

    static int seconds(SharedPreferences saved,String kind) {
        int fallback="mtping".equals(kind)?15:45;
        if(kind.endsWith("ping"))fallback=saved.getInt(SHARED_PING,fallback);
        return Math.max(MIN,Math.min(MAX,saved.getInt(key(kind),fallback)));
    }
}
