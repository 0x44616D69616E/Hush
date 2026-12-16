package org.hush.messenger.message;

import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.charset.CodingErrorAction;
import java.nio.ByteBuffer;
import java.security.*;
import java.security.cert.*;
import java.util.UUID;
import javax.net.ssl.*;
import org.hush.messenger.transport.SamWire;

/** Direct-only protocol. TLS is provided by the platform, not a custom cipher. */
public final class DirectProtocol {
    public static final int MAX_TEXT=8192;
    private static final int MAGIC=0x48555333, ACK=0x41434b33;
    public static String fingerprint(X509Certificate cert) throws GeneralSecurityException {
        byte[] h=MessageDigest.getInstance("SHA-256").digest(cert.getPublicKey().getEncoded());
        StringBuilder b=new StringBuilder(); for(byte x:h)b.append(String.format(java.util.Locale.ROOT,"%02x",x&255));return b.toString();
    }
    public static final class Contact {
        public final String name,pin,route;
        public Contact(String name,String pin,String route){if(name==null||name.trim().isEmpty()||name.length()>80||pin==null||!pin.matches("[a-f0-9]{64}")||!SamWire.publicDestination(route))throw new IllegalArgumentException("Invalid contact");this.name=name;this.pin=pin;this.route=route;}
        public String invitation(){return "HUSH-DIRECT-1:"+pin+":"+route;}
        public static Contact parse(String name,String token){if(token==null||token.length()>2200)throw new IllegalArgumentException("Invalid invitation");String[] a=token.trim().split(":",-1);if(a.length!=3||!a[0].equals("HUSH-DIRECT-1"))throw new IllegalArgumentException("Unsupported invitation");return new Contact(name,a[1],a[2]);}
    }
    public static SSLContext context(KeyManager[] keys,String pin) throws GeneralSecurityException {
        if(pin==null||!pin.matches("[a-f0-9]{64}"))throw new GeneralSecurityException("Invalid peer pin");
        X509TrustManager trust=new X509TrustManager(){
            private void verify(X509Certificate[] chain)throws CertificateException{if(chain==null||chain.length!=1)throw new CertificateException("Unexpected chain");chain[0].checkValidity();try{if(!MessageDigest.isEqual(pin.getBytes(StandardCharsets.US_ASCII),fingerprint(chain[0]).getBytes(StandardCharsets.US_ASCII)))throw new CertificateException("Peer pin mismatch");}catch(GeneralSecurityException e){throw new CertificateException("Peer authentication failed",e);}}
            public void checkClientTrusted(X509Certificate[] c,String a)throws CertificateException{verify(c);}
            public void checkServerTrusted(X509Certificate[] c,String a)throws CertificateException{verify(c);}
            public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
        };
        SSLContext ctx=SSLContext.getInstance("TLSv1.3");ctx.init(keys,new TrustManager[]{trust},null);return ctx;
    }
    public static SSLSocket secure(Socket raw,KeyManager[] keys,String pin,boolean client)throws IOException,GeneralSecurityException{
        SSLSocket s=(SSLSocket)context(keys,pin).getSocketFactory().createSocket(raw,"127.0.0.1",raw.getPort(),true);
        try{s.setUseClientMode(client);s.setEnabledProtocols(new String[]{"TLSv1.3"});if(!client)s.setNeedClientAuth(true);s.setSoTimeout(20000);s.startHandshake();if(!"TLSv1.3".equals(s.getSession().getProtocol())||!pin.equals(fingerprint((X509Certificate)s.getSession().getPeerCertificates()[0])))throw new SSLHandshakeException("Peer verification failed");return s;}catch(IOException|GeneralSecurityException|RuntimeException e){try{s.close();}catch(IOException ignored){}throw e;}
    }
    public static final class Packet {
        public final UUID id,chat;public final String text;public final long time;public final Retention policy;public final boolean receipt,requestRead,kill;
        public Packet(UUID id,String text){this(id,new UUID(0,0),text,System.currentTimeMillis(),Retention.off(),false,false);}
        public Packet(UUID id,UUID chat,String text,long time,Retention policy,boolean receipt,boolean requestRead){
            this(id,chat,text,time,policy,receipt,requestRead,false);
        }
        private Packet(UUID id,UUID chat,String text,long time,Retention policy,boolean receipt,boolean requestRead,boolean kill){
            if(kill&&(receipt||requestRead||!text.isEmpty()||!policy.equals(Retention.off())))throw new IllegalArgumentException("Invalid termination frame");
            if(id==null||chat==null||time<=0||policy==null||!policy.equals(policy.wire())||text==null||(!receipt&&!kill&&(text.trim().isEmpty()||text.getBytes(StandardCharsets.UTF_8).length>MAX_TEXT))||receipt&&(!text.isEmpty()||policy.seconds!=0||requestRead)||policy.shared&&policy.onRead&&!requestRead)throw new IllegalArgumentException("Invalid message frame");
            this.id=id;this.chat=chat;this.text=text;this.time=time;this.policy=policy;this.receipt=receipt;this.requestRead=requestRead;this.kill=kill;
        }
        public static Packet termination(UUID chat){return new Packet(UUID.randomUUID(),chat,"",System.currentTimeMillis(),Retention.off(),false,false,true);}
        public static Packet readReceipt(UUID id,UUID chat,long time){return new Packet(id,chat,"",time,Retention.off(),true,false);}
    }
    private static void id(DataOutputStream out,UUID id)throws IOException{out.writeLong(id.getMostSignificantBits());out.writeLong(id.getLeastSignificantBits());}
    private static UUID id(DataInputStream in)throws IOException{return new UUID(in.readLong(),in.readLong());}
    public static void write(OutputStream stream,Packet p)throws IOException{DataOutputStream out=new DataOutputStream(stream);byte[] b=p.text.getBytes(StandardCharsets.UTF_8);out.writeInt(MAGIC);out.writeByte(p.kill?3:p.receipt?2:1);id(out,p.id);id(out,p.chat);out.writeLong(p.time);out.writeLong(p.policy.seconds);out.writeBoolean(p.policy.onRead);out.writeBoolean(p.policy.shared);out.writeBoolean(p.requestRead);out.writeInt(b.length);out.write(b);out.flush();}
    private static boolean bool(DataInputStream in)throws IOException{int v=in.readUnsignedByte();if(v>1)throw new IOException("Invalid boolean");return v==1;}
    public static Packet read(InputStream stream)throws IOException{DataInputStream in=new DataInputStream(stream);if(in.readInt()!=MAGIC)throw new IOException("Incompatible messaging protocol; both devices need the updated HUSH");int type=in.readUnsignedByte();if(type!=1&&type!=2&&type!=3)throw new IOException("Invalid frame type");UUID id=id(in),chat=id(in);long time=in.readLong(),ttl=in.readLong();boolean onRead=bool(in),shared=bool(in),requestRead=bool(in);int n=in.readInt();if(n<0||n>MAX_TEXT||(type!=1?n!=0:n==0))throw new IOException("Invalid message length");byte[] b=new byte[n];in.readFully(b);try{return new Packet(id,chat,StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b)).toString(),time,new Retention(ttl,onRead,shared),type==2,requestRead,type==3);}catch(IllegalArgumentException e){throw new IOException("Invalid message",e);}}
    public static void ack(OutputStream stream,UUID id)throws IOException{DataOutputStream out=new DataOutputStream(stream);out.writeInt(ACK);id(out,id);out.flush();}
    public static void requireAck(InputStream stream,UUID expected)throws IOException{DataInputStream in=new DataInputStream(stream);if(in.readInt()!=ACK||!expected.equals(id(in)))throw new IOException("Invalid delivery acknowledgement");}
}
