package org.hush.messenger.transport;

import org.hush.messenger.profiles.Config;
import java.net.*;
import java.io.*;
import java.util.*;
import java.security.SecureRandom;

/** Foreground-only, transient transport diagnostic. Not an E2EE message session. */
public final class SamSession implements Closeable {
    private final Config config;
    private final String id = "hush" + UUID.randomUUID().toString().replace("-", "");
    private final Set<Socket> sockets = new HashSet<>();
    private final Object operation = new Object();
    private boolean closed;
    private volatile Socket control;
    private volatile String destination;
    private static final byte[] MAGIC = {72,85,83,72,1};
    public SamSession(Config config) { this.config=config; }
    private Socket open() throws IOException {
        Socket s=new Socket(Proxy.NO_PROXY);
        synchronized(this) { if(closed){s.close(); throw new IOException("Session closed");} sockets.add(s); }
        try {
            s.connect(new InetSocketAddress(InetAddress.getByAddress(new byte[]{127,0,0,1}),config.port),5000);
            SamWire.send(s.getOutputStream(),"HELLO VERSION MIN=3.1 MAX=3.1");
            Map<String,String> f=SamWire.ok(SamWire.line(s,10000),"HELLO REPLY");
            if(!"3.1".equals(f.get("VERSION"))) throw new IOException("Unsupported SAM version");
            return s;
        } catch(IOException | RuntimeException e) { release(s); throw e; }
    }
    public static final class Route {public final String pub,priv;public Route(String pub,String priv)throws IOException{if(!SamWire.publicDestination(pub)||!validPrivate(pub,priv))throw new IOException("Invalid persistent destination");this.pub=pub;this.priv=priv;}}
    private static boolean validPrivate(String pub,String priv){try{if(priv==null||priv.length()>4096||!priv.matches("[A-Za-z0-9~\\-]+={0,2}"))return false;byte[] p=Base64.getDecoder().decode(pub.replace('-','+').replace('~','/'));byte[] k=Base64.getDecoder().decode(priv.replace('-','+').replace('~','/'));return k.length>p.length&&Arrays.equals(p,Arrays.copyOf(k,p.length));}catch(RuntimeException e){return false;}}
    public Route generateRoute()throws IOException{Socket s=open();try{SamWire.send(s.getOutputStream(),"DEST GENERATE SIGNATURE_TYPE=7");Map<String,String> f=SamWire.parse(SamWire.line(s,15000),"DEST REPLY");return new Route(f.get("PUB"),f.get("PRIV"));}finally{release(s);}}
    public String start() throws IOException {return start(null);}
    public String start(Route route) throws IOException {
        synchronized(operation) {
            if(control!=null) throw new IOException("Session already started");
            try {
                Socket s=open(); control=s;
                SamWire.send(s.getOutputStream(),"SESSION CREATE STYLE=STREAM ID="+id+" DESTINATION="+(route==null?"TRANSIENT SIGNATURE_TYPE=7":route.priv)+" "+config.samOptions());
                SamWire.ok(SamWire.line(s,120000),"SESSION STATUS");
                SamWire.send(s.getOutputStream(),"NAMING LOOKUP NAME=ME");
                Map<String,String> f=SamWire.ok(SamWire.line(s,10000),"NAMING REPLY");
                String d=f.get("VALUE");
                if(!"ME".equals(f.get("NAME")) || !SamWire.publicDestination(d)) throw new IOException("Invalid public destination");
                if(route!=null&&!route.pub.equals(d))throw new IOException("Persistent destination mismatch");destination=d; return d;
            } catch(IOException | RuntimeException e) { close(); throw e; }
        }
    }
    public void awaitControlClose() throws IOException {
        Socket s=control; if(s==null) throw new IOException("No session");
        s.setSoTimeout(0);
        // SAM 3.1 has no PING/PONG. Any unsolicited byte means session state is no longer trusted.
        s.getInputStream().read();
        throw new IOException("Control session ended");
    }
    public static final class Stream implements Closeable {public final Socket socket;public final String peer;private final SamSession owner;Stream(SamSession owner,Socket socket,String peer){this.owner=owner;this.socket=socket;this.peer=peer;}public void close(){owner.release(socket);}}
    public Stream connectStream(String peer)throws IOException{if(!SamWire.target(peer))throw new IOException("Invalid target");requireStarted();Socket s=open();try{SamWire.send(s.getOutputStream(),"STREAM CONNECT ID="+id+" DESTINATION="+peer+" SILENT=false");SamWire.ok(SamWire.line(s,90000),"STREAM STATUS");return new Stream(this,s,peer);}catch(IOException|RuntimeException e){release(s);throw e;}}
    public Stream acceptStream()throws IOException{requireStarted();Socket s=open();try{SamWire.send(s.getOutputStream(),"STREAM ACCEPT ID="+id+" SILENT=false");SamWire.ok(SamWire.line(s,15000),"STREAM STATUS");String peer=SamWire.line(s,180000);if(!SamWire.publicDestination(peer))throw new IOException("Invalid incoming destination");return new Stream(this,s,peer);}catch(IOException|RuntimeException e){release(s);throw e;}}
    public void probe(String peer) throws IOException {
        if (!SamWire.target(peer)) throw new IllegalArgumentException("Use a public destination or b32 address");
        synchronized(operation) {
            requireStarted(); Socket s=open();
            try {
                SamWire.send(s.getOutputStream(),"STREAM CONNECT ID="+id+" DESTINATION="+peer+" SILENT=false");
                SamWire.ok(SamWire.line(s,90000),"STREAM STATUS");
                byte[] nonce=new byte[16]; new SecureRandom().nextBytes(nonce);
                OutputStream out=s.getOutputStream(); out.write(MAGIC); out.write(nonce); out.flush();
                byte[] reply=readExact(s,21,30000); byte[] expected=new byte[21];
                System.arraycopy(MAGIC,0,expected,0,5); expected[4]=2; System.arraycopy(nonce,0,expected,5,16);
                if(!Arrays.equals(reply,expected)) throw new IOException("Probe response mismatch");
            } finally { release(s); }
        }
    }
    public void acceptOnce() throws IOException {
        synchronized(operation) {
            requireStarted(); Socket s=open();
            try {
                SamWire.send(s.getOutputStream(),"STREAM ACCEPT ID="+id+" SILENT=false");
                SamWire.ok(SamWire.line(s,15000),"STREAM STATUS");
                String remote=SamWire.line(s,180000);
                if(!SamWire.publicDestination(remote)) throw new IOException("Invalid incoming destination");
                byte[] request=readExact(s,21,30000);
                if(!Arrays.equals(MAGIC,Arrays.copyOf(request,5))) throw new IOException("Unsupported probe");
                request[4]=2; s.getOutputStream().write(request); s.getOutputStream().flush();
            } finally { release(s); }
        }
    }
    private static byte[] readExact(Socket s,int n,int timeout) throws IOException {
        long end=System.nanoTime()+timeout*1_000_000L; byte[] bytes=new byte[n]; int pos=0;
        while(pos<n){long ms=(end-System.nanoTime())/1_000_000L; if(ms<=0)throw new SocketTimeoutException();s.setSoTimeout((int)ms);int r=s.getInputStream().read(bytes,pos,n-pos);if(r<0)throw new EOFException();pos+=r;}
        return bytes;
    }
    private synchronized void requireStarted() throws IOException { if(closed || destination==null) throw new IOException("Session unavailable"); }
    private synchronized void release(Socket s) { sockets.remove(s); try{s.close();}catch(IOException ignored){} }
    @Override public synchronized void close() { closed=true;destination=null;for(Socket s:sockets)try{s.close();}catch(IOException ignored){}sockets.clear(); }
}
