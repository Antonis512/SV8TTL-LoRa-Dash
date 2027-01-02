package org.overmesh.android;

import java.util.*;

/**
 * How many nodes a Meshtastic radio can hold, itself included. The radio reports its model, firmware and current nodes,
 * but not this limit, so it is worked out from the firmware's own limits (MAX_NUM_NODES, checked in 2.6.8 to 2.8.4).
 * Every doubt goes to the smaller number: before 2.8.0 a radio whose whole list is favorites crashes on the next node.
 */
final class NodeRoom {
    private static final Set<Integer> NRF52=new HashSet<>(Arrays.asList(7,9,18,21,22,29,33,36,63,69,71,84,88,89,93,94,95,96,99,100,101,105,108,109,115,117,119,120,127,128,130,133,135,136,139,142,144,151,152));
    private static final Set<Integer> ESP32_RP2040=new HashSet<>(Arrays.asList(1,2,3,4,5,6,8,10,11,13,14,15,17,25,26,30,39,41,42,47,53,64,83,111,143));
    // Room for 100, 200 or 250 nodes depending on flash size, which the radio does not report.
    private static final Set<Integer> ESP32_S3=new HashSet<>(Arrays.asList(12,16,31,43,44,48,49,50,51,52,57,58,59,61,66,67,68,70,81,90,97,102,103,106,107,110,112,113,114,116,122,123,124,125,129,131,132,134,137,140,141,145,146,148,149,153,154));
    private NodeRoom(){}
    /** held: nodes the radio reports now, itself included. A radio already holding more clearly has room for them. */
    static int limit(int model,String firmware,int held){
        int limit;
        if(since28(firmware))limit=NRF52.contains(model)||ESP32_RP2040.contains(model)?120:100;
        else limit=ESP32_RP2040.contains(model)||ESP32_S3.contains(model)?100:80;
        return Math.max(limit,held);
    }
    /** Places left for nodes the radio hears itself, so that it always has one it may replace. */
    static int reserve(int limit){return Math.max(2,Math.min(10,limit/8));}
    /** New favorites that still fit. kept: favorite, ignored or verified nodes already on the radio, which it never drops. */
    static int free(int model,String firmware,int held,int kept){int limit=limit(model,firmware,held);return Math.max(0,limit-reserve(limit)-1-kept);}
    private static boolean since28(String firmware){
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("(\\d{1,4})\\.(\\d{1,4})\\..*").matcher(firmware==null?"":firmware);
        if(!m.matches())return false;
        int major=Integer.parseInt(m.group(1));return major>2||major==2&&Integer.parseInt(m.group(2))>=8;
    }
}
