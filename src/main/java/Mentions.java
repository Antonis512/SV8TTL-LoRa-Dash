package org.overmesh.android;

import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Mentions in message text: Meshtastic carries "@!deadbeef" (a node id), MeshCore "@[Name]". */
final class Mentions {
    static final String ID="@![0-9a-fA-F]{8}(?![0-9a-fA-F])",NAME="@\\[[^\\[\\]\\r\\n]{1,31}\\]";
    private static final Pattern IDS=Pattern.compile(ID),NAMES=Pattern.compile(NAME);
    /** Text as people read it. nameOf gives the name of a lower-case node id, or null when it is unknown. */
    static String plain(String text,boolean meshcore,Function<String,String> nameOf) {
        Matcher found=(meshcore?NAMES:IDS).matcher(text);StringBuffer out=new StringBuffer();
        while(found.find()) {
            String token=found.group(),name=meshcore?token.substring(2,token.length()-1):nameOf.apply(token.substring(1).toLowerCase(java.util.Locale.ROOT));
            found.appendReplacement(out,Matcher.quoteReplacement(name==null||name.isEmpty()?token:"@"+name));
        }
        return found.appendTail(out).toString();
    }
}
