package org.hush.messenger.message;
/** Immutable per-conversation retention policy. A month is a fixed 30 days. */
public final class Retention {
    public static final long[] SECONDS={0,60,300,1800,3600,86400,604800,2592000};
    public static final String[] LABELS={"Off","1 minute","5 minutes","30 minutes","1 hour","24 hours","1 week","1 month (30 days)"};
    public final long seconds; public final boolean onRead,shared;
    public Retention(long seconds,boolean onRead,boolean shared){
        boolean valid=false;for(long n:SECONDS)if(n==seconds)valid=true;
        if(!valid || seconds==0&&(onRead||shared))throw new IllegalArgumentException("Invalid retention policy");
        this.seconds=seconds;this.onRead=onRead;this.shared=shared;
    }
    public static Retention off(){return new Retention(0,false,false);}
    public Retention wire(){return shared?this:off();}
    public long deadline(long sent,long read){long start=onRead?read:sent;return seconds==0||start<=0?0:Math.addExact(start,seconds*1000L);}
    public static boolean expired(long deadline,long now){return deadline>0&&now>=deadline;}
    public static long eventTime(long claimed,long now){if(claimed<=0||now<=0)throw new IllegalArgumentException("Invalid event time");return Math.min(claimed,now);}
    public String label(){for(int i=0;i<SECONDS.length;i++)if(SECONDS[i]==seconds)return LABELS[i]+(seconds==0?"":onRead?" · on read":" · on send")+(shared?" · both devices":" · this device");throw new AssertionError();}
    @Override public boolean equals(Object o){return o instanceof Retention && ((Retention)o).seconds==seconds&&((Retention)o).onRead==onRead&&((Retention)o).shared==shared;}
    @Override public int hashCode(){return java.util.Objects.hash(seconds,onRead,shared);}
}
