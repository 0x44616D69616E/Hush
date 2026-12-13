import org.hush.messenger.message.*;
import java.io.*;
import java.util.*;
public final class RetentionTest {
 static int checks;
 static void check(boolean b,String what){checks++;if(!b)throw new AssertionError(what);}
 interface Action{void run()throws Exception;}
 static void reject(Action a,String what)throws Exception{boolean ok=false;try{a.run();}catch(Exception e){ok=true;}check(ok,what);}
 static DirectProtocol.Packet round(DirectProtocol.Packet p)throws Exception{ByteArrayOutputStream o=new ByteArrayOutputStream();DirectProtocol.write(o,p);return DirectProtocol.read(new ByteArrayInputStream(o.toByteArray()));}
 public static void main(String[] args)throws Exception{
  long sent=1000000,read=2000000;UUID id=UUID.randomUUID(),chat=UUID.randomUUID();
  for(long ttl:Retention.SECONDS)for(boolean onRead:new boolean[]{false,true})for(boolean shared:new boolean[]{false,true}){
   if(ttl==0&&(onRead||shared)){reject(()->new Retention(ttl,onRead,shared),"invalid off flags");continue;}
   Retention p=new Retention(ttl,onRead,shared);long end=p.deadline(sent,read);check(end==(ttl==0?0:(onRead?read:sent)+ttl*1000),"exact duration");check(p.deadline(sent,0)==(ttl==0||onRead?0:sent+ttl*1000),"unread timers");check(!Retention.expired(end,end-1),"not expired early");check(Retention.expired(end,end)==(ttl>0),"expiration boundary");check(p.wire().equals(shared?p:Retention.off()),"local policy not transmitted");
   DirectProtocol.Packet out=new DirectProtocol.Packet(id,chat,"private text",sent,p.wire(),false,onRead);DirectProtocol.Packet got=round(out);check(got.id.equals(id)&&got.chat.equals(chat)&&got.text.equals(out.text)&&got.time==sent&&got.policy.equals(p.wire())&&got.requestRead==onRead&&!got.receipt,"authenticated-frame payload roundtrip");
  }
  check(Retention.eventTime(sent,read)==sent&&Retention.eventTime(read,sent)==sent,"future remote clocks cannot extend lifetime");reject(()->Retention.eventTime(0,read),"reject invalid event time");reject(()->new Retention(61,false,false),"reject unsupported duration");reject(()->new Retention(Long.MAX_VALUE,false,false),"reject overflow duration");
  DirectProtocol.Packet receipt=round(DirectProtocol.Packet.readReceipt(id,chat,read));check(receipt.receipt&&receipt.id.equals(id)&&receipt.chat.equals(chat)&&receipt.time==read&&receipt.text.isEmpty(),"read receipt bound to chat/message");
  reject(()->new DirectProtocol.Packet(id,chat,"text",sent,new Retention(60,false,false),false,false),"reject transmitting local-only policy");reject(()->new DirectProtocol.Packet(id,chat,"text",sent,new Retention(60,true,true),false,false),"shared on-read requires receipt");reject(()->new DirectProtocol.Packet(id,chat,"text",sent,Retention.off(),true,false),"receipt cannot contain text");reject(()->new DirectProtocol.Packet(id,chat,"text",0,Retention.off(),false,false),"invalid timestamp");
  ByteArrayOutputStream bytes=new ByteArrayOutputStream();DirectProtocol.write(bytes,new DirectProtocol.Packet(id,chat,"test",sent,Retention.off(),false,false));byte[] old=bytes.toByteArray();old[3]=0x32;reject(()->DirectProtocol.read(new ByteArrayInputStream(old)),"no v2 downgrade");byte[] malformed=bytes.toByteArray();malformed[4]=3;reject(()->DirectProtocol.read(new ByteArrayInputStream(malformed)),"unknown frame type");
  System.out.println("Retention and v3 wire checks passed: "+checks);
 }
}
