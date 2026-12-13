package org.hush.messenger.ui;
public final class ExpiryReceiver extends android.content.BroadcastReceiver {
    @Override public void onReceive(android.content.Context c,android.content.Intent i){final PendingResult pending=goAsync();new Thread(()->{try{MessageVault.open(c).purge();}catch(Exception ignored){}finally{pending.finish();}},"hush-expiry").start();}
}
