package org.hush.messenger.message;
import java.util.UUID;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
public final class Termination {
    private Termination(){}
    public static String key(String pin,String id)throws java.security.GeneralSecurityException{if(pin==null||!pin.matches("[a-f0-9]{64}"))throw new IllegalArgumentException("Invalid peer identity");byte[] digest=MessageDigest.getInstance("SHA-256").digest((pin+":"+UUID.fromString(id)).getBytes(StandardCharsets.US_ASCII));StringBuilder b=new StringBuilder();for(byte x:digest)b.append(String.format(java.util.Locale.ROOT,"%02x",x&255));return b.toString();}
    public static boolean permitted(boolean terminated,Retention policy,boolean consent){return terminated||policy!=null&&policy.shared&&consent;}
}
