package com.angelife.launcher;
import android.service.notification.*;
import java.util.*;
import java.util.concurrent.*;
public class NotifService extends NotificationListenerService {
public static final Map<String,String> latest = new ConcurrentHashMap<>();
public static volatile int count = 0;
public static volatile boolean connected = false;
void rebuild(){
try{
StatusBarNotification[] all = getActiveNotifications();
Map<String,String> fresh = new HashMap<>();
if(all!=null) for(StatusBarNotification sbn : all){
CharSequence t = sbn.getNotification().extras.getCharSequence("android.title");
CharSequence x = sbn.getNotification().extras.getCharSequence("android.text");
String s = (t==null?"":t.toString()) + (x==null||x.length()==0?"":"："+x.toString());
if(!s.trim().isEmpty()) fresh.put(sbn.getPackageName(), s.trim());
}
latest.clear(); latest.putAll(fresh);
count = all==null?0:all.length;
}catch(Exception e){}
}
public void onNotificationPosted(StatusBarNotification sbn){ rebuild(); }
public void onNotificationRemoved(StatusBarNotification sbn){ rebuild(); }
public void onListenerConnected(){ connected = true; rebuild(); }
public void onListenerDisconnected(){
connected = false;
latest.clear(); count = 0;
}
}
