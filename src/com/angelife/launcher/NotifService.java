package com.angelife.launcher;
import android.service.notification.*;
import java.util.*;
public class NotifService extends NotificationListenerService {
public static final Map<String,String> latest = new HashMap<>();
public static volatile int count = 0;
public void onNotificationPosted(StatusBarNotification sbn){
try{
CharSequence t = sbn.getNotification().extras.getCharSequence("android.title");
CharSequence x = sbn.getNotification().extras.getCharSequence("android.text");
String s = (t==null?"":t.toString()) + (x==null||x.length()==0?"":"："+x.toString());
if(!s.trim().isEmpty()) latest.put(sbn.getPackageName(), s.trim());
count = getActiveNotifications().length;
}catch(Exception e){}
}
public void onNotificationRemoved(StatusBarNotification sbn){
try{ latest.remove(sbn.getPackageName()); count = getActiveNotifications().length; }catch(Exception e){}
}
public void onListenerConnected(){
try{
for(StatusBarNotification sbn : getActiveNotifications()) onNotificationPosted(sbn);
count = getActiveNotifications().length;
}catch(Exception e){}
}
}
