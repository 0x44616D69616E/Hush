import org.hush.messenger.transport.*;
import org.hush.messenger.profiles.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

public class TransportTest {
    static int passed;
    static final String DEST="A".repeat(516);
    interface Checked {void run() throws Exception;}
    static void test(String name,Checked t)throws Exception{t.run();passed++;System.out.println("PASS  "+name);}
    static void check(boolean b){if(!b)throw new AssertionError();}
    static void rejects(Checked c)throws Exception{try{c.run();}catch(IOException|IllegalArgumentException expected){return;}throw new AssertionError("Expected rejection");}
    static void line(Socket s,String line)throws IOException{s.getOutputStream().write((line+"\n").getBytes(StandardCharsets.US_ASCII));s.getOutputStream().flush();}
    static String read(Socket s)throws IOException{return SamWire.line(s,5000);}
    static void hello(Socket s)throws Exception{check(read(s).equals("HELLO VERSION MIN=3.1 MAX=3.1"));line(s,"HELLO REPLY VERSION=3.1 RESULT=OK");}
    static void create(Socket s)throws Exception{hello(s);String cmd=read(s);check(cmd.startsWith("SESSION CREATE STYLE=STREAM ID=hush"));check(cmd.contains("DESTINATION=TRANSIENT SIGNATURE_TYPE=7 inbound.length=3 outbound.length=3 inbound.quantity=3 outbound.quantity=3"));line(s,"SESSION STATUS RESULT=OK DESTINATION=TRANSIENT");check(read(s).equals("NAMING LOOKUP NAME=ME"));line(s,"NAMING REPLY RESULT=OK NAME=ME VALUE="+DEST);}
    static final class Mock implements AutoCloseable {
        ServerSocket listener; ExecutorService ex=Executors.newSingleThreadExecutor(); Future<?> task;
        Mock(CheckedWithServer behavior)throws Exception{listener=new ServerSocket(0,8,InetAddress.getByAddress(new byte[]{127,0,0,1}));listener.setSoTimeout(5000);task=ex.submit(()->{behavior.run(listener);return null;});}
        Config config(){return Profile.BALANCED.config(listener.getLocalPort());}
        void finish()throws Exception{task.get(8,TimeUnit.SECONDS);}
        public void close()throws Exception{listener.close();ex.shutdownNow();}
    }
    interface CheckedWithServer{void run(ServerSocket s)throws Exception;}
    static void withLine(String payload,CheckedSocket check)throws Exception{try(Mock m=new Mock(server->{try(Socket s=server.accept()){s.getOutputStream().write(payload.getBytes(StandardCharsets.US_ASCII));s.getOutputStream().flush();}});Socket s=new Socket("127.0.0.1",m.listener.getLocalPort())){check.run(s);m.finish();}}
    interface CheckedSocket{void run(Socket s)throws Exception;}
    public static void main(String[] args)throws Exception{
        test("balanced defaults",()->{Config c=Profile.BALANCED.config(7656);check(c.inboundHops==3&&c.outboundQuantity==3);});
        test("performance and battery profiles",()->{check(Profile.PERFORMANCE.hops==2&&Profile.BATTERY.quantity==2);});
        test("unknown stored profile falls back",()->check(Profile.load("bad")==Profile.BALANCED));
        test("reject zero port",()->rejects(()->new Config(0,3,3,3,3)));
        test("reject oversized port",()->rejects(()->new Config(65536,3,3,3,3)));
        test("reject zero-hop tunnel",()->rejects(()->new Config(7656,0,3,3,3)));
        test("reject excessive quantity",()->rejects(()->new Config(7656,3,3,9,3)));
        test("validate b32 address",()->check(SamWire.target("a".repeat(52)+".b32.i2p")));
        test("reject clearnet, IP and SAM injection",()->{for(String s:new String[]{"example.com","127.0.0.1","example.i2p","a".repeat(52)+".b32.i2p\nQUIT","https://example.com",DEST+"\r\n"})check(!SamWire.target(s));});
        test("public destination structural validation",()->{check(SamWire.publicDestination(DEST));check(!SamWire.publicDestination("A".repeat(884)));check(!SamWire.publicDestination(null));});
        test("quoted fields and reordered status",()->check(SamWire.parse("HELLO REPLY MESSAGE=\"hello world\" VERSION=3.1 RESULT=OK","HELLO REPLY").get("MESSAGE").equals("hello world")));
        test("duplicate RESULT rejected",()->rejects(()->SamWire.parse("HELLO REPLY RESULT=OK RESULT=FAIL","HELLO REPLY")));
        test("wrong response type rejected",()->rejects(()->SamWire.parse("STREAM STATUS RESULT=OK","HELLO REPLY")));
        test("unterminated quote rejected",()->rejects(()->SamWire.parse("HELLO REPLY MESSAGE=\"x","HELLO REPLY")));
        test("command newline rejected",()->rejects(()->SamWire.send(new ByteArrayOutputStream(),"HELLO\nQUIT")));
        test("bounded response line",()->withLine("A".repeat(8193)+"\n",s->rejects(()->SamWire.line(s,5000))));
        test("truncated response rejected",()->withLine("HELLO",s->rejects(()->SamWire.line(s,5000))));
        test("line parser leaves binary payload intact",()->withLine("OK\nABC",s->{check(SamWire.line(s,5000).equals("OK"));check(s.getInputStream().read()=='A');}));
        test("transient session and outgoing challenge",()->{try(Mock m=new Mock(server->{try(Socket control=server.accept()){create(control);try(Socket stream=server.accept()){hello(stream);check(read(stream).contains("DESTINATION="+DEST+" SILENT=false"));line(stream,"STREAM STATUS RESULT=OK");byte[] b=stream.getInputStream().readNBytes(21);check(b.length==21&&b[4]==1);b[4]=2;stream.getOutputStream().write(b);stream.getOutputStream().flush();}check(control.getInputStream().read()==-1);}});SamSession s=new SamSession(m.config())){check(s.start().equals(DEST));s.probe(DEST);s.close();m.finish();}});
        test("incoming challenge",()->{try(Mock m=new Mock(server->{try(Socket control=server.accept()){create(control);try(Socket stream=server.accept()){hello(stream);check(read(stream).startsWith("STREAM ACCEPT ID="));line(stream,"STREAM STATUS RESULT=OK");line(stream,DEST);byte[] b=new byte[21];System.arraycopy(new byte[]{72,85,83,72,1},0,b,0,5);stream.getOutputStream().write(b);stream.getOutputStream().flush();b[4]=2;check(Arrays.equals(b,stream.getInputStream().readNBytes(21)));}check(control.getInputStream().read()==-1);}});SamSession s=new SamSession(m.config())){s.start();s.acceptOnce();s.close();m.finish();}});
        test("incorrect challenge rejected",()->{try(Mock m=new Mock(server->{try(Socket control=server.accept()){create(control);try(Socket stream=server.accept()){hello(stream);read(stream);line(stream,"STREAM STATUS RESULT=OK");stream.getInputStream().readNBytes(21);stream.getOutputStream().write(new byte[21]);}check(control.getInputStream().read()==-1);}});SamSession s=new SamSession(m.config())){s.start();rejects(()->s.probe(DEST));s.close();m.finish();}});
        test("SAM negotiation downgrade rejected",()->{try(Mock m=new Mock(server->{try(Socket control=server.accept()){read(control);line(control,"HELLO REPLY RESULT=OK VERSION=3.0");check(control.getInputStream().read()==-1);}});SamSession s=new SamSession(m.config())){rejects(s::start);m.finish();}});
        test("session rejection closes socket",()->{try(Mock m=new Mock(server->{try(Socket control=server.accept()){hello(control);read(control);line(control,"SESSION STATUS RESULT=I2P_ERROR MESSAGE=\"private details\"");check(control.getInputStream().read()==-1);}});SamSession s=new SamSession(m.config())){rejects(s::start);m.finish();}});
        test("cancel blocked accept closes all sockets",()->{CountDownLatch ready=new CountDownLatch(1);try(Mock m=new Mock(server->{try(Socket control=server.accept()){create(control);try(Socket stream=server.accept()){hello(stream);read(stream);line(stream,"STREAM STATUS RESULT=OK");ready.countDown();check(stream.getInputStream().read()==-1);}check(control.getInputStream().read()==-1);}});SamSession s=new SamSession(m.config())){s.start();ExecutorService e=Executors.newSingleThreadExecutor();try{Future<?> f=e.submit(()->{rejects(s::acceptOnce);return null;});check(ready.await(5,TimeUnit.SECONDS));s.close();f.get(5,TimeUnit.SECONDS);m.finish();}finally{e.shutdownNow();}}});
        test("control socket loss detected",()->{try(Mock m=new Mock(server->{try(Socket control=server.accept()){create(control);}});SamSession s=new SamSession(m.config())){s.start();rejects(s::awaitControlClose);m.finish();}});
        test("closed session cannot reopen",()->{SamSession s=new SamSession(Profile.BALANCED.config(7656));s.close();rejects(s::start);});
        test("persistent SAM route generation and reload",()->{String priv="A".repeat(884);try(Mock m=new Mock(server->{try(Socket gen=server.accept()){hello(gen);check(read(gen).equals("DEST GENERATE SIGNATURE_TYPE=7"));line(gen,"DEST REPLY PUB="+DEST+" PRIV="+priv);}try(Socket ctrl=server.accept()){hello(ctrl);String cmd=read(ctrl);check(cmd.contains("DESTINATION="+priv+" inbound.length="));line(ctrl,"SESSION STATUS RESULT=OK");check(read(ctrl).equals("NAMING LOOKUP NAME=ME"));line(ctrl,"NAMING REPLY RESULT=OK NAME=ME VALUE="+DEST);try(Socket raw=server.accept()){hello(raw);check(read(raw).contains("DESTINATION="+DEST));line(raw,"STREAM STATUS RESULT=OK");raw.getOutputStream().write(42);raw.getOutputStream().flush();}check(ctrl.getInputStream().read()==-1);}});SamSession s=new SamSession(m.config())){SamSession.Route r=s.generateRoute();check(r.pub.equals(DEST)&&r.priv.equals(priv));check(s.start(r).equals(DEST));try(SamSession.Stream raw=s.connectStream(DEST)){check(raw.socket.getInputStream().read()==42);}s.close();m.finish();}});
        System.out.println("\n"+passed+" tests passed.");
    }
}
