package com.angelife.launcher;
import android.accessibilityservice.AccessibilityService;
import android.os.Build;
import android.view.accessibility.AccessibilityEvent;
public class LockService extends AccessibilityService {
public static LockService instance;
protected void onServiceConnected(){ instance = this; }
public void onAccessibilityEvent(AccessibilityEvent e){}
public void onInterrupt(){}
public boolean onUnbind(android.content.Intent i){ instance = null; return super.onUnbind(i); }
public boolean lock(){
if(Build.VERSION.SDK_INT < 28) return false;
return performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
}
}
