package org.overmesh.android;
import java.util.Base64;
/** Map items go only to private channels: well-known keys and hashtag channels count as public. */
public class ChannelPrivacySmoke {
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 static byte[] b64(String s){return Base64.getDecoder().decode(s);}
 public static void main(String[] args){
  byte[] team=b64("q83vASNFZ4mrze8BI0VniQ==");
  // MeshCore
  check(Boolean.FALSE.equals(ChannelPrivacy.isPrivate(true,"Public",b64("izOH6cXN6mrJ5e26oRXNcg=="))),"MC Public key");
  check(Boolean.FALSE.equals(ChannelPrivacy.isPrivate(true,"#hiking",team)),"MC hashtag channel");
  check(Boolean.FALSE.equals(ChannelPrivacy.isPrivate(true,"Team",new byte[16])),"MC empty key");
  check(Boolean.TRUE.equals(ChannelPrivacy.isPrivate(true,"Team",team)),"MC private key");
  // Meshtastic
  check(Boolean.FALSE.equals(ChannelPrivacy.isPrivate(false,"",new byte[0])),"MT no key");
  check(Boolean.FALSE.equals(ChannelPrivacy.isPrivate(false,"",new byte[]{1})),"MT default key");
  check(Boolean.FALSE.equals(ChannelPrivacy.isPrivate(false,"",new byte[]{5})),"MT simple key");
  check(Boolean.FALSE.equals(ChannelPrivacy.isPrivate(false,"LongFast",b64("1PG7OiApB1nwvP+rz05pAQ=="))),"MT expanded default key");
  check(Boolean.TRUE.equals(ChannelPrivacy.isPrivate(false,"Team",team)),"MT 128-bit key");
  check(Boolean.FALSE.equals(ChannelPrivacy.isPrivate(false,"Team",new byte[32])),"MT zero key is public");
  check(Boolean.TRUE.equals(ChannelPrivacy.isPrivate(false,"Team",b64("q83vASNFZ4mrze8BI0VniavN7wEjRWeJq83vASNFZ4k="))),"MT 256-bit key");
  // Unknown until the radio reports the key: not offered.
  check(ChannelPrivacy.isPrivate(true,"Team",null)==null,"unknown key");
  System.out.println("ChannelPrivacySmoke OK");
 }
}
