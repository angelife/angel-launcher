package com.angelife.launcher;
import android.app.*;
import android.appwidget.*;
import org.json.*;
import android.view.animation.*;
import android.app.usage.*;
import android.content.*;
import android.content.pm.*;
import android.database.Cursor;
import android.graphics.*;
import android.media.MediaMetadata;
import android.media.session.*;
import android.net.Uri;
import android.net.TrafficStats;
import java.io.*;
import android.os.*;
import android.provider.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import android.icu.text.Transliterator;

// Angel Launcher: Niagara-style logic, own code.
// Home = clock/date + favorites + recommendations + folders.
// Tap/slide a letter = only that letter group; star = back home.
public class MainActivity extends Activity {
static class App { String label, pkg, cls, initial, sortKey, initials; long fg; int launches; }
List<App> apps = new ArrayList<>();
Map<String,App> byKey = new HashMap<>();
List<String> favorites = new ArrayList<>();
Set<String> hidden = new HashSet<>();
LinkedHashMap<String,List<String>> folders = new LinkedHashMap<>();
LinearLayout listBox, idx;
ScrollView scroll;
View dimView;
boolean elder(){
try{
RestrictionsManager rm=(RestrictionsManager)getSystemService(Context.RESTRICTIONS_SERVICE);
if(rm!=null){ Bundle r=rm.getApplicationRestrictions(); if(r!=null&&r.containsKey("elder")) return r.getBoolean("elder",false); }
}catch(Exception e){}
return prefs!=null&&pref("elder",false);
}
void applyChrome(){
boolean e=elder();
if(dimView!=null) dimView.setBackgroundColor(e?0x1A000000:0x6608090B);
if(listBox!=null) listBox.setPadding(dp(e?28:40),dp(72),dp(e?68:52),dp(48));
if(idx!=null){ FrameLayout.LayoutParams ip=(FrameLayout.LayoutParams)idx.getLayoutParams(); ip.width=dp(e?56:40); ip.topMargin=dp(e?0:90); idx.setLayoutParams(ip); }
if(bubble!=null){ bubble.setTextSize(e?36:28);
FrameLayout.LayoutParams bp=(FrameLayout.LayoutParams)bubble.getLayoutParams();
bp.width=dp(e?84:64); bp.height=dp(e?84:64); bp.rightMargin=dp(e?150:138); bubble.setLayoutParams(bp); }
}
TextView clock, date, searchBtn, bubble, weatherView, conkyView;
long prevCpuTotal=-1, prevCpuIdle=-1, prevRx=-1, prevTx=-1, prevNetTime=0;
boolean resumed=false;
Runnable conkyTick=new Runnable(){ public void run(){
if(conkyView!=null && resumed){ conkyView.setText(conkyText()); handler.postDelayed(this,2000); }
}};
AppWidgetHost widgetHost; AppWidgetManager widgetMgr;
Map<Integer,AppWidgetHostView> widgetViews=new HashMap<>();
boolean weatherFetching=false; int pendingWidgetId=-1;
EditText search;
Map<String,Bitmap> iconCache = new HashMap<>();
static final int BG=0xFF08090B, PRIMARY=0xFFF0F1F3, SECONDARY=0xFF9298A3;
boolean entered=false, ticking=false, rendering=false, searchOpen=false;
String modeLetter=null, query="";
long lastDown=0, lastLoad=0;
ExecutorService iconExec = Executors.newFixedThreadPool(4);
Handler handler = new Handler(Looper.getMainLooper());
SharedPreferences prefs;
Transliterator trans;
boolean pref(String k, boolean d){ return prefs.getBoolean(k,d); }
void setPref(String k, boolean v){ prefs.edit().putBoolean(k,v).commit(); }
int dp(int v){ return (int)(v*getResources().getDisplayMetrics().density); }
String key(App a){ return a.pkg+"/"+a.cls; }
void haptic(View v){ if(pref("haptic",true)) v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); }

