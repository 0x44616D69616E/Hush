package org.hush.messenger.ui;
import org.hush.messenger.transport.SamWire;

import android.app.*;
import android.content.*;
import android.os.*;
import java.lang.Process;
import java.io.*;
import java.net.*;
import java.util.*;

public final class RouterService extends Service {
    private static final String CHANNEL="hush_router";
    private static final int NOTIFICATION=201;
    public static final String STOP="org.hush.messenger.STOP_ROUTER";
    private static volatile RouterService active;
    private static volatile String state="Router stopped";
    private static volatile int samPort; private static volatile long startedAt;
    public static long elapsed(){return running()||state.startsWith("Starting")?Math.max(0,(SystemClock.elapsedRealtime()-startedAt)/1000):0;}
    private static final Object ROUTER_LOCK=new Object();
    private volatile boolean stopping;
    private volatile Process process;
    private Thread worker;
    public static String status(){return state;}
    public static boolean running(){return active!=null;}
    public static void launch(Context c){if(active!=null||state.startsWith("Starting"))return;startedAt=SystemClock.elapsedRealtime();state="Starting embedded i2pd…";try{c.startForegroundService(new Intent(c,RouterService.class));}catch(RuntimeException e){state="Router error: Android rejected service start";throw e;}}
    public static void stopRouter(Context c){c.stopService(new Intent(c,RouterService.class));if(active==null&&state.startsWith("Starting"))state="Router stopped";}
    public static int readyPort(){RouterService r=active;return r!=null&&!r.stopping&&r.process!=null&&r.process.isAlive()&&state.equals("SAM ready • tunnels on demand")?samPort:0;}
    public static int awaitSam() throws IOException, InterruptedException {
        long end=SystemClock.elapsedRealtime()+60000;
        while(SystemClock.elapsedRealtime()<end){
            RouterService r=active; int p=samPort;
            if(r!=null && !r.stopping && p>0 && r.process!=null && r.process.isAlive() && state.equals("SAM ready • tunnels on demand"))return p;
            if(state.startsWith("Router error"))throw new IOException(state);
            Thread.sleep(250);
        }
        throw new IOException("Embedded router did not open SAM within 60 seconds");
    }
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int id){
        if(intent!=null && STOP.equals(intent.getAction())){stopSelf();return START_NOT_STICKY;}
        if(worker!=null)return START_NOT_STICKY;
        active=this;startedAt=SystemClock.elapsedRealtime();samPort=0;state="Starting embedded i2pd…";
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,"I2P router",NotificationManager.IMPORTANCE_LOW));
        startForeground(NOTIFICATION,notification("Starting embedded I2P router"));
        worker=new Thread(this::runRouter,"hush-router");worker.start();
        return START_NOT_STICKY;
    }
    private Notification notification(String message){
        int f=PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE;
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),f);
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,RouterService.class).setAction(STOP),f);
        return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.stat_sys_upload).setContentTitle("HUSH I2P").setContentText(message).setContentIntent(open).setOngoing(true).addAction(new Notification.Action.Builder(null,"Stop router",stop).build()).build();
    }
    private void update(String s){if(active!=this||stopping)return;state=s;getSystemService(NotificationManager.class).notify(NOTIFICATION,notification(s));}
    private void runRouter(){synchronized(ROUTER_LOCK){
        try{
            if(stopping)return;
            update("Starting · preparing router data");File data=new File(getFilesDir(),"i2pd");if(!data.isDirectory()&&!data.mkdirs())throw new IOException("Cannot create router data directory");
            copyAssets("certificates",new File(data,"certificates"));
            File tunnels=new File(data,"tunnels.d");if(!tunnels.isDirectory()&&!tunnels.mkdirs())throw new IOException("Cannot create tunnels directory");
            File empty=new File(data,"tunnels.conf");try(FileOutputStream out=new FileOutputStream(empty)){ }
            File conf=new File(data,"router.conf");
            int p; try(ServerSocket reservation=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))){p=reservation.getLocalPort();}
            int udp;try(DatagramSocket reservation=new DatagramSocket(0,InetAddress.getByName("127.0.0.1"))){udp=reservation.getLocalPort();}
            String config="daemon=false\nlog=stdout\nloglevel=warn\nbandwidth=128\nnotransit=true\nfloodfill=false\n[http]\nenabled=false\n[httpproxy]\nenabled=false\n[socksproxy]\nenabled=false\n[bob]\nenabled=false\n[i2cp]\nenabled=false\n[i2pcontrol]\nenabled=false\n[upnp]\nenabled=false\n[addressbook]\nenabled=false\n[reseed]\nverify=true\n[sam]\nenabled=true\naddress=127.0.0.1\nport="+p+"\nportudp="+udp+"\n";
            try(FileOutputStream out=new FileOutputStream(conf)){out.write(config.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
            File executable=new File(getApplicationInfo().nativeLibraryDir,"librouter_i2pd.so");
            if(!executable.isFile())throw new IOException("Packaged i2pd executable missing for this ABI");
            File log=new File(data,"router.log");
            ProcessBuilder pb=new ProcessBuilder(executable.getAbsolutePath(),"--datadir="+data,"--conf="+conf,"--tunconf="+empty,"--tunnelsdir="+tunnels,"--certsdir="+new File(data,"certificates"));
            pb.directory(data);pb.redirectErrorStream(true);pb.redirectOutput(log);
            update("Starting · launching i2pd");synchronized(this){if(stopping)return;process=pb.start();}update("Starting · waiting for SAM handshake");
            Process child=process;long deadline=SystemClock.elapsedRealtime()+45000;
            while(!stopping && child.isAlive() && SystemClock.elapsedRealtime()<deadline){
                if(probe(p)){samPort=p;update("SAM ready • tunnels on demand");break;}
                Thread.sleep(400);
            }
            if(stopping)return;
            if(samPort==0)throw new IOException(child.isAlive()?"SAM startup timed out":"i2pd exited ("+child.exitValue()+")");
            int code=child.waitFor();if(!stopping)throw new IOException("i2pd exited ("+code+")");
        }catch(Exception e){if(!stopping){update("Router error: "+(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage()));stopSelf();}}
        finally{Process p=process;if(p!=null&&p.isAlive()){p.destroy();try{if(!p.waitFor(5,java.util.concurrent.TimeUnit.SECONDS))p.destroyForcibly();}catch(InterruptedException e){p.destroyForcibly();}}if(active==this)samPort=0;}
    }}
    private static boolean probe(int port){try(Socket s=new Socket()){s.connect(new InetSocketAddress("127.0.0.1",port),500);s.setSoTimeout(1000);SamWire.send(s.getOutputStream(),"HELLO VERSION MIN=3.1 MAX=3.1");java.util.Map<String,String> fields=SamWire.parse(SamWire.line(s,1000),"HELLO REPLY");return "OK".equals(fields.get("RESULT"))&&"3.1".equals(fields.get("VERSION"));}catch(IOException e){return false;}}
    private void copyAssets(String path,File target)throws IOException{
        String[] items=getAssets().list(path);if(items!=null&&items.length>0){if(!target.isDirectory()&&!target.mkdirs())throw new IOException("Cannot create "+path);for(String item:items)copyAssets(path+"/"+item,new File(target,item));return;}
        try(InputStream in=getAssets().open(path);OutputStream out=new FileOutputStream(target)){byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);}
    }
    @Override public void onDestroy(){
        synchronized(this){stopping=true;Process p=process;if(p!=null&&p.isAlive()){p.destroy();new Thread(()->{try{if(!p.waitFor(5,java.util.concurrent.TimeUnit.SECONDS))p.destroyForcibly();}catch(InterruptedException e){p.destroyForcibly();Thread.currentThread().interrupt();}},"router-shutdown").start();}}
        if(worker!=null)worker.interrupt();if(active==this){MessagingService.routerStopped(this);active=null;samPort=0;if(!state.startsWith("Router error"))state="Router stopped";}
        stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();
    }
}
