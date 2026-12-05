package com.angelife.launcher;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.os.*;
import android.widget.Toast;
import org.json.*;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.*;

// Auto-update, dual source: home = N1 box, outside = GitHub.
// Manifest version.json: {versionCode,versionName,sha256,notes,urls:[apk urls in order]}
// Elder phones (FatherDPC present): hand off to DPC for silent install, no prompts.
// Otherwise: download, verify (sha256+package+version+signing cert), prompt, install.
public class Updater {
static final String[] MANIFESTS = {
"http://192.168.1.6:8321/angel/version.json",
"http://100.101.171.93:8321/angel/version.json",
"https://raw.githubusercontent.com/angelife/angel-launcher/main/version.json"};
static boolean running = false;

static int curCode(Context c){
try{ return c.getPackageManager().getPackageInfo(c.getPackageName(),0).versionCode; }catch(Exception e){ return 0; }
}
static String curName(Context c){
try{ return c.getPackageManager().getPackageInfo(c.getPackageName(),0).versionName; }catch(Exception e){ return "?"; }
}
static boolean dpcPresent(Context c){
try{ c.getPackageManager().getPackageInfo("com.angelife.fatherdpc",0); return true; }catch(Exception e){ return false; }
}
static String httpGet(String url) throws Exception {
HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
c.setConnectTimeout(6000); c.setReadTimeout(8000);
c.setRequestProperty("User-Agent","AngelLauncher");
if(c.getResponseCode()!=200) throw new IOException("http "+c.getResponseCode());
BufferedReader r=new BufferedReader(new InputStreamReader(c.getInputStream(),"UTF-8"));
StringBuilder sb=new StringBuilder(); String line;
while((line=r.readLine())!=null) sb.append(line);
r.close(); return sb.toString();
}
static JSONObject fetchManifest(){
for(String u:MANIFESTS){
try{ JSONObject j=new JSONObject(httpGet(u)); if(j.has("versionCode")) return j; }catch(Exception e){}
}
return null;
}
static String sha256(File f) throws Exception {
MessageDigest md=MessageDigest.getInstance("SHA-256");
FileInputStream in=new FileInputStream(f); byte[] buf=new byte[65536]; int n;
while((n=in.read(buf))>0) md.update(buf,0,n);
in.close();
StringBuilder sb=new StringBuilder();
for(byte b:md.digest()) sb.append(String.format("%02x",b));
return sb.toString();
}
static Set<String> certHashes(PackageInfo info){
Set<String> out=new HashSet<>();
try{
Signature[] sigs=null;
if(Build.VERSION.SDK_INT>=28 && info.signingInfo!=null) sigs=info.signingInfo.getApkContentsSigners();
else sigs=info.signatures;
if(sigs!=null) for(Signature s:sigs){
MessageDigest md=MessageDigest.getInstance("SHA-256");
StringBuilder sb=new StringBuilder();
for(byte b:md.digest(s.toByteArray())) sb.append(String.format("%02x",b));
out.add(sb.toString());
}
}catch(Exception e){}
return out;
}
static String verify(Context c, File apk, JSONObject m){
try{
if(!sha256(apk).equalsIgnoreCase(m.optString("sha256",""))) return "sha256 mismatch";
PackageManager pm=c.getPackageManager();
int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
PackageInfo info=pm.getPackageArchiveInfo(apk.getAbsolutePath(),flags);
if(info==null) return "bad apk";
if(!c.getPackageName().equals(info.packageName)) return "wrong package "+info.packageName;
if(info.versionCode!=m.optInt("versionCode",-1)) return "version mismatch";
if(info.versionCode<=curCode(c)) return "not newer";
PackageInfo cur=pm.getPackageInfo(c.getPackageName(),flags);
Set<String> a=certHashes(cur), b=certHashes(info);
if(a.isEmpty()||b.isEmpty()||!a.equals(b)) return "signature mismatch";
return null;
}catch(Exception e){ return "verify error "+e; }
}
static File download(Context c, JSONObject m) throws Exception {
JSONArray urls=m.optJSONArray("urls");
if(urls==null||urls.length()==0) throw new IOException("no urls");
File dir=new File(c.getCacheDir(),"updates"); dir.mkdirs();
File tmp=new File(dir,"angel.apk.tmp"); File dst=new File(dir,"angel.apk");
Exception last=null;
for(int i=0;i<urls.length();i++){
try{
HttpURLConnection conn=(HttpURLConnection)new URL(urls.getString(i)).openConnection();
conn.setConnectTimeout(8000); conn.setReadTimeout(30000);
conn.setRequestProperty("User-Agent","AngelLauncher");
if(conn.getResponseCode()!=200) throw new IOException("http "+conn.getResponseCode());
InputStream in=conn.getInputStream(); FileOutputStream out=new FileOutputStream(tmp);
byte[] buf=new byte[65536]; int n; long total=0;
while((n=in.read(buf))>0){ out.write(buf,0,n); total+=n; if(total>50*1024*1024) throw new IOException("too big"); }
out.close(); in.close();
String err=verify(c,tmp,m);
if(err!=null) throw new IOException(err);
if(dst.exists()) dst.delete();
if(!tmp.renameTo(dst)) throw new IOException("rename failed");
return dst;
}catch(Exception e){ last=e; }
}
throw last!=null?last:new IOException("download failed");
}
static void installPrompted(final Activity act, File apk){
try{
PackageInstaller pi=act.getPackageManager().getPackageInstaller();
PackageInstaller.SessionParams params=new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
params.setAppPackageName(act.getPackageName());
int sid=pi.createSession(params);
PackageInstaller.Session session=pi.openSession(sid);
OutputStream out=session.openWrite("angel",0,apk.length());
FileInputStream in=new FileInputStream(apk); byte[] buf=new byte[65536]; int n;
while((n=in.read(buf))>0) out.write(buf,0,n);
in.close(); session.fsync(out); out.close();
Intent intent=new Intent(act,UpdateInstallReceiver.class);
PendingIntent pending=PendingIntent.getBroadcast(act,sid,intent,PendingIntent.FLAG_UPDATE_CURRENT);
session.commit(pending.getIntentSender()); session.close();
}catch(Exception e){
Toast.makeText(act,"安装失败："+e,Toast.LENGTH_LONG).show();
}
}
static void status(Context c,String s){
c.getSharedPreferences("angel",Context.MODE_PRIVATE).edit()
.putString("update_status",s).putLong("update_last_check",System.currentTimeMillis()).apply();
}
public static void check(final MainActivity act, final boolean manual){
SharedPreferences prefs=act.getSharedPreferences("angel",Context.MODE_PRIVATE);
if(!manual){
if(!prefs.getBoolean("auto_update",true)) return;
long t=prefs.getLong("update_last_check",0);
if(System.currentTimeMillis()-t<6*3600*1000L) return;
}
if(running) return; running=true;
if(manual) Toast.makeText(act,"正在检查更新…",Toast.LENGTH_SHORT).show();
new Thread(()->{
try{
JSONObject m=fetchManifest();
if(m==null){ status(act,"检查失败：更新源不可达"); if(manual) toast(act,"检查失败，更新源不可达"); return; }
int vc=m.optInt("versionCode",0);
if(vc<=curCode(act)){ status(act,"已是最新版 "+curName(act)); if(manual) toast(act,"已是最新版 "+curName(act)); return; }
String vn=m.optString("versionName",""+vc);
if(dpcPresent(act)){
status(act,"发现新版 "+vn+"，后台更新中");
Intent i=new Intent();
i.setComponent(new ComponentName("com.angelife.fatherdpc","com.angelife.fatherdpc.UpdateActivity"));
i.putExtra("check_update",true);
i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
act.startActivity(i);
if(manual) toast(act,"发现新版 "+vn+"，正在后台更新");
return;
}
status(act,"发现新版 "+vn+"，下载中");
final File apk=download(act,m);
status(act,"新版 "+vn+" 已下载校验通过");
act.handler.post(()->{
new AlertDialog.Builder(act).setTitle("Angel 新版本 "+vn)
.setMessage(m.optString("notes","")+"\n\n现在更新吗？")
.setPositiveButton("更新",(d,w)->installPrompted(act,apk))
.setNegativeButton("以后再说",null).show();
});
}catch(Exception e){
status(act,"更新失败："+e.getMessage());
if(manual) toast(act,"更新失败："+e.getMessage());
}finally{ running=false; }
}).start();
}
static void toast(final Activity act,final String s){
act.runOnUiThread(()->Toast.makeText(act,s,Toast.LENGTH_LONG).show());
}
}