protected void onCreate(Bundle b){
super.onCreate(b);
prefs = getSharedPreferences("angel", MODE_PRIVATE);
loadState();
pendingWidgetId=prefs.getInt("pending_widget_id",-1);
try{ trans = Transliterator.getInstance("Han-Latin; Latin-ASCII"); }catch(Exception e){ trans=null; }
applyOrientation();
widgetMgr=AppWidgetManager.getInstance(this);
widgetHost=new AppWidgetHost(this,1024);
getWindow().setStatusBarColor(BG);
getWindow().setNavigationBarColor(BG);
getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
FrameLayout root = new FrameLayout(this);
root.setClipChildren(false);
dimView = new View(this); dimView.setBackgroundColor(0x6608090B);
root.addView(dimView, new FrameLayout.LayoutParams(-1,-1));
scroll = new ScrollView(this){
protected boolean overScrollBy(int dx,int dy,int sx,int sy,int rx,int ry,int mx,int my,boolean touch){
boolean r = super.overScrollBy(dx,dy,sx,sy,rx,ry,mx,my,touch);
if(touch && dy!=0){ float ty = listBox.getTranslationY() - dy*0.35f; ty = Math.max(-dp(56), Math.min(dp(56), ty)); listBox.setTranslationY(ty); }
return r;
}
public boolean onTouchEvent(MotionEvent e){
boolean r = super.onTouchEvent(e);
if(e.getAction()==MotionEvent.ACTION_UP || e.getAction()==MotionEvent.ACTION_CANCEL)
listBox.animate().translationY(0).setDuration(420).setInterpolator(new OvershootInterpolator(2.2f)).start();
return r;
}
};
scroll.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
scroll.setVerticalScrollBarEnabled(false);
listBox = new LinearLayout(this);
listBox.setOrientation(LinearLayout.VERTICAL);
listBox.setPadding(dp(40), dp(72), dp(52), dp(48));
scroll.addView(listBox);
root.addView(scroll, new FrameLayout.LayoutParams(-1,-1));
idx = new LinearLayout(this);
idx.setOrientation(LinearLayout.VERTICAL); idx.setGravity(Gravity.CENTER);
idx.setClipChildren(false);
idx.setOnTouchListener((v,e)->onIndexTouch(e));
FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(dp(40),-2,Gravity.RIGHT|Gravity.CENTER_VERTICAL);
ip.rightMargin=dp(4); ip.topMargin=dp(90);
root.addView(idx, ip);
bubble = new TextView(this);
bubble.setTextColor(0xFFFFFFFF); bubble.setTextSize(28); bubble.setGravity(Gravity.CENTER);
bubble.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
android.graphics.drawable.GradientDrawable bd = new android.graphics.drawable.GradientDrawable();
bd.setShape(android.graphics.drawable.GradientDrawable.OVAL); bd.setColor(0xD91C211C);
bubble.setBackground(bd); bubble.setVisibility(View.GONE);
FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(dp(64),dp(64),Gravity.RIGHT|Gravity.TOP);
bp.rightMargin=dp(138);
root.addView(bubble, bp);
setContentView(root);
tick();
handler.post(() -> { loadApps(); lastLoad=System.currentTimeMillis(); render(true); });
}
void applyOrientation(){
setRequestedOrientation(pref("rotate",false) ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR
: android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
}
boolean onIndexTouch(MotionEvent e){
int n = idx.getChildCount(); if(n==0) return false;
if(e.getAction()==MotionEvent.ACTION_DOWN){
long now = System.currentTimeMillis();
if(now - lastDown < 350){ lastDown = 0; lockScreen(); return true; }
lastDown = now;
}
if(e.getAction()==MotionEvent.ACTION_UP || e.getAction()==MotionEvent.ACTION_CANCEL){
for(int i=0;i<n;i++){ TextView c=(TextView)idx.getChildAt(i);
c.animate().scaleX(1f).scaleY(1f).translationX(0).setDuration(260).setInterpolator(new OvershootInterpolator(1.4f)).start();
c.setTextColor(elder()?0xFFFFFFFF:0xFFD8DCE2); }
bubble.animate().alpha(0f).setDuration(160).withEndAction(()->bubble.setVisibility(View.GONE)).start();
return true;
}
float f = e.getY() / Math.max(1, idx.getHeight()) * n - 0.5f;
f = Math.max(0f, Math.min(n-1f, f));
int near = Math.max(0, Math.min(n-1, Math.round(f)));
String letter = ((TextView)idx.getChildAt(near)).getText().toString();
String target = letter.equals("\u2606") ? null : (letter.equals("\u25cb") ? "#" : letter);
boolean changed = (target==null) != (modeLetter==null) || (target!=null && !target.equals(modeLetter));
if(changed){
modeLetter = target; searchOpen=false; query="";
haptic(idx);
render(true);
n = idx.getChildCount(); if(n==0) return true;
near = Math.min(near, n-1);
}
double span = idx.getHeight() * 0.62;
for(int j=0;j<n;j++){
TextView c=(TextView)idx.getChildAt(j);
c.animate().cancel();
float center = (j + 0.5f) * idx.getHeight() / n;
double d = Math.abs(center - e.getY());
double w = Math.pow(Math.max(0, Math.cos(Math.PI/2 * Math.min(1.0, d/span))), 1.5);
float sc = 1f + 0.3f * (float)w;
c.setScaleX(sc); c.setScaleY(sc);
c.setTranslationX(-dp(105) * (float)w);
int r=(int)(0xD8+(0xFF-0xD8)*w), g=(int)(0xDC+(0xFF-0xDC)*w), bl=(int)(0xE2+(0xFF-0xE2)*w);
c.setTextColor(Color.rgb(r,g,bl));
}
bubble.setText(letter);
bubble.setVisibility(View.VISIBLE); bubble.setAlpha(1f);
bubble.setTranslationY(idx.getTop() + e.getY() - dp(elder()?42:32));
return true;
}
void lockScreen(){
if(LockService.instance!=null && LockService.instance.lock()) return;
Toast.makeText(this,"快捷锁定需先开启 Angel 无障碍服务",Toast.LENGTH_LONG).show();
try{ startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }catch(Exception ex){}
}
void loadState(){
favorites.clear(); hidden.clear(); folders.clear();
String s = prefs.getString("favorites","");
if(s!=null && !s.isEmpty()) for(String k:s.split("\n")) if(!k.isEmpty()) favorites.add(k);
s = prefs.getString("hidden","");
if(s!=null && !s.isEmpty()) for(String k:s.split("\n")) if(!k.isEmpty()) hidden.add(k);
s = prefs.getString("folders","");
if(s!=null && !s.isEmpty()) for(String line:s.split("\n")){
String[] p = line.split("\t",2); if(p.length<2) continue;
List<String> ks = new ArrayList<>();
for(String k:p[1].split(",")) if(!k.isEmpty()) ks.add(k);
if(!ks.isEmpty()) folders.put(p[0], ks);
}
}
void saveState(){
StringBuilder sb=new StringBuilder();
for(String k:favorites){ if(sb.length()>0) sb.append("\n"); sb.append(k); }
String fav=sb.toString(); sb.setLength(0);
for(String k:hidden){ if(sb.length()>0) sb.append("\n"); sb.append(k); }
String hid=sb.toString(); sb.setLength(0);
for(Map.Entry<String,List<String>> en:folders.entrySet()){
if(sb.length()>0) sb.append("\n");
sb.append(en.getKey()).append("\t");
for(int i=0;i<en.getValue().size();i++){ if(i>0) sb.append(","); sb.append(en.getValue().get(i)); }
}
prefs.edit().putString("favorites",fav).putString("hidden",hid).putString("folders",sb.toString()).commit();
}
void tick(){
if(clock!=null) clock.setText(new SimpleDateFormat("h:mm", Locale.getDefault()).format(new Date()));
if(date!=null){
String d = new SimpleDateFormat("M月d日EEE", Locale.CHINA).format(new Date());
if(pref("battery",true)){
try{
Intent bi = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
int lv = bi.getIntExtra(BatteryManager.EXTRA_LEVEL,-1), sc = bi.getIntExtra(BatteryManager.EXTRA_SCALE,100);
if(lv>=0) d += " · 电量" + (lv*100/sc) + "%";
}catch(Exception e){}
}
date.setText(d);
}
if(!ticking){ ticking=true; handler.postDelayed(()->{ ticking=false; tick(); }, 10000); }
}
String pinyin(String s){
if(trans==null) return s.toLowerCase();
try{ return trans.transliterate(s).toLowerCase().replaceAll("[^a-z0-9]",""); }catch(Exception e){ return s.toLowerCase(); }
}
String initialOf(String label){
if(label==null || label.isEmpty()) return "#";
char c = label.charAt(0);
if(c>='A' && c<='Z') return String.valueOf(c);
if(c>='a' && c<='z') return String.valueOf(Character.toUpperCase(c));
if(c>=0x4E00 && c<=0x9FFF){
String p = pinyin(String.valueOf(c));
if(!p.isEmpty() && p.charAt(0)>='a' && p.charAt(0)<='z') return String.valueOf(Character.toUpperCase(p.charAt(0)));
}
return "#";
}
String initialsOf(String label){
StringBuilder sb=new StringBuilder();
for(int i=0;i<label.length();i++){
char c=label.charAt(i);
if(c>='a'&&c<='z'||c>='A'&&c<='Z'||c>='0'&&c<='9') sb.append(Character.toLowerCase(c));
else if(c>=0x4E00&&c<=0x9FFF){ String p=pinyin(String.valueOf(c)); if(!p.isEmpty()) sb.append(p.charAt(0)); }
}
return sb.toString();
}
void loadApps(){
apps.clear(); byKey.clear();
PackageManager pm = getPackageManager();
Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
Map<String,Long> fg = new HashMap<>();
try{
UsageStatsManager usm = (UsageStatsManager)getSystemService(USAGE_STATS_SERVICE);
long now = System.currentTimeMillis();
for(UsageStats s : usm.queryUsageStats(UsageStatsManager.INTERVAL_WEEKLY, now-7L*86400000, now)){
Long old = fg.get(s.getPackageName());
fg.put(s.getPackageName(), (old==null?0:old) + s.getTotalTimeInForeground());
}
}catch(Exception e){}
for(ResolveInfo ri : pm.queryIntentActivities(q, 0)){
if(ri.activityInfo.packageName.equals(getPackageName())) continue;
App a = new App();
a.label = ri.loadLabel(pm).toString();
a.pkg = ri.activityInfo.packageName;
a.cls = ri.activityInfo.name;
a.fg = fg.containsKey(a.pkg) ? fg.get(a.pkg) : 0;
a.launches = prefs.getInt("launch_"+a.pkg, 0);
a.initial = initialOf(a.label);
a.sortKey = pinyin(a.label);
a.initials = initialsOf(a.label);
if(byKey.containsKey(key(a))) continue;
apps.add(a); byKey.put(key(a), a);
}
Collections.sort(apps, (x,y)->{
int ix = x.initial.equals("#")?27:x.initial.charAt(0)-'A';
int iy = y.initial.equals("#")?27:y.initial.charAt(0)-'A';
if(ix!=iy) return ix-iy;
int c = x.sortKey.compareTo(y.sortKey);
return c!=0?c:x.label.compareToIgnoreCase(y.label);
});
}
long score(App a){ return a.fg/60000 + a.launches*10L; }
void launch(App a){
prefs.edit().putInt("launch_"+a.pkg, prefs.getInt("launch_"+a.pkg,0)+1).apply();
try{ startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
.setComponent(new ComponentName(a.pkg,a.cls)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
catch(Exception e){ Toast.makeText(this,"打不开",Toast.LENGTH_SHORT).show(); }
}
TextView smallLine(String text, int color, int size){
TextView t=new TextView(this);
t.setText(text); t.setTextColor(color); t.setTextSize(size);
t.setShadowLayer(dp(2),0,dp(1),0xAA000000);
t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END);
return t;
}
View row(App a){
boolean e=elder(); int iconDp=e?56:40;
LinearLayout t = new LinearLayout(this);
t.setOrientation(LinearLayout.HORIZONTAL); t.setGravity(Gravity.CENTER_VERTICAL);
t.setMinimumHeight(dp(e?88:56));
t.setPadding(0,dp(e?10:6),0,dp(e?10:6));
ImageView icon = new ImageView(this);
String cacheKey=a.pkg+"@"+iconDp;
icon.setTag(cacheKey);
icon.setClipToOutline(true);
icon.setOutlineProvider(new ViewOutlineProvider(){ public void getOutline(View v, Outline o){ o.setRoundRect(0,0,v.getWidth(),v.getHeight(),dp(e?14:10)); }});
Bitmap cached = iconCache.get(cacheKey);
if(cached!=null) icon.setImageBitmap(cached);
else{
final App fa=a;
iconExec.execute(() -> {
try{ android.graphics.drawable.Drawable d=getPackageManager().getActivityIcon(new ComponentName(fa.pkg,fa.cls));
int sz=dp(iconDp); Bitmap bmp=Bitmap.createBitmap(sz,sz,Bitmap.Config.ARGB_8888);
Canvas cv=new Canvas(bmp); d.setBounds(0,0,sz,sz); d.draw(cv);
iconCache.put(cacheKey, bmp);
handler.post(() -> { if(cacheKey.equals(icon.getTag())) icon.setImageBitmap(bmp); });
}catch(Exception ex){}
});
}
LinearLayout.LayoutParams ilp=new LinearLayout.LayoutParams(dp(iconDp),dp(iconDp)); ilp.rightMargin=dp(e?24:20);
t.addView(icon, ilp);
LinearLayout texts=new LinearLayout(this);
texts.setOrientation(LinearLayout.VERTICAL);
TextView label = smallLine(a.label, e?0xFFFFFFFF:PRIMARY, e?24:17);
label.setTypeface(Typeface.create("sans-serif-medium", e?Typeface.BOLD:Typeface.NORMAL));
texts.addView(label);
if(pref("notif",true)){
String n = NotifService.latest.get(a.pkg);
if(n!=null && !n.isEmpty()) texts.addView(smallLine(n, e?0xFFE0E0E0:SECONDARY, e?16:12));
}
t.addView(texts, new LinearLayout.LayoutParams(0,-2,1f));
t.setOnClickListener(v -> {
haptic(v);
v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(120)
.withEndAction(()-> v.animate().scaleX(1f).scaleY(1f).setDuration(180).setInterpolator(new OvershootInterpolator(1.8f)).start()).start();
launch(a);
});
t.setOnLongClickListener(v -> { appMenu(a); return true; });
return t;
}
void appMenu(App a){
boolean fav = favorites.contains(key(a));
boolean hid = hidden.contains(key(a));
String[] items = {fav?"移除收藏":"添加收藏", hid?"取消隐藏":"隐藏应用", "加入文件夹", "应用信息", "卸载"};
new AlertDialog.Builder(this).setTitle(a.label).setItems(items,(d,w)->{
if(w==0){ if(fav) favorites.remove(key(a)); else favorites.add(key(a)); saveState(); render(false); }
else if(w==1){ if(hid) hidden.remove(key(a)); else hidden.add(key(a)); saveState(); render(false); }
else if(w==2) folderMenu(a);
else if(w==3) startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:"+a.pkg)));
else startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:"+a.pkg)));
}).show();
}
void folderMenu(App a){
List<String> names = new ArrayList<>(folders.keySet());
names.add("＋ 新建文件夹");
new AlertDialog.Builder(this).setTitle("加入文件夹").setItems(names.toArray(new String[0]),(d,w)->{
if(w < names.size()-1){ addToFolder(names.get(w), a); }
else{
EditText et=new EditText(this); et.setHint("文件夹名");
new AlertDialog.Builder(this).setTitle("新建文件夹").setView(et)
.setPositiveButton("确定",(dd,ww)->{
String name=et.getText().toString().trim().replace("\t"," ").replace("\n"," ");
if(!name.isEmpty()) addToFolder(name,a);
}).setNegativeButton("取消",null).show();
}
}).show();
}
void addToFolder(String name, App a){
List<String> ks = folders.get(name);
if(ks==null){ ks=new ArrayList<>(); folders.put(name,ks); }
if(!ks.contains(key(a))) ks.add(key(a));
saveState(); render(false);
Toast.makeText(this,"已加入「"+name+"」",Toast.LENGTH_SHORT).show();
}
View folderRow(String name, List<String> ks){
boolean e=elder(); int iconDp=e?56:40;
LinearLayout t=new LinearLayout(this);
t.setOrientation(LinearLayout.HORIZONTAL); t.setGravity(Gravity.CENTER_VERTICAL);
t.setMinimumHeight(dp(e?88:56)); t.setPadding(0,dp(e?10:6),0,dp(e?10:6));
TextView ic=smallLine("\uD83D\uDCC1",e?0xFFFFFFFF:PRIMARY,e?36:26); ic.setGravity(Gravity.CENTER);
LinearLayout.LayoutParams ilp=new LinearLayout.LayoutParams(dp(iconDp),dp(iconDp)); ilp.rightMargin=dp(e?24:20);
t.addView(ic,ilp);
int alive=0; for(String k:ks) if(byKey.containsKey(k)) alive++;
TextView label=smallLine(name+"  ("+alive+")",e?0xFFFFFFFF:PRIMARY,e?24:17);
label.setTypeface(Typeface.create("sans-serif-medium", e?Typeface.BOLD:Typeface.NORMAL));
t.addView(label,new LinearLayout.LayoutParams(0,-2,1f));
t.setOnClickListener(v->{
List<App> members=new ArrayList<>();
for(String k:ks){ App a=byKey.get(k); if(a!=null) members.add(a); }
String[] labels=new String[members.size()];
for(int i=0;i<members.size();i++) labels[i]=members.get(i).label;
new AlertDialog.Builder(this).setTitle(name).setItems(labels,(d,w)->launch(members.get(w))).show();
});
t.setOnLongClickListener(v->{
new AlertDialog.Builder(this).setTitle(name)
.setItems(new String[]{"解散文件夹"},(d,w)->{ folders.remove(name); saveState(); render(false); }).show();
return true;
});
return t;
}
String calendarLine(){
if(!pref("calendar",true)) return null;
if(checkSelfPermission(android.Manifest.permission.READ_CALENDAR)!=PackageManager.PERMISSION_GRANTED) return null;
try{
long now=System.currentTimeMillis();
Uri.Builder ub=CalendarContract.Instances.CONTENT_URI.buildUpon();
ContentUris.appendId(ub,now); ContentUris.appendId(ub,now+7L*86400000);
Cursor c=getContentResolver().query(ub.build(),
new String[]{CalendarContract.Instances.TITLE,CalendarContract.Instances.BEGIN},
null,null,CalendarContract.Instances.BEGIN+" ASC");
String out=null;
if(c!=null){
if(c.moveToFirst()){
String title=c.getString(0); long begin=c.getLong(1);
out=new SimpleDateFormat("M月d日 HH:mm ",Locale.CHINA).format(new Date(begin))+(title==null?"日历事项":title);
}
c.close();
}
return out;
}catch(Exception e){ return null; }
}
android.media.session.MediaController mediaController(){
try{
MediaSessionManager msm=(MediaSessionManager)getSystemService(MEDIA_SESSION_SERVICE);
List<android.media.session.MediaController> list=msm.getActiveSessions(new ComponentName(this,NotifService.class));
return list.isEmpty()?null:list.get(0);
}catch(Exception e){ return null; }
}
boolean notifEnabled(){
String s=Settings.Secure.getString(getContentResolver(),"enabled_notification_listeners");
return s!=null && s.contains(getPackageName());
}
String weatherDesc(int c){
if(c==0) return "晴"; if(c==1) return "晴间多云"; if(c==2) return "多云"; if(c==3) return "阴";
if(c==45||c==48) return "雾"; if(c>=51&&c<=57) return "毛毛雨";
if(c>=61&&c<=67) return "雨"; if(c>=71&&c<=77) return "雪";
if(c>=80&&c<=82) return "阵雨"; if(c==85||c==86) return "阵雪";
if(c>=95) return "雷阵雨"; return "天气"+c;
}
JSONObject weatherJson(){
String s=prefs.getString("weather_json","");
if(s==null||s.isEmpty()) return null;
try{ return new JSONObject(s); }catch(Exception e){ return null; }
}
String weatherLine(){
JSONObject j=weatherJson(); if(j==null) return "上海天气加载中…";
try{ JSONObject cur=j.getJSONObject("current");
return "上海 "+weatherDesc(cur.getInt("weather_code"))+" "+Math.round(cur.getDouble("temperature_2m"))+"°";
}catch(Exception e){ return "上海天气"; }
}
void fetchWeather(boolean force){
if(!pref("weather",true)||weatherFetching) return;
long t=prefs.getLong("weather_time",0);
if(!force && System.currentTimeMillis()-t<30*60000L && weatherJson()!=null) return;
weatherFetching=true;
new Thread(()->{
try{
String url="https://api.open-meteo.com/v1/forecast?latitude=31.2304&longitude=121.4737"
+"&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m"
+"&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max"
+"&timezone=Asia%2FShanghai&forecast_days=7";
java.net.HttpURLConnection c=(java.net.HttpURLConnection)new java.net.URL(url).openConnection();
c.setConnectTimeout(8000); c.setReadTimeout(8000);
java.io.BufferedReader r=new java.io.BufferedReader(new java.io.InputStreamReader(c.getInputStream(),"UTF-8"));
StringBuilder sb=new StringBuilder(); String line;
while((line=r.readLine())!=null) sb.append(line);
r.close();
new JSONObject(sb.toString());
prefs.edit().putString("weather_json",sb.toString()).putLong("weather_time",System.currentTimeMillis()).apply();
handler.post(()->{ if(weatherView!=null) weatherView.setText(weatherLine()); });
}catch(Exception e){}
weatherFetching=false;
}).start();
}
void showWeather(){
JSONObject j=weatherJson();
if(j==null){ fetchWeather(true); Toast.makeText(this,"天气加载中，稍后再点",Toast.LENGTH_SHORT).show(); return; }
try{
JSONObject cur=j.getJSONObject("current");
StringBuilder sb=new StringBuilder();
sb.append("现在 ").append(weatherDesc(cur.getInt("weather_code")))
.append(" ").append(Math.round(cur.getDouble("temperature_2m"))).append("°")
.append("，体感 ").append(Math.round(cur.getDouble("apparent_temperature"))).append("°")
.append("，湿度 ").append(cur.getInt("relative_humidity_2m")).append("%")
.append("，风 ").append(Math.round(cur.getDouble("wind_speed_10m"))).append("km/h\n\n");
JSONObject d=j.getJSONObject("daily");
JSONArray time=d.getJSONArray("time"), code=d.getJSONArray("weather_code"),
mx=d.getJSONArray("temperature_2m_max"), mn=d.getJSONArray("temperature_2m_min"),
pp=d.optJSONArray("precipitation_probability_max");
for(int i=0;i<time.length();i++){
sb.append(time.getString(i).substring(5)).append("  ")
.append(weatherDesc(code.getInt(i))).append("  ")
.append(Math.round(mn.getDouble(i))).append("~").append(Math.round(mx.getDouble(i))).append("°");
if(pp!=null&&!pp.isNull(i)) sb.append("  降水").append(pp.getInt(i)).append("%");
sb.append("\n");
}
long t=prefs.getLong("weather_time",0);
if(t>0) sb.append("\n更新 ").append(new SimpleDateFormat("HH:mm",Locale.CHINA).format(new Date(t)));
new AlertDialog.Builder(this).setTitle("上海天气").setMessage(sb.toString())
.setPositiveButton("刷新",(dd,w)->fetchWeather(true))
.setNegativeButton("关闭",null).show();
}catch(Exception e){ Toast.makeText(this,"天气数据异常",Toast.LENGTH_SHORT).show(); }
}
List<Integer> widgetIds(){
List<Integer> out=new ArrayList<>();
String s=prefs.getString("widget_ids","");
if(s!=null&&!s.isEmpty()) for(String k:s.split(",")) try{ out.add(Integer.parseInt(k)); }catch(Exception e){}
return out;
}
void saveWidgetIds(List<Integer> ids){
StringBuilder sb=new StringBuilder();
for(int id:ids){ if(sb.length()>0) sb.append(","); sb.append(id); }
prefs.edit().putString("widget_ids",sb.toString()).commit();
}
void addWidgets(){
List<Integer> validIds=new ArrayList<>();
for(int id:widgetIds()){
AppWidgetProviderInfo info=widgetMgr.getAppWidgetInfo(id);
if(info==null){ widgetViews.remove(id); continue; }
validIds.add(id);
AppWidgetHostView v=widgetViews.get(id);
if(v==null){ v=widgetHost.createView(this,id,info); v.setAppWidget(id,info); widgetViews.put(id,v); }
if(v.getParent()!=null) ((ViewGroup)v.getParent()).removeView(v);
int h=Math.max(80,Math.min(320,info.minHeight));
LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(h));
lp.topMargin=dp(6); lp.bottomMargin=dp(6);
listBox.addView(v,lp);
}
if(validIds.size()!=widgetIds().size()) saveWidgetIds(validIds);
if(!elder()){
TextView add=smallLine("＋ 小部件",SECONDARY,13);
add.setPadding(0,dp(8),0,dp(8));
add.setOnClickListener(v->pickWidget());
listBox.addView(add);
}
}
void pickWidget(){
List<AppWidgetProviderInfo> ps=new ArrayList<>(widgetMgr.getInstalledProviders());
Collections.sort(ps,(a,b)->a.loadLabel(getPackageManager()).compareToIgnoreCase(b.loadLabel(getPackageManager())));
String[] labels=new String[ps.size()];
for(int i=0;i<ps.size();i++) labels[i]=ps.get(i).loadLabel(getPackageManager());
new AlertDialog.Builder(this).setTitle("添加小部件").setItems(labels,(d,w)->bindWidget(ps.get(w))).show();
}
void bindWidget(AppWidgetProviderInfo info){
int id=widgetHost.allocateAppWidgetId();
pendingWidgetId=id; prefs.edit().putInt("pending_widget_id",id).commit();
if(widgetMgr.bindAppWidgetIdIfAllowed(id,info.provider)) finishWidget(id,info);
else{
Intent i=new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND);
i.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id);
i.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER,info.provider);
try{ startActivityForResult(i,1002); }
catch(Exception e){ widgetHost.deleteAppWidgetId(id); Toast.makeText(this,"无法绑定小部件",Toast.LENGTH_SHORT).show(); }
}
}
void finishWidget(int id,AppWidgetProviderInfo info){
if(info.configure!=null){
Intent i=new Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE);
i.setComponent(info.configure);
i.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id);
pendingWidgetId=id; prefs.edit().putInt("pending_widget_id",id).commit();
try{ startActivityForResult(i,1003); return; }catch(Exception e){}
}
commitWidget(id);
}
void commitWidget(int id){
List<Integer> ids=widgetIds(); if(!ids.contains(id)) ids.add(id);
saveWidgetIds(ids); render(false);
}
protected void onActivityResult(int req,int res,Intent data){
super.onActivityResult(req,res,data);
prefs.edit().remove("pending_widget_id").commit();
int id=pendingWidgetId;
if(data!=null) id=data.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id);
if(req==1002){
if(res==RESULT_OK&&id>=0){
AppWidgetProviderInfo info=widgetMgr.getAppWidgetInfo(id);
if(info!=null) finishWidget(id,info); else commitWidget(id);
}else if(id>=0) widgetHost.deleteAppWidgetId(id);
}else if(req==1003){
if(res==RESULT_OK&&id>=0) commitWidget(id);
else if(id>=0) widgetHost.deleteAppWidgetId(id);
}
}
void widgetManager(){
List<Integer> ids=widgetIds();
if(ids.isEmpty()){ pickWidget(); return; }
String[] labels=new String[ids.size()];
for(int i=0;i<ids.size();i++){
AppWidgetProviderInfo info=widgetMgr.getAppWidgetInfo(ids.get(i));
labels[i]=(info==null?"已失效小部件":info.loadLabel(getPackageManager()))+"（点此移除）";
}
new AlertDialog.Builder(this).setTitle("小部件管理").setItems(labels,(d,w)->{
int id=ids.get(w);
widgetHost.deleteAppWidgetId(id); widgetViews.remove(id);
ids.remove(w); saveWidgetIds(ids); render(false); widgetManager();
}).show();
}
String fmtBytes(long b){
if(b<1024) return b+"B";
if(b<1024*1024) return String.format(Locale.US,"%.0fKB",b/1024.0);
if(b<1024L*1024*1024) return String.format(Locale.US,"%.1fMB",b/1048576.0);
return String.format(Locale.US,"%.1fGB",b/1073741824.0);
}
String conkyText(){
String cpu="--";
try{
BufferedReader r=new BufferedReader(new FileReader("/proc/stat"));
String line=r.readLine(); r.close();
String[] p=line.trim().split("\\s+");
long idle=Long.parseLong(p[4])+Long.parseLong(p[5]);
long total=0; for(int i=1;i<p.length;i++) total+=Long.parseLong(p[i]);
if(prevCpuTotal>=0 && total>prevCpuTotal){
long dt=total-prevCpuTotal, di=idle-prevCpuIdle;
cpu=Math.round(100.0*(dt-di)/dt)+"%";
}
prevCpuTotal=total; prevCpuIdle=idle;
}catch(Exception ex){}
if(cpu.equals("--")){
try{
long sum=0; int cnt=0;
for(int i=0;i<8;i++){
try{
BufferedReader r=new BufferedReader(new FileReader("/sys/devices/system/cpu/cpu"+i+"/cpufreq/scaling_cur_freq"));
sum+=Long.parseLong(r.readLine().trim()); r.close(); cnt++;
}catch(Exception ex2){}
}
if(cnt>0) cpu=String.format(Locale.US,"%.2fGHz",sum/cnt/1000000.0);
}catch(Exception ex){}
}
String mem="--";
try{
ActivityManager am=(ActivityManager)getSystemService(ACTIVITY_SERVICE);
ActivityManager.MemoryInfo mi=new ActivityManager.MemoryInfo();
am.getMemoryInfo(mi);
mem=fmtBytes(mi.totalMem-mi.availMem)+"/"+fmtBytes(mi.totalMem);
}catch(Exception ex){}
String disk="--";
try{
StatFs sf=new StatFs(Environment.getDataDirectory().getPath());
long total=sf.getTotalBytes(), free=sf.getAvailableBytes();
disk=fmtBytes(total-free)+"/"+fmtBytes(total);
}catch(Exception ex){}
String batt="--";
try{
Intent bi=registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
int lv=bi.getIntExtra(BatteryManager.EXTRA_LEVEL,-1), sc=bi.getIntExtra(BatteryManager.EXTRA_SCALE,100);
int temp=bi.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,-1);
batt=(lv>=0?(lv*100/sc)+"%":"--")+(temp>0?" "+String.format(Locale.US,"%.1f",temp/10.0)+"°C":"");
}catch(Exception ex){}
String net="↓-- ↑--";
try{
long rx=TrafficStats.getTotalRxBytes(), tx=TrafficStats.getTotalTxBytes();
long now=System.currentTimeMillis();
if(prevRx>=0 && rx>=prevRx && tx>=prevTx && now>prevNetTime){
double sec=(now-prevNetTime)/1000.0;
net="↓"+fmtBytes((long)((rx-prevRx)/sec))+"/s ↑"+fmtBytes((long)((tx-prevTx)/sec))+"/s";
}
prevRx=rx; prevTx=tx; prevNetTime=now;
}catch(Exception ex){}
return "CPU "+cpu+" · 内存 "+mem+" · 存储 "+disk+"\n电池 "+batt+" · "+net;
}
void addHeader(){
boolean e=elder();
clock = new TextView(this);
clock.setTextColor(e?0xFFFFFFFF:PRIMARY); clock.setTextSize(e?64:44);
clock.setTypeface(Typeface.create("sans-serif-medium", e?Typeface.BOLD:Typeface.NORMAL));
clock.setShadowLayer(dp(3),0,dp(1),0xAA000000);
clock.setOnClickListener(v->{ try{ startActivity(new Intent(AlarmClock.ACTION_SHOW_ALARMS)); }catch(Exception ex){} });
date = new TextView(this);
date.setTextColor(e?0xFFFFFFFF:0xFFE8EAED); date.setTextSize(e?22:15);
if(e) date.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
date.setShadowLayer(dp(2),0,dp(1),0xAA000000);
LinearLayout.LayoutParams dlp=new LinearLayout.LayoutParams(-1,-2);
dlp.topMargin=dp(4); dlp.bottomMargin=dp(12); date.setLayoutParams(dlp);
date.setOnClickListener(v->{ try{ startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR)); }catch(Exception ex){} });
listBox.addView(clock); listBox.addView(date);
if(pref("weather",true)){
weatherView=smallLine(weatherLine(),e?0xFFFFFFFF:0xFFE8EAED,e?20:15);
weatherView.setPadding(0,0,0,dp(8));
weatherView.setOnClickListener(v->showWeather());
listBox.addView(weatherView);
fetchWeather(false);
} else weatherView=null;
if(pref("conky",true) && !e){
conkyView=new TextView(this);
conkyView.setTextColor(0xCCB8BEC7); conkyView.setTextSize(11);
conkyView.setTypeface(Typeface.MONOSPACE);
conkyView.setShadowLayer(dp(2),0,dp(1),0xAA000000);
conkyView.setPadding(0,dp(2),0,dp(10));
conkyView.setText(conkyText());
listBox.addView(conkyView);
handler.removeCallbacks(conkyTick);
if(resumed) handler.postDelayed(conkyTick,2000);
} else conkyView=null;
tick();
String cal=e?null:calendarLine();
if(cal!=null){ TextView t=smallLine("\uD83D\uDCC5 "+cal,SECONDARY,13);
t.setPadding(0,0,0,dp(8)); listBox.addView(t); }
if(!e && pref("notif",true) && notifEnabled() && NotifService.count>0){
TextView t=smallLine("通知 "+NotifService.count+" 条",SECONDARY,13);
t.setPadding(0,0,0,dp(8)); listBox.addView(t);
}
android.media.session.MediaController mc=e?null:mediaController();
if(mc!=null && mc.getMetadata()!=null){
String title=mc.getMetadata().getString(MediaMetadata.METADATA_KEY_TITLE);
String artist=mc.getMetadata().getString(MediaMetadata.METADATA_KEY_ARTIST);
if(title!=null){
TextView t=smallLine("\u25B6 "+title+(artist==null?"":" · "+artist),SECONDARY,13);
t.setPadding(0,0,0,dp(8));
t.setOnClickListener(v->{
try{
if(mc.getPlaybackState()!=null && mc.getPlaybackState().getState()==PlaybackState.STATE_PLAYING)
mc.getTransportControls().pause(); else mc.getTransportControls().play();
}catch(Exception ex){}
});
listBox.addView(t);
}
}
}
void addSearchLine(){
boolean e=elder();
LinearLayout line=new LinearLayout(this);
line.setOrientation(LinearLayout.HORIZONTAL);
searchBtn = smallLine("\u2315 搜索",e?0xFFFFFFFF:SECONDARY,e?18:13);
searchBtn.setPadding(0,dp(e?14:8),dp(32),dp(e?14:8));
TextView setBtn = smallLine("\u2699 设置",e?0xFFFFFFFF:SECONDARY,e?18:13);
setBtn.setPadding(0,dp(e?14:8),0,dp(e?14:8));
setBtn.setOnClickListener(v->showSettings());
line.addView(searchBtn);
line.addView(setBtn);
search = new EditText(this);
search.setHint("搜索应用 / 拼音 / 网页");
search.setHintTextColor(e?0xFFCCCCCC:SECONDARY); search.setTextColor(e?0xFFFFFFFF:PRIMARY); search.setTextSize(e?20:15);
search.setBackground(null); search.setSingleLine(true); search.setPadding(0,0,0,0);
search.setLayoutParams(new LinearLayout.LayoutParams(-1,dp(e?56:44)));
search.addTextChangedListener(new TextWatcher(){
public void beforeTextChanged(CharSequence s,int a,int c,int d){}
public void onTextChanged(CharSequence s,int a,int c,int d){
if(rendering) return;
query=s.toString().trim().toLowerCase();
render(false);
}
public void afterTextChanged(Editable s){}
});
searchBtn.setOnClickListener(v -> {
searchOpen=true; render(false);
handler.post(()->{
if(search!=null){ search.requestFocus();
InputMethodManager imm=(InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
if(imm!=null) imm.showSoftInput(search, InputMethodManager.SHOW_IMPLICIT); }
});
});
if(searchOpen){
search.setVisibility(View.VISIBLE);
line.setVisibility(View.GONE);
rendering=true; search.setText(query); search.setSelection(query.length()); rendering=false;
}else search.setVisibility(View.GONE);
listBox.addView(line);
listBox.addView(search);
}
interface SettingAction{ void run(Switch sw); }
Dialog settingsDialog;
void settingSection(LinearLayout parent,String text){
TextView t=new TextView(this);
t.setText(text); t.setTextColor(0xFF93A893); t.setTextSize(elder()?16:13);
t.setPadding(dp(72),dp(34),dp(28),dp(6));
parent.addView(t);
}
LinearLayout settingRowBase(LinearLayout parent,String icon,String title,String sub){
LinearLayout row=new LinearLayout(this);
row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
row.setPadding(dp(24),dp(14),dp(28),dp(14));
TextView ic=new TextView(this);
ic.setText(icon); ic.setSingleLine(true); ic.setTextColor(0xFFDCE8DC); ic.setTextSize(elder()?24:20); ic.setGravity(Gravity.CENTER);
row.addView(ic,new LinearLayout.LayoutParams(dp(28),-2));
LinearLayout texts=new LinearLayout(this);
texts.setOrientation(LinearLayout.VERTICAL);
LinearLayout.LayoutParams tlp=new LinearLayout.LayoutParams(0,-2,1f);
tlp.leftMargin=dp(20); texts.setLayoutParams(tlp);
TextView tt=new TextView(this);
tt.setText(title); tt.setTextColor(0xFFF2F5F2); tt.setTextSize(elder()?20:17);
tt.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
texts.addView(tt);
TextView st=new TextView(this);
st.setText(sub); st.setTextColor(0xFF9AA79B); st.setTextSize(elder()?15:13);
LinearLayout.LayoutParams slp=new LinearLayout.LayoutParams(-1,-2);
slp.topMargin=dp(3); st.setLayoutParams(slp);
texts.addView(st);
row.addView(texts);
parent.addView(row);
return row;
}
void addToggleRow(LinearLayout parent,String icon,String title,String sub,boolean checked,SettingAction action){
LinearLayout row=settingRowBase(parent,icon,title,sub);
Switch sw=new Switch(this);
sw.setChecked(checked); sw.setShowText(false);
android.graphics.drawable.StateListDrawable track=new android.graphics.drawable.StateListDrawable();
android.graphics.drawable.GradientDrawable tOn=new android.graphics.drawable.GradientDrawable();
tOn.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE); tOn.setCornerRadius(dp(16));
tOn.setColor(0xFFB7D1A8); tOn.setSize(dp(52),dp(32));
android.graphics.drawable.GradientDrawable tOff=new android.graphics.drawable.GradientDrawable();
tOff.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE); tOff.setCornerRadius(dp(16));
tOff.setColor(0xFF465246); tOff.setSize(dp(52),dp(32));
track.addState(new int[]{android.R.attr.state_checked},tOn);
track.addState(new int[]{},tOff);
sw.setTrackDrawable(track);
android.graphics.drawable.StateListDrawable thumb=new android.graphics.drawable.StateListDrawable();
android.graphics.drawable.GradientDrawable thOn=new android.graphics.drawable.GradientDrawable();
thOn.setShape(android.graphics.drawable.GradientDrawable.OVAL); thOn.setColor(0xFF22301F); thOn.setSize(dp(24),dp(24));
android.graphics.drawable.GradientDrawable thOff=new android.graphics.drawable.GradientDrawable();
thOff.setShape(android.graphics.drawable.GradientDrawable.OVAL); thOff.setColor(0xFFD8DCD8); thOff.setSize(dp(24),dp(24));
thumb.addState(new int[]{android.R.attr.state_checked},thOn);
thumb.addState(new int[]{},thOff);
sw.setThumbDrawable(thumb);
row.addView(sw);
sw.setOnCheckedChangeListener((v,on)->action.run(sw));
row.setOnClickListener(v->{ haptic(row); sw.setChecked(!sw.isChecked()); });
}
void addActionRow(LinearLayout parent,String icon,String title,String sub,Runnable action){
LinearLayout row=settingRowBase(parent,icon,title,sub);
TextView arrow=new TextView(this);
arrow.setText("\u203a"); arrow.setTextColor(0xFF9AA79B); arrow.setTextSize(24); arrow.setGravity(Gravity.CENTER);
row.addView(arrow,new LinearLayout.LayoutParams(dp(28),-2));
row.setOnClickListener(v->{ haptic(row); action.run(); });
}
void dismissSettings(){ if(settingsDialog!=null){ settingsDialog.dismiss(); settingsDialog=null; } }
void showSettings(){
dismissSettings();
ScrollView sv=new ScrollView(this);
sv.setBackgroundColor(0xFF0B120B);
sv.setVerticalScrollBarEnabled(false);
LinearLayout page=new LinearLayout(this);
page.setOrientation(LinearLayout.VERTICAL);
page.setPadding(0,0,0,dp(56));
sv.addView(page);
TextView title=new TextView(this);
title.setText("\u8bbe\u7f6e"); title.setTextColor(0xFFF2F5F2);
title.setTextSize(elder()?32:28); title.setGravity(Gravity.CENTER);
title.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));
title.setPadding(0,dp(56),0,dp(10));
page.addView(title);
settingSection(page,"\u5373\u65f6\u8bbf\u95ee");
addToggleRow(page,"\u2709","\u4e3b\u5c4f\u5e55\u901a\u77e5",
notifEnabled()?"\u76f4\u63a5\u4ece\u4e3b\u5c4f\u5e55\u9605\u8bfb\u6d88\u606f":"\u70b9\u6b64\u6388\u6743\u540e\u5728\u4e3b\u5c4f\u5e55\u9605\u8bfb\u6d88\u606f",
pref("notif",true)&&notifEnabled(),sw->{
if(!notifEnabled()){ dismissSettings();
try{ startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); }catch(Exception e){}
return; }
setPref("notif",sw.isChecked()); render(false);
});
boolean calGranted=checkSelfPermission(android.Manifest.permission.READ_CALENDAR)==PackageManager.PERMISSION_GRANTED;
addToggleRow(page,"\u25a4","\u65e5\u5386\u9884\u89c8",
calGranted?"\u5728\u4e3b\u5c4f\u5e55\u4e0a\u67e5\u770b\u5373\u5c06\u5230\u6765\u7684\u4e8b\u4ef6":"\u70b9\u6b64\u6388\u6743\u540e\u67e5\u770b\u5373\u5c06\u5230\u6765\u7684\u4e8b\u4ef6",
pref("calendar",true)&&calGranted,sw->{
if(checkSelfPermission(android.Manifest.permission.READ_CALENDAR)!=PackageManager.PERMISSION_GRANTED){
dismissSettings();
requestPermissions(new String[]{android.Manifest.permission.READ_CALENDAR},1); return;
}
setPref("calendar",sw.isChecked()); render(false);
});
addToggleRow(page,"\u2601\uFE0E","\u5929\u6c14\u9884\u62a5","\u70b9\u6309\u5f53\u524d\u5929\u6c14\u53ef\u67e5\u770b\u5b8c\u6574\u9884\u62a5",
pref("weather",true),sw->{ setPref("weather",sw.isChecked()); render(false); });
addToggleRow(page,"\u25c8","\u8d44\u6e90\u9762\u677f","CPU\u3001\u5185\u5b58\u3001\u5b58\u50a8\u4e0e\u7f51\u901f",
pref("conky",true),sw->{ setPref("conky",sw.isChecked()); render(false); });
settingSection(page,"\u8001\u4eba\u9002\u7528");
addToggleRow(page,"Aa","\u8001\u4eba\u6a21\u5f0f","\u5927\u5b57\u3001\u9ad8\u5bf9\u6bd4\u3001\u9632\u8bef\u89e6",
elder(),sw->{ setPref("elder",sw.isChecked()); render(false); showSettings(); });
addToggleRow(page,"\u2606","\u53ea\u663e\u793a\u6536\u85cf","\u8001\u4eba\u6a21\u5f0f\u4e0b\u9996\u9875\u53ea\u7559\u6536\u85cf\u5927\u6309\u94ae",
pref("elderFavOnly",false),sw->{ setPref("elderFavOnly",sw.isChecked()); render(false); });
settingSection(page,"\u5e94\u7528\u6574\u7406");
addToggleRow(page,"\u2726","\u63a8\u8350\u5e38\u7528\u5e94\u7528","\u76f4\u63a5\u4ece\u6536\u85cf\u8bbf\u95ee\u5e38\u7528\u5e94\u7528",
pref("rec",true),sw->{ setPref("rec",sw.isChecked()); render(false); });
addToggleRow(page,"\u25f7","\u6309\u4f7f\u7528\u60c5\u51b5\u6392\u5e8f","\u4f18\u5148\u6392\u5217\u6bcf\u4e2a\u9996\u5b57\u6bcd\u7684\u5e38\u7528\u5e94\u7528",
pref("sortUsage",true),sw->{ setPref("sortUsage",sw.isChecked()); render(false); });
addActionRow(page,"\u2298","\u9690\u85cf\u5e94\u7528","\u5728\u5e94\u7528\u5217\u8868\u4e2d\u9690\u85cf\u5e94\u7528\uff08"+hidden.size()+"\uff09",
()->{ dismissSettings(); hiddenManager(); });
addActionRow(page,"\u229e","\u5c0f\u90e8\u4ef6\u7ba1\u7406","\u79fb\u9664\u4e3b\u5c4f\u5e55\u5c0f\u90e8\u4ef6\uff08"+widgetIds().size()+"\uff09",
()->{ dismissSettings(); widgetManager(); });
settingSection(page,"\u5feb\u6377\u65b9\u5f0f\u548c\u624b\u52bf");
addToggleRow(page,"\u2699","\u5feb\u6377\u9501\u5b9a",
LockService.instance!=null?"\u53cc\u51fb\u5b57\u6bcd\u8868\u53ef\u9501\u5b9a\u8bbe\u5907":"\u70b9\u6b64\u5f00\u542f\uff0c\u53cc\u51fb\u5b57\u6bcd\u8868\u9501\u5b9a",
LockService.instance!=null,sw->{
if(LockService.instance==null){ dismissSettings();
try{ startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }catch(Exception e){}
return; }
sw.setChecked(true);
Toast.makeText(this,"\u5df2\u5f00\u542f\uff0c\u53cc\u51fb\u53f3\u4fa7\u5b57\u6bcd\u8868\u9501\u5b9a",Toast.LENGTH_SHORT).show();
});
addToggleRow(page,"\u224b","\u89e6\u89c9\u53cd\u9988","\u8ddf\u968f\u7cfb\u7edf",
pref("haptic",true),sw->setPref("haptic",sw.isChecked()));
settingSection(page,"\u9ad8\u7ea7");
addToggleRow(page,"%","\u663e\u793a\u7535\u91cf\u767e\u5206\u6bd4","\u5728\u65e5\u671f\u65c1\u663e\u793a",
pref("battery",true),sw->{ setPref("battery",sw.isChecked()); render(false); });
addToggleRow(page,"\u27f3","\u5141\u8bb8\u4e3b\u5c4f\u5e55\u65cb\u8f6c","\u65cb\u8f6c\u8bbe\u5907\u65f6",
pref("rotate",false),sw->{ setPref("rotate",sw.isChecked()); applyOrientation(); });
addToggleRow(page,"\u21bb","自动更新","家里走 N1 盒子，外面走 GitHub",
pref("auto_update",true),sw->setPref("auto_update",sw.isChecked()));
addActionRow(page,"\u2193","检查更新","当前 "+Updater.curName(this)+" · "+prefs.getString("update_status","尚未检查"),
()->{ dismissSettings(); Updater.check(this,true); });
settingSection(page,"关于");
addActionRow(page,"\u2709","Angel Launcher "+Updater.curName(this),"设计者 Thomas，开发 Muse · angelife.t@gmail.com",
()->{ try{ startActivity(new Intent(Intent.ACTION_SENDTO,Uri.parse("mailto:angelife.t@gmail.com"))); }catch(Exception e){ Toast.makeText(this,"angelife.t@gmail.com",Toast.LENGTH_LONG).show(); } });
settingsDialog=new Dialog(this);
settingsDialog.setContentView(sv);
Window w=settingsDialog.getWindow();
if(w!=null){
w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF0B120B));
w.setLayout(-1,-1); w.setDimAmount(0f);
w.setStatusBarColor(0xFF0B120B); w.setNavigationBarColor(0xFF0B120B);
}
settingsDialog.setOnDismissListener(d->settingsDialog=null);
settingsDialog.show();
}
void hiddenManager(){
List<App> hs=new ArrayList<>();
for(String k:hidden){ App a=byKey.get(k); if(a!=null) hs.add(a); }
if(hs.isEmpty()){ Toast.makeText(this,"没有隐藏的应用",Toast.LENGTH_SHORT).show(); return; }
String[] labels=new String[hs.size()];
for(int i=0;i<hs.size();i++) labels[i]=hs.get(i).label+"（点此取消隐藏）";
new AlertDialog.Builder(this).setTitle("隐藏应用").setItems(labels,(d,w)->{
hidden.remove(key(hs.get(w))); saveState(); render(false); hiddenManager();
}).show();
}
void render(boolean top){
rendering=true;
applyChrome();
listBox.removeAllViews();
addHeader();
if(searchOpen && !query.isEmpty()){
addSearchLine();
for(App a:apps){
if(hidden.contains(key(a))) continue;
if(a.label.toLowerCase().contains(query)||a.pkg.toLowerCase().contains(query)
||a.sortKey.contains(query)||a.initials.contains(query))
listBox.addView(row(a));
}
TextView web=smallLine("\u2315 网页搜索："+query,elder()?0xFFFFFFFF:SECONDARY,elder()?18:14);
web.setPadding(0,dp(14),0,dp(14));
web.setOnClickListener(v->{
try{ startActivity(new Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY,query)); }
catch(Exception e){ Toast.makeText(this,"没有可用的搜索应用",Toast.LENGTH_SHORT).show(); }
});
listBox.addView(web);
}else if(modeLetter!=null){
TextView gh=new TextView(this);
gh.setText(modeLetter); gh.setTextColor(elder()?0xFFFFFFFF:PRIMARY); gh.setTextSize(elder()?34:22);
gh.setTypeface(Typeface.create("sans-serif-medium", elder()?Typeface.BOLD:Typeface.NORMAL));
gh.setShadowLayer(dp(2),0,dp(1),0xAA000000);
LinearLayout.LayoutParams glp=new LinearLayout.LayoutParams(-1,-2);
glp.topMargin=dp(10); glp.bottomMargin=dp(6); gh.setLayoutParams(glp);
listBox.addView(gh);
List<App> group=new ArrayList<>();
for(App a:apps) if(a.initial.equals(modeLetter) && !hidden.contains(key(a))) group.add(a);
if(pref("sortUsage",true))
Collections.sort(group,(x,y)-> score(x)!=score(y)?Long.compare(score(y),score(x)):x.sortKey.compareTo(y.sortKey));
for(App a:group) listBox.addView(row(a));
if(group.isEmpty()) listBox.addView(smallLine("这一组没有应用",elder()?0xFFFFFFFF:SECONDARY,elder()?18:14));
}else{
List<App> favApps=new ArrayList<>();
for(String k:favorites){ App a=byKey.get(k); if(a!=null && !hidden.contains(k)) favApps.add(a); }
for(App a:favApps) listBox.addView(row(a));
if(favApps.isEmpty()) listBox.addView(smallLine("长按应用添加收藏",elder()?0xFFFFFFFF:SECONDARY,elder()?18:13));
boolean favOnly=elder()&&pref("elderFavOnly",false);
if(!favOnly && pref("rec",true)){
int room=Math.max(0,(elder()?6:8)-favApps.size());
List<App> cand=new ArrayList<>();
for(App a:apps) if(!favorites.contains(key(a)) && !hidden.contains(key(a)) && score(a)>0) cand.add(a);
Collections.sort(cand,(x,y)-> score(x)!=score(y)?Long.compare(score(y),score(x)):x.sortKey.compareTo(y.sortKey));
for(int i=0;i<Math.min(room,cand.size());i++) listBox.addView(row(cand.get(i)));
}
if(!favOnly){
for(Map.Entry<String,List<String>> en:folders.entrySet())
listBox.addView(folderRow(en.getKey(),en.getValue()));
addWidgets();
}
addSearchLine();
}
buildIndex();
rendering=false;
if(top) scroll.scrollTo(0,0);
if(!entered){ entered=true; listBox.setAlpha(0f); listBox.setTranslationY(dp(8));
listBox.animate().alpha(1f).translationY(0).setDuration(220).setInterpolator(new DecelerateInterpolator()).start(); }
}
void buildIndex(){
if(idx==null) return;
TreeSet<String> letters=new TreeSet<>();
boolean hasHash=false;
for(App a:apps){
if(hidden.contains(key(a))) continue;
if(a.initial.equals("#")) hasHash=true; else letters.add(a.initial);
}
List<String> ls=new ArrayList<>();
ls.add("\u2606"); ls.addAll(letters);
if(hasHash) ls.add("\u25cb");
idx.removeAllViews();
for(String L:ls){
TextView t=new TextView(this);
t.setText(L); t.setTextColor(elder()?0xFFFFFFFF:0xFFD8DCE2); t.setTextSize(elder()?19:13); t.setGravity(Gravity.CENTER);
t.setTypeface(Typeface.create("sans-serif-medium", elder()?Typeface.BOLD:Typeface.NORMAL));
t.setShadowLayer(dp(2),0,dp(1),0xAA000000);
idx.addView(t,new LinearLayout.LayoutParams(-1,dp(elder()?28:20)));
}
}
protected void onStart(){ super.onStart(); try{ widgetHost.startListening(); }catch(Exception e){} }
protected void onStop(){ super.onStop(); try{ widgetHost.stopListening(); }catch(Exception e){} }
protected void onNewIntent(Intent i){
super.onNewIntent(i);
modeLetter=null; searchOpen=false; query="";
dismissSettings();
if(!apps.isEmpty()) render(true);
}
protected void onPause(){
super.onPause();
resumed=false;
handler.removeCallbacks(conkyTick);
}
protected void onResume(){
super.onResume();
resumed=true;
if(pref("notif",true) && notifEnabled() && !NotifService.connected){
try{ NotifService.requestRebind(new ComponentName(this,NotifService.class)); }catch(Exception e){}
}
handler.removeCallbacks(conkyTick);
if(conkyView!=null) handler.postDelayed(conkyTick,2000);
Updater.check(this,false);
if(!apps.isEmpty() && System.currentTimeMillis()-lastLoad>60000){
handler.post(()->{ loadApps(); lastLoad=System.currentTimeMillis(); render(false); });
}else if(!apps.isEmpty()) render(false);
}
public void onRequestPermissionsResult(int code,String[] perms,int[] res){
super.onRequestPermissionsResult(code,perms,res);
if(code==1) setPref("calendar", res.length>0 && res[0]==PackageManager.PERMISSION_GRANTED);
render(false);
}
public void onConfigurationChanged(android.content.res.Configuration c){
super.onConfigurationChanged(c);
if(!apps.isEmpty()) render(false);
}
public void onBackPressed(){
if(settingsDialog!=null && settingsDialog.isShowing()){ dismissSettings(); }
else if(searchOpen && !query.isEmpty()){ query=""; render(false); }
else if(searchOpen){ searchOpen=false; query=""; render(true); }
else if(modeLetter!=null){ modeLetter=null; render(true); }
// home: swallow back, launcher must not exit
}
}
