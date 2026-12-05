package com.angelife.launcher;
import android.content.*;
import android.content.pm.PackageInstaller;
import android.widget.Toast;
public class UpdateInstallReceiver extends BroadcastReceiver {
@Override public void onReceive(Context c, Intent i){
int status=i.getIntExtra(PackageInstaller.EXTRA_STATUS,-999);
String msg=i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
c.getSharedPreferences("angel",Context.MODE_PRIVATE).edit()
.putString("update_status",status==PackageInstaller.STATUS_SUCCESS?"更新成功":"安装状态 "+status+" "+(msg==null?"":msg)).apply();
if(status==PackageInstaller.STATUS_PENDING_USER_ACTION){
Intent confirm=(Intent)i.getParcelableExtra(Intent.EXTRA_INTENT);
if(confirm!=null){ confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); c.startActivity(confirm); }
}else if(status!=PackageInstaller.STATUS_SUCCESS){
Toast.makeText(c,"更新未完成："+(msg==null?status:msg),Toast.LENGTH_LONG).show();
}
}
}
