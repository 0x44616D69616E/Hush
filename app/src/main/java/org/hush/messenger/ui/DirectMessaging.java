package org.hush.messenger.ui;
import org.hush.messenger.message.DirectProtocol;
import org.hush.messenger.message.DirectProtocol.Contact;
import org.hush.messenger.profiles.Config;
import org.hush.messenger.transport.SamSession;
import javax.net.ssl.SSLSocket;
import java.io.*;
import java.util.UUID;
import java.util.concurrent.*;

/** Foreground direct messaging; no background service or offline mailbox. */
final class DirectMessaging implements AutoCloseable {
    interface Events {void changed(DirectMessaging sender,String status);void failed(DirectMessaging sender);}
    private final SamSession sam;private final MessageVault vault;private final Events events;
    private final ExecutorService io=Executors.newFixedThreadPool(3);
    private final ScheduledExecutorService timers=Executors.newSingleThreadScheduledExecutor();
    private volatile boolean closed,ready;private boolean sending;
    DirectMessaging(Config config,MessageVault vault,Events events){sam=new SamSession(config);this.vault=vault;this.events=events;}
    boolean ready(){return ready&&!closed;} synchronized boolean sending(){return sending;}
    void start(){io.execute(()->{try{SamSession.Route route=vault.route();if(route==null){route=sam.generateRoute();if(closed)return;vault.route(route);}sam.start(route);if(closed)return;ready=true;timers.scheduleWithFixedDelay(this::flushReceipt,2,5,TimeUnit.SECONDS);events.changed(this,"Ready · direct messaging");io.execute(()->{try{sam.awaitControlClose();}catch(Exception e){if(!closed){close();events.failed(this);}}});listen();}catch(Exception e){if(!closed){close();events.failed(this);}}});}
    private ScheduledFuture<?> deadline(SamSession.Stream stream){return timers.schedule(stream::close,45,TimeUnit.SECONDS);}
    private void listen(){while(!closed){try(SamSession.Stream raw=sam.acceptStream()){Contact c=vault.findRoute(raw.peer);if(c==null)continue;ScheduledFuture<?> timer=deadline(raw);try(SSLSocket tls=DirectProtocol.secure(raw.socket,vault.keys(),c.pin,false)){DirectProtocol.Packet packet=DirectProtocol.read(tls.getInputStream());if(closed)return;if(packet.receipt)vault.receiveReceipt(c.pin,packet);else vault.save(c.pin,packet,false);DirectProtocol.ack(tls.getOutputStream(),packet.id);events.changed(this,packet.receipt?"Read receipt received":"Message received");}finally{timer.cancel(false);}}catch(Exception e){if(!closed){try{Thread.sleep(1000);}catch(InterruptedException x){Thread.currentThread().interrupt();return;}}}}}
    synchronized boolean send(Contact contact,DirectProtocol.Packet packet){if(!ready()||sending)return false;sending=true;io.execute(()->{String status="Not confirmed · retry from chat";try{vault.save(contact.pin,packet,true);try(SamSession.Stream raw=sam.connectStream(contact.route)){ScheduledFuture<?> timer=deadline(raw);try(SSLSocket tls=DirectProtocol.secure(raw.socket,vault.keys(),contact.pin,true)){if(!vault.sendable(contact.pin,packet))throw new IOException("Message expired");DirectProtocol.write(tls.getOutputStream(),packet);DirectProtocol.requireAck(tls.getInputStream(),packet.id);vault.delivered(contact.pin,packet);status="Delivered";}finally{timer.cancel(false);}}}catch(Exception e){status="Send not confirmed; check connection and saved chat.";}finally{synchronized(this){sending=false;}if(!closed)events.changed(this,status);}});return true;}
    private synchronized void flushReceipt(){if(!ready()||sending)return;final MessageVault.Receipt item;try{item=vault.pendingReceipt();}catch(Exception e){return;}if(item==null)return;sending=true;try{io.execute(()->{try{try(SamSession.Stream raw=sam.connectStream(item.contact.route)){ScheduledFuture<?> timer=deadline(raw);try(SSLSocket tls=DirectProtocol.secure(raw.socket,vault.keys(),item.contact.pin,true)){DirectProtocol.write(tls.getOutputStream(),item.packet);DirectProtocol.requireAck(tls.getInputStream(),item.packet.id);vault.receiptDelivered(item.contact.pin,item.packet);}finally{timer.cancel(false);}}}catch(Exception ignored){}finally{synchronized(this){sending=false;}if(!closed)events.changed(this,"Ready · direct messaging");}});}catch(RejectedExecutionException e){sending=false;}}
    @Override public synchronized void close(){if(closed)return;closed=true;ready=false;sam.close();timers.shutdownNow();io.shutdownNow();}
}
