package org.hush.messenger.ui;
import android.app.*;
import android.content.*;
import android.os.*;
import org.hush.messenger.profiles.Config;

public final class MessagingService extends Service {
    private static final String CHANNEL="hush_sessions", STOP="org.hush.messenger.STOP_MESSAGES";
    private static volatile DirectMessaging current;
    private static volatile String status="Offline · connect to start messaging";
    private static volatile boolean starting;
    private static volatile long revision, started;
    private static volatile MessagingService active;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private String provider; private int port; private boolean stopping; private Config config; private MessageVault vault; private int attempts; private long routerDeadline;
    public static DirectMessaging session(){return current;}
    public static boolean busy(){return starting||current!=null;}
    public static String status(){return status;}
    public static long revision(){return revision;}
    public static long elapsed(){return busy()?Math.max(0,(SystemClock.elapsedRealtime()-started)/1000):0;}
    static void launch(Context c,String route,Config config){
        if(busy())return;if(active!=null&&active.stopping)throw new IllegalStateException("Session is shutting down; reconnect shortly");
        starting=true;started=SystemClock.elapsedRealtime();status="Starting private messaging";revision++;
        boolean launchRouter="standalone".equals(route)&&!RouterService.running()&&!RouterService.status().startsWith("Starting");
        try{
            if(launchRouter)RouterService.launch(c);
            c.startForegroundService(new Intent(c,MessagingService.class).putExtra("provider",route).putExtra("port",config.port).putExtra("ih",config.inboundHops).putExtra("oh",config.outboundHops).putExtra("iq",config.inboundQuantity).putExtra("oq",config.outboundQuantity));
        }catch(RuntimeException e){starting=false;status="Android rejected background service";revision++;if(launchRouter)RouterService.stopRouter(c);throw e;}
    }
    static void disconnect(Context c){MessagingService a=active;if(a!=null)a.finish("Disconnected");else{starting=false;status="Disconnected";revision++;c.stopService(new Intent(c,MessagingService.class));}}
    static void routerStopped(Context c){MessagingService a=active;if(a!=null&&!a.stopping&&"standalone".equals(a.provider))a.finish("Embedded router stopped · disconnected");}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i==null||STOP.equals(i.getAction())){finish("Disconnected");return START_NOT_STICKY;}
        if(current!=null||active==this&&config!=null)return START_NOT_STICKY;
        active=this;provider=i.getStringExtra("provider");port=i.getIntExtra("port",0);
        NotificationManager nm=getSystemService(NotificationManager.class);nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Private messaging",NotificationManager.IMPORTANCE_LOW));
        startForeground(202,notification());
        try{
            config=new Config(port,i.getIntExtra("ih",3),i.getIntExtra("oh",3),i.getIntExtra("iq",3),i.getIntExtra("oq",3));
            attempts=0;routerDeadline=SystemClock.elapsedRealtime()+65000;
            if("standalone".equals(provider)){publish("Waiting for embedded router / SAM handshake");handler.post(waitForRouter);}
            else beginSession();
        }catch(Exception e){finish("Router or encrypted storage unavailable");}return START_NOT_STICKY;
    }
    private final Runnable waitForRouter=new Runnable(){public void run(){
        if(stopping)return;
        int ready=RouterService.readyPort();
        if(ready>0){port=ready;config=new Config(port,config.inboundHops,config.outboundHops,config.inboundQuantity,config.outboundQuantity);try{beginSession();}catch(Exception e){finish("Router or encrypted storage unavailable");}return;}
        String state=RouterService.status();
        if(state.startsWith("Router error")||SystemClock.elapsedRealtime()>=routerDeadline){finish(state.startsWith("Router error")?state:"Embedded SAM startup timed out · reconnect explicitly");return;}
        handler.postDelayed(this,250);
    }};
    private void beginSession()throws Exception{checkRoute();vault=MessageVault.open(this);connect();handler.post(check);}
    private void connect()throws java.io.IOException{checkRoute();
        DirectMessaging m=new DirectMessaging(config,vault,new DirectMessaging.Events(){public void changed(DirectMessaging sender,String text){handler.post(()->{if(current==sender&&!stopping){publish(text);}});}public void failed(DirectMessaging sender){handler.post(()->{if(current!=sender||stopping)return;if(sender.terminating()||status.startsWith("Local chat removed")){finish(status.startsWith("Local chat removed")?status:"Conversation termination interrupted · peer deletion not confirmed");return;}String failure=status.startsWith("Session setup failed")?status:"SAM session lost";current=null;sender.close();if(attempts>=3||!getSharedPreferences("routing",MODE_PRIVATE).getBoolean("reconnect",true)){finish(failure+" · reconnect explicitly");return;}try{checkRoute();}catch(java.io.IOException e){finish("Router or protection unavailable · disconnected");return;}int delay=2<<attempts++;starting=true;publish(failure+" · retry "+attempts+" of 3 in "+delay+"s");handler.postDelayed(()->{if(stopping)return;try{connect();}catch(Exception e){finish("Router or protection unavailable · disconnected");}},delay*1000L);});}});
        current=m;starting=false;publish("Preparing messaging session");m.start();
    }
    private void checkRoute()throws java.io.IOException{if("umbra".equals(provider)){if(SuiteLink.sam(this)!=port)throw new java.io.IOException("Router port changed");}else if("standalone".equals(provider)){if(RouterService.readyPort()!=port)throw new java.io.IOException("Embedded router unavailable");}else if(!"external".equals(provider))throw new java.io.IOException("Invalid provider");}
    private final Runnable check=new Runnable(){public void run(){if(stopping)return;try{checkRoute();MessageVault.open(MessagingService.this).purge();}catch(Exception e){finish("Protection, router or storage unavailable · disconnected");return;}handler.postDelayed(this,1000);}};
    private Notification notification(){int f=PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT;PendingIntent open=PendingIntent.getActivity(this,202,new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),f);PendingIntent stop=PendingIntent.getService(this,202,new Intent(this,MessagingService.class).setAction(STOP),f);return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.stat_sys_upload).setContentTitle("Hush · private messaging").setContentText(status).setVisibility(Notification.VISIBILITY_SECRET).setContentIntent(open).setOngoing(true).addAction(new Notification.Action.Builder(null,"Disconnect",stop).build()).build();}
    private void publish(String text){status=text;revision++;if(!stopping&&active==this)getSystemService(NotificationManager.class).notify(202,notification());}
    private void finish(String text){stopping=true;handler.removeCallbacksAndMessages(null);DirectMessaging m=current;current=null;starting=false;if(m!=null)m.close();publish(text);stopSelf();}
    @Override public void onDestroy(){if(active==this){if(!stopping){DirectMessaging m=current;current=null;starting=false;if(m!=null)m.close();publish("Disconnected");}active=null;}handler.removeCallbacksAndMessages(null);stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();}
}
