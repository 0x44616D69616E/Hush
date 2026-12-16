package org.hush.messenger.ui;
import org.hush.messenger.message.DirectProtocol;
import org.hush.messenger.message.DirectProtocol.Contact;
import org.hush.messenger.profiles.Config;
import org.hush.messenger.transport.SamSession;
import javax.net.ssl.SSLSocket;
import java.io.*;
import java.util.UUID;
import java.util.concurrent.*;

/** Direct messaging over a service-owned SAM session. No offline mailbox. */
final class DirectMessaging implements AutoCloseable {
    interface Events {void changed(DirectMessaging sender,String status);void failed(DirectMessaging sender);}
    private final SamSession sam;private final MessageVault vault;private final Events events;
    private final ExecutorService io=Executors.newFixedThreadPool(3);
    private final ScheduledExecutorService timers=Executors.newSingleThreadScheduledExecutor();
    private volatile boolean closed,ready,terminating;private boolean sending;
    DirectMessaging(Config config,MessageVault vault,Events events){sam=new SamSession(config);this.vault=vault;this.events=events;}
    boolean ready(){return ready&&!closed&&!terminating;} boolean terminating(){return terminating;} synchronized boolean sending(){return sending;}
    void start(){io.execute(()->{String phase="local identity";try{events.changed(this,"Preparing local identity");SamSession.Route route=vault.route();if(route==null){route=sam.generateRoute();if(closed)return;vault.route(route);}phase="SAM session creation";events.changed(this,"Establishing SAM session and tunnels");sam.start(route);if(closed)return;ready=true;timers.scheduleWithFixedDelay(this::flushReceipt,2,5,TimeUnit.SECONDS);events.changed(this,"Ready · direct messaging");io.execute(()->{try{sam.awaitControlClose();}catch(Exception e){if(!closed){close();events.failed(this);}}});listen();}catch(Exception e){if(!closed){events.changed(this,"Session setup failed · "+phase+(e instanceof java.net.SocketTimeoutException?" timed out":" unavailable"));close();events.failed(this);}}});}
    private ScheduledFuture<?> deadline(SamSession.Stream stream){return timers.schedule(stream::close,45,TimeUnit.SECONDS);}
    private void listen(){while(!closed){try(SamSession.Stream raw=sam.acceptStream()){Contact c=vault.findRoute(raw.peer);if(c==null)continue;ScheduledFuture<?> timer=deadline(raw);try(SSLSocket tls=DirectProtocol.secure(raw.socket,vault.keys(),c.pin,false)){DirectProtocol.Packet packet=DirectProtocol.read(tls.getInputStream());synchronized(this){if(closed||terminating)return;if(packet.kill)vault.receiveKill(c.pin,packet);else if(packet.receipt)vault.receiveReceipt(c.pin,packet);else vault.save(c.pin,packet,false);}DirectProtocol.ack(tls.getOutputStream(),packet.id);events.changed(this,packet.kill?"Conversation terminated by contact":packet.receipt?"Read receipt received":"Message received");}finally{timer.cancel(false);}}catch(Exception e){if(!closed){try{Thread.sleep(1000);}catch(InterruptedException x){Thread.currentThread().interrupt();return;}}}}}
    synchronized boolean send(Contact contact,DirectProtocol.Packet packet){if(!ready()||sending)return false;sending=true;io.execute(()->{String status="Not confirmed · retry from chat";try{synchronized(this){if(closed||terminating)throw new IOException("Session closed");vault.save(contact.pin,packet,true);}try(SamSession.Stream raw=sam.connectStream(contact.route)){ScheduledFuture<?> timer=deadline(raw);try(SSLSocket tls=DirectProtocol.secure(raw.socket,vault.keys(),contact.pin,true)){if(terminating||!vault.sendable(contact.pin,packet))throw new IOException("Message expired");DirectProtocol.write(tls.getOutputStream(),packet);DirectProtocol.requireAck(tls.getInputStream(),packet.id);vault.delivered(contact.pin,packet);status="Delivered";}finally{timer.cancel(false);}}}catch(Exception e){status="Send not confirmed; check connection and saved chat.";}finally{synchronized(this){sending=false;}if(!closed)events.changed(this,status);}});return true;}
    private synchronized void flushReceipt(){if(!ready()||sending)return;final MessageVault.Receipt item;try{item=vault.pendingReceipt();}catch(Exception e){return;}if(item==null)return;sending=true;try{io.execute(()->{try{try(SamSession.Stream raw=sam.connectStream(item.contact.route)){ScheduledFuture<?> timer=deadline(raw);try(SSLSocket tls=DirectProtocol.secure(raw.socket,vault.keys(),item.contact.pin,true)){if(terminating||vault.terminated(item.contact.pin,item.packet.chat.toString()))return;DirectProtocol.write(tls.getOutputStream(),item.packet);DirectProtocol.requireAck(tls.getInputStream(),item.packet.id);vault.receiptDelivered(item.contact.pin,item.packet);}finally{timer.cancel(false);}}}catch(Exception ignored){}finally{synchronized(this){sending=false;}if(!closed)events.changed(this,"Ready · direct messaging");}});}catch(RejectedExecutionException e){sending=false;}}
    // Local wipe is committed before sending any optional request. The shared SAM session is closed after the attempt.
    synchronized boolean terminate(Contact c,MessageVault.Chat chat,boolean remote)throws Exception{
        if(terminating||closed)throw new IOException("Session unavailable");terminating=true;
        try{vault.kill(c.pin,chat.id);}catch(Exception e){close();throw e;}
        if(!remote||!chat.retention.shared||!ready||sending){close();return false;}
        events.changed(this,"Local conversation removed · requesting peer deletion");
        io.execute(()->{String result="Local chat removed · peer deletion not confirmed";try(SamSession.Stream raw=sam.connectStream(c.route)){ScheduledFuture<?> timer=deadline(raw);try(SSLSocket tls=DirectProtocol.secure(raw.socket,vault.keys(),c.pin,true)){DirectProtocol.Packet p=DirectProtocol.Packet.termination(UUID.fromString(chat.id));DirectProtocol.write(tls.getOutputStream(),p);DirectProtocol.requireAck(tls.getInputStream(),p.id);result="Local chat removed · peer acknowledged deletion";}finally{timer.cancel(false);}}catch(Exception ignored){}finally{close();events.changed(this,result);events.failed(this);}});return true;
    }
    @Override public synchronized void close(){if(closed)return;closed=true;ready=false;sam.close();timers.shutdownNow();io.shutdownNow();}
}
