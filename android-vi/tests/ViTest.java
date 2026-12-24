package org.opencpn.vi;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import android.app.*; import android.content.*; import android.graphics.*; import android.hardware.*; import android.location.*; import android.os.*; import android.view.*; import android.widget.*;
import org.junit.*; import org.junit.runner.RunWith; import org.opencpn.MyQtActivity; import org.opencpn.MenuController; import org.opencpn.NativeBridgeManager; import org.opencpn.OCPNNativeLib; import org.opencpn.OCPNSettingsActivity; import org.robolectric.*; import org.robolectric.android.controller.ActivityController; import org.robolectric.annotation.*; import org.robolectric.shadows.*;
import java.io.*; import java.nio.file.*; import java.time.Duration; import java.util.*; import java.util.zip.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34, application=Application.class, qualifiers="w393dp-h851dp-xxhdpi", instrumentedPackages={"org.opencpn.vi"})
@GraphicsMode(GraphicsMode.Mode.NATIVE) @LooperMode(LooperMode.Mode.PAUSED)
public class ViTest {
  @Implements(value=LicenseActivity.class,isInAndroidSdk=false) public static class Lic extends ShadowActivity { static boolean ok=true; @Implementation protected static boolean hasValidLicense(Context c){return ok;} }
  static Bitmap shot(View v,String n) throws Exception { v.jumpDrawablesToCurrentState(); Bitmap b=Bitmap.createBitmap(v.getWidth(),v.getHeight(),Bitmap.Config.ARGB_8888); Canvas c=new Canvas(b); v.draw(c); try(FileOutputStream o=new FileOutputStream("shots/"+n+".png")){b.compress(Bitmap.CompressFormat.PNG,100,o);} return b; }
  static void idle(long ms){ shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)); }
  static <T extends View> T find(View v, Class<T> k, String s){ if(k.isInstance(v)&&(s==null||String.valueOf(v instanceof TextView?((TextView)v).getText():v.getContentDescription()).contains(s)&&v.getVisibility()==0)) return k.cast(v); if(v instanceof ViewGroup) for(int i=0;i<((ViewGroup)v).getChildCount();i++){ T r=find(((ViewGroup)v).getChildAt(i),k,s); if(r!=null) return r;} return null; }
  static void touch(View root,int a,float x,float y){ long t=SystemClock.uptimeMillis(); MotionEvent e=MotionEvent.obtain(t,t,a,x,y,0); root.dispatchTouchEvent(e); }
  static void tap(View root,float x,float y){ touch(root,0,x,y); touch(root,1,x,y); idle(50); }
  ActivityController<MyQtActivity> ac; MyQtActivity a; View decor;
  @Before public void env() throws Exception { ContentProvider cp=Robolectric.buildContentProvider(ViInit.class).create("org.opencpn.opencpn.vi").get(); ShadowContentResolver.registerProviderInternal("org.opencpn.opencpn.vi",cp);
    Context c=RuntimeEnvironment.getApplication(); c.getSharedPreferences("ocpn_vi_kho",0).edit().putString("catalog",new String(Files.readAllBytes(Paths.get("assets/vi_kho.json")),"UTF-8")).commit(); }
  void openQt(){ shadowOf((Application)RuntimeEnvironment.getApplication()).grantPermissions("android.permission.ACCESS_FINE_LOCATION"); ac=Robolectric.buildActivity(MyQtActivity.class).setup(); a=ac.get(); decor=a.getWindow().getDecorView(); idle(600); }
  CompassView rose(){ return find(decor,CompassView.class,null); }
  View host(){ return (View)rose().getParent(); }

  @Test public void overlay_lifecycle_and_touch() throws Exception {
    openQt();
    assertTrue(ViInit.qtAlive());
    assertEquals("ẩn khi OpenCPN chưa sẵn sàng", View.GONE, host().getVisibility());
    a.app.setBackButtonState(1); idle(1200);
    assertEquals(View.VISIBLE, host().getVisibility());
    int[] q=new int[2],h=new int[2]; a.q.getLocationInWindow(q); host().getLocationInWindow(h);
    assertEquals(q[1],h[1]); assertEquals(a.q.getHeight(),host().getHeight());
    LocationManager lm=(LocationManager)a.getSystemService(Context.LOCATION_SERVICE);
    Location l=new Location("gps"); l.setLatitude(20.86); l.setLongitude(106.72); l.setSpeed(2.984f); l.setBearing(250); l.setTime(System.currentTimeMillis()); l.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
    shadowOf(lm).simulateLocation(l); idle(300);
    CompassView r=rose(); assertEquals(5.8,r.sog,0.05); assertEquals(250,r.cog,0.1); assertEquals(250,r.heading(),0.1);
    shot(decor,"overlay_gps");
    // chạm vùng hải đồ phải tới OpenCPN; chạm la bàn thì không
    int t0=a.q.touches; tap(decor,540,1900); assertTrue(a.q.touches>t0);
    int t1=a.q.touches; int[] p=new int[2]; r.getLocationInWindow(p); float cx=p[0]+r.getWidth()/2f, cy=p[1]+r.getWidth()/2f;
    tap(decor,cx,cy); assertEquals(t1,a.q.touches); assertTrue(r.headUp); idle(1500); shot(decor,"overlay_headup"); tap(decor,cx,cy); assertFalse(r.headUp);
    // kéo
    float x0=r.getX(); touch(decor,0,cx,cy); touch(decor,2,cx+120,cy+200); touch(decor,2,cx+300,cy+400); touch(decor,1,cx+300,cy+400);
    assertEquals(x0+300,r.getX(),2); assertFalse("kéo không được tính là chạm",r.headUp);
    // mở hộp thoại cài đặt -> ẩn, và chạm xuyên qua
    a.app.setBackButtonState(0); idle(400); assertEquals(View.GONE,host().getVisibility());
    a.app.setBackButtonState(1); idle(400); assertEquals(View.VISIBLE,host().getVisibility());
    // nút bật/tắt
    View b=find(decor,View.class,null); for(View v: new View[]{r}) {} 
    View icon=((ViewGroup)((ViewGroup)host()).getChildAt(1)).getChildAt(0); icon.getLocationInWindow(p); tap(decor,p[0]+20,p[1]+20);
    assertEquals(View.INVISIBLE,r.getVisibility()); tap(decor,p[0]+20,p[1]+20); assertEquals(View.VISIBLE,r.getVisibility());
    // nút Kho
    TextView k=find(decor,TextView.class,"Kho"); k.getLocationInWindow(p); tap(decor,p[0]+20,p[1]+20);
    assertEquals(ChartStoreActivity.class.getName(), shadowOf(a).getNextStartedActivity().getComponent().getClassName());
    // tạm dừng: không giữ cảm biến/GPS
    ac.pause(); assertTrue(shadowOf(lm).getLocationRequests("gps").isEmpty()); ac.resume(); idle(400); assertEquals(View.VISIBLE,host().getVisibility());
    // giữ lâu -> menu
    r.getLocationInWindow(p); touch(decor,0,p[0]+100,p[1]+100); idle(700); touch(decor,1,p[0]+100,p[1]+100);
    assertNotNull(ShadowAlertDialog.getLatestAlertDialog());
    ac.pause().stop().destroy(); assertFalse(ViInit.qtAlive());
  }
  @Test public void exit_command() throws Exception { openQt(); Bundle b=a.getContentResolver().call(ViInit.URI,"exit",null,null); assertTrue(b.getBoolean("qt")); idle(50); assertTrue(a.app.closed); }

  @Test public void sensors() throws Exception {
    PhoneNav n=new PhoneNav(RuntimeEnvironment.getApplication()); SensorManager sm=(SensorManager)RuntimeEnvironment.getApplication().getSystemService(Context.SENSOR_SERVICE);
    ShadowSensorManager ss=shadowOf(sm); for(int t:new int[]{11,9,4}) ss.addSensor(ShadowSensor.newInstance(t));
    n.start(); double az=Math.toRadians(90); // mũi máy chỉ hướng Đông: quay -90° quanh trục Z
    for(int i=0;i<5;i++){ ss.sendSensorEventToListeners(SensorEventBuilder.newBuilder().setSensor(sm.getDefaultSensor(11)).setValues(new float[]{0,0,(float)Math.sin(-az/2),(float)Math.cos(az/2)}).build());
      ss.sendSensorEventToListeners(SensorEventBuilder.newBuilder().setSensor(sm.getDefaultSensor(9)).setValues(new float[]{0,0,9.81f}).build()); }
    assertEquals(90,n.heading(),0.5);
    for(int i=0;i<1500;i++){ SystemClock.setCurrentTimeMillis(SystemClock.uptimeMillis()+20); ss.sendSensorEventToListeners(SensorEventBuilder.newBuilder().setTimestamp((i+1)*20_000_000L).setSensor(sm.getDefaultSensor(4)).setValues(new float[]{0,0,(float)-Math.toRadians(0.2)}).build()); }
    assertEquals("quay phải 0,2°/s = 12°/phút",12,n.rot(),1.5); n.stop();
  }
  @Test public void rose_like_original() throws Exception {
    CompassView v=new CompassView(RuntimeEnvironment.getApplication()); v.hdg=253.7; v.cog=250; v.sog=5.8; v.rot=12; v.fromPhone=true;
    v.measure(View.MeasureSpec.makeMeasureSpec(560,1<<30),0); v.layout(0,0,v.getMeasuredWidth(),v.getMeasuredHeight()); shot(v,"rose");
    CompassView e=new CompassView(RuntimeEnvironment.getApplication()); e.night=true; e.headUp=true; e.measure(View.MeasureSpec.makeMeasureSpec(560,1<<30),0); e.layout(0,0,560,e.getMeasuredHeight()); shot(e,"rose_empty_night");
    assertEquals("000.0°",CompassView.fmt(359.97)); assertEquals("007.5°",CompassView.fmt(7.5)); assertEquals(-20,CompassView.delta(350,10),0.01);
  }

  // ---------- kho ----------
  static File base(){ return RuntimeEnvironment.getApplication().getExternalFilesDir(null); }
  static void zip(File f,String... names) throws Exception { f.getParentFile().mkdirs(); try(ZipOutputStream z=new ZipOutputStream(new FileOutputStream(f))){ for(String n:names){ z.putNextEntry(new ZipEntry(n)); z.write(new byte[5000]); z.closeEntry(); } } }
  static void waitFor(java.util.concurrent.Callable<Boolean> c) throws Exception { for(int i=0;i<200&&!c.call();i++){ Thread.sleep(20); idle(1100);} assertTrue(c.call()); }
  @Test @Config(shadows=ViTest.Lic.class) public void store_download_then_restart() throws Exception {
    ShadowStatFs.registerStats(ChartConf.storeDir(base()).getAbsolutePath(), 20_000_000, 10_000_000, 10_000_000);
    ActivityController<ChartStoreActivity> c=Robolectric.buildActivity(ChartStoreActivity.class).setup(); ChartStoreActivity s=c.get(); idle(100);
    View d=s.getWindow().getDecorView(); assertEquals(4,s.cats.length()); shot(d,"store");
    find(d,TextView.class,"⬇ Tiếp cận cảng").performClick(); idle(100); View dv=s.dialog.getWindow().getDecorView();
    assertNull(find(dv,TextView.class,"⬇ Tải"));
    find(dv,TextView.class,"Chọn tệp chưa có").performClick(); idle(100); assertNotNull(find(dv,TextView.class,"⬇ Tải 5 tệp"));
    find(dv,TextView.class,"Bỏ chọn").performClick(); List<ChartStoreActivity.Item> it=ChartStoreActivity.items(s.cats.getJSONObject(2)); assertEquals("VN_OSM_L14_02",it.get(0).id);
    find(dv,CheckBox.class,null).setChecked(true); idle(100); dv.measure(View.MeasureSpec.makeMeasureSpec(dv.getWidth(),1<<30),View.MeasureSpec.makeMeasureSpec(dv.getHeight(),1<<30)); dv.layout(0,0,dv.getWidth(),dv.getHeight()); shot(dv,"store_pick");
    find(dv,TextView.class,"⬇ Tải 1 tệp").performClick(); idle(1100);
    DownloadManager dm=(DownloadManager)s.getSystemService(Context.DOWNLOAD_SERVICE); assertEquals(1,shadowOf(dm).getRequestCount()); long id=s.state("dl").getJSONObject("VN_OSM_L14_02").getLong("dl");
    DownloadManager.Request r=shadowOf(dm).getRequest(id); assertTrue(shadowOf(r).getUri().toString().endsWith("/hai-do-nen/charts/VN_OSM_L14_02.zip"));
    shadowOf(r).setStatus(DownloadManager.STATUS_RUNNING); idle(1100); assertEquals(View.VISIBLE,s.progBox.getVisibility()); assertEquals("chưa xong thì chưa mời khởi động lại",View.GONE,s.reload.getVisibility()); shot(d,"store_progress");
    // tải lần hai cùng tệp khi đang tải: không được nhân đôi
    s.enqueue(it.get(0),it.get(0).url,it.get(0).file(),1); assertEquals(1,shadowOf(dm).getRequestCount());
    zip(new File(ChartConf.storeDir(base()),".tai/VN_OSM_L14_02_VN_OSM_L14_02.zip"),"a.kap","b.kap"); shadowOf(r).setStatus(DownloadManager.STATUS_SUCCESSFUL);
    waitFor(()->s.have("VN_OSM_L14_02"));
    assertTrue(new File(base(),"Charts/KhoHaiDo/VN_OSM_L14_02/a.kap").exists()); assertEquals(0,new File(base(),"Charts/KhoHaiDo/.tai").list().length);
    assertTrue(ChartConf.isDirty(base())); assertEquals(View.VISIBLE,s.reload.getVisibility()); assertEquals(View.GONE,s.progBox.getVisibility());
    // mở lại màn hình: vẫn nhớ đã có
    c.pause().stop().destroy(); ActivityController<ChartStoreActivity> c2=Robolectric.buildActivity(ChartStoreActivity.class).setup(); idle(100); assertTrue(c2.get().have("VN_OSM_L14_02")); shot(c2.get().getWindow().getDecorView(),"store_done");
    // khởi động lại OpenCPN: cấu hình được thêm thư mục, chartlist.dat bị xóa
    Files.write(new File(base(),"opencpn.conf").toPath(),"[Settings]\nOpenGL=0\n[ChartDirectories]\nChartDir1=/sdcard/Charts^abc\n[Zoom]\nA=1\n".getBytes()); new File(base(),"chartlist.dat").createNewFile();
    assertTrue(ChartConf.apply(base())); String conf=new String(Files.readAllBytes(new File(base(),"opencpn.conf").toPath()));
    assertEquals("[Settings]\nTileBasemapZoomFactor=16\nOpenGL=0\n[ChartDirectories]\nChartDir1=/sdcard/Charts^abc\nChartDir2="+new File(base(),"Charts/KhoHaiDo").getAbsolutePath()+"^\n[Zoom]\nA=1\n",conf);
    assertFalse(new File(base(),"chartlist.dat").exists()); assertFalse(ChartConf.isDirty(base()));
    // lần sau: không thêm trùng
    ChartConf.markDirty(base()); new File(base(),"chartlist.dat").createNewFile(); assertTrue(ChartConf.apply(base())); assertEquals(conf,new String(Files.readAllBytes(new File(base(),"opencpn.conf").toPath()))); assertFalse(new File(base(),"chartlist.dat").exists());
    assertFalse("không có gì mới thì không đụng vào",ChartConf.apply(base()));
  }
  @Test @Config(shadows=ViTest.Lic.class) public void store_low_space_and_bad_zip() throws Exception {
    ShadowStatFs.registerStats(ChartConf.storeDir(base()).getAbsolutePath(), 100_000, 30_000, 30_000); // ~117 MB
    ActivityController<ChartStoreActivity> c=Robolectric.buildActivity(ChartStoreActivity.class).setup(); ChartStoreActivity s=c.get(); View d=s.getWindow().getDecorView(); idle(100);
    find(d,TextView.class,"⬇ Chi tiết cảng").performClick(); idle(50); View dv=s.dialog.getWindow().getDecorView(); find(dv,TextView.class,"Chọn tệp chưa có").performClick(); idle(50);
    assertNotNull(find(dv,TextView.class,"Không đủ bộ nhớ")); assertNull(find(dv,TextView.class,"⬇ Tải")); dv.measure(View.MeasureSpec.makeMeasureSpec(dv.getWidth(),1<<30),View.MeasureSpec.makeMeasureSpec(dv.getHeight(),1<<30)); dv.layout(0,0,dv.getWidth(),dv.getHeight()); shot(dv,"store_lowspace");
    ChartStoreActivity.Item i=new ChartStoreActivity.Item(new org.json.JSONObject("{\"id\":\"link_1\",\"name\":\"X\",\"url\":\"https://x/y.zip\"}")); s.enqueue(i,i.url,"y.zip",-1);
    DownloadManager dm=(DownloadManager)s.getSystemService(Context.DOWNLOAD_SERVICE); long id=s.state("dl").getJSONObject("link_1").getLong("dl"); zip(new File(ChartConf.storeDir(base()),".tai/link_1_y.zip"),"readme.txt","../../thoat.kap"); shadowOf(shadowOf(dm).getRequest(id)).setStatus(DownloadManager.STATUS_SUCCESSFUL);
    waitFor(()->s.state("dl").length()==0); assertFalse(s.have("link_1")); assertFalse(ChartConf.isDirty(base())); assertFalse(new File(base(),"Charts/thoat.kap").exists()); assertFalse(new File(base(),"Charts/KhoHaiDo/y").exists());
    // tải lỗi thì gỡ khỏi hàng đợi và báo
    s.enqueue(i,i.url,"y.zip",-1); id=s.state("dl").getJSONObject("link_1").getLong("dl"); shadowOf(shadowOf(dm).getRequest(id)).setStatus(DownloadManager.STATUS_FAILED); idle(1100); assertEquals(0,s.state("dl").length());
  }
  @Test public void links() {
    String id="1EIxY33Yc0dEfm-6fGuVpKezJBtqAqoia", w="https://drive.usercontent.google.com/download?id="+id+"&export=download&confirm=t";
    for(String u:new String[]{"https://drive.google.com/file/d/"+id+"/view?usp=sharing","https://drive.google.com/file/u/0/d/"+id+"/view","https://drive.google.com/open?id="+id,"https://drive.google.com/uc?export=download&id="+id}) assertEquals(w,ChartStoreActivity.directUrl(u));
    assertEquals("Hải Phòng.mbtiles",ChartStoreActivity.fileName("attachment; filename=\"x.mbtiles\"; filename*=UTF-8''H%E1%BA%A3i%20Ph%C3%B2ng.mbtiles","https://a/b","n"));
    assertEquals("a_b.kap",ChartStoreActivity.safe("a/b.kap")); assertEquals("hidden",ChartStoreActivity.safe("..hidden"));
  }
  @Test @Config(qualifiers="w851dp-h393dp-land-xxhdpi") public void landscape() throws Exception { openQt(); a.app.setBackButtonState(1); idle(1200); shot(decor,"overlay_land"); View r=rose(),h=host(); assertTrue(r.getY()+r.getHeight()<=h.getHeight()); View c=((ViewGroup)h).getChildAt(1); assertTrue(c.getX()+c.getWidth()<=h.getWidth()); }
  @Test @Config(shadows=ViTest.Lic.class, qualifiers="w1280dp-h800dp-land-xhdpi") public void tablet() throws Exception { openQt(); a.app.setBackButtonState(1); idle(1200); shot(decor,"overlay_tablet"); ActivityController<ChartStoreActivity> c=Robolectric.buildActivity(ChartStoreActivity.class).setup(); idle(100); shot(c.get().getWindow().getDecorView(),"store_tablet"); }

  static List<String> ev(){ return OCPNNativeLib.ev; }
  static View dlg(){ return ShadowDialog.getLatestDialog().getWindow().getDecorView(); }
  static void lay(View v,int w,int h){ v.measure(View.MeasureSpec.makeMeasureSpec(w,1<<30),View.MeasureSpec.makeMeasureSpec(h,1<<30)); v.layout(0,0,w,h); }
  static View tile(String s){ TextView t=find(dlg(),TextView.class,s); assertNotNull(s,t); return (View)t.getParent(); }
  void menuOpen(){ View b=a.findViewById(a.getResources().getIdentifier("btn_overflow","id",a.getPackageName())); b.performClick(); idle(100); }
  static void state(Object mc,String n,boolean v) throws Exception { Object s=Bridge.field(MenuController.class,"menuState").get(mc); Bridge.field(s.getClass(),n).setBoolean(s,v); }
  void ready(){ NativeBridgeManager.getInstance().setQtReady(); openQt(); a.app.setBackButtonState(1); a.app.menu.enableOptionItemAction(1); idle(2300); try{ java.lang.reflect.Method ab=MenuController.class.getDeclaredMethod("applyButtonState"); ab.setAccessible(true); ab.invoke(a.app.menu);}catch(Exception e){throw new RuntimeException(e);} idle(50); ev().clear(); }
  @Test public void menu_with_real_controller() throws Exception {
    ready(); menuOpen(); lay(dlg(),decor.getWidth(),decor.getHeight()); shot(dlg(),"menu");
    int seen=0; for(String x:new String[]{"Tạo tuyến","Ghi vệt","la bàn","Người rơi","Kho hải đồ","Thủy triều","Dòng chảy","Google Maps","Chữ","Độ sâu","Đèn","Toàn màn hình","Cài đặt nhanh","Quản lý tệp","Bản quyền","Thoát"}){ View v=tile(x); assertTrue(x+" cao "+v.getHeight(),v.getHeight()>=200&&v.getWidth()>=200); assertTrue(x,((View)v.getParent()).getHeight()>=v.getHeight()); seen++; } assertEquals(16,seen);
    String[][] m={{"Tạo tuyến","route_create"},{"Ghi vệt","track_toggle"},{"Người rơi","MOB_activate"},{"Thủy triều","tides_toggle"},{"Dòng chảy","currents_toggle"},{"Chữ","enc_text_toggle"},{"Độ sâu","enc_soundings_toggle"},{"Đèn","enc_lights_toggle"},{"Cài đặt nhanh","Settings_basic"}};
    for(String[] x:m){ menuOpen(); ev().clear(); tile(x[0]).performClick(); idle(100); assertEquals(x[0],1,ev().size()); String e=ev().get(0); new org.json.JSONObject(e); assertTrue(e,e.contains("\"menuAction\"")&&e.contains("\""+x[1]+"\"")); assertFalse(ShadowDialog.getLatestDialog().isShowing()); }
    state(a.app.menu,"routeActiveState",true); state(a.app.menu,"trackActive",true); menuOpen(); ev().clear(); tile("Kết thúc tuyến").performClick(); idle(50); assertTrue(ev().get(0).contains("route_finish")); menuOpen(); assertNotNull(tile("Dừng ghi vệt"));
    lay(dlg(),decor.getWidth(),decor.getHeight()); shot(dlg(),"menu_active"); tile("Google Maps").performClick(); idle(50); assertTrue(shadowOf(a).getNextStartedActivity().getDataString().startsWith("geo:20.860000,106.720000?z="));
    menuOpen(); tile("Bản quyền").performClick(); idle(50); Intent li=shadowOf(a).getNextStartedActivity(); assertEquals(LicenseInfoActivity.class.getName(),li.getComponent().getClassName());
    menuOpen(); tile("Quản lý tệp").performClick(); idle(50); assertTrue(shadowOf(a).getNextStartedActivity().getComponent().getClassName().endsWith("FileManagerActivity"));
    menuOpen(); tile("Kho hải đồ").performClick(); idle(50); assertEquals(ChartStoreActivity.class.getName(),shadowOf(a).getNextStartedActivity().getComponent().getClassName());
    menuOpen(); tile("Thoát").performClick(); idle(50); ((AlertDialog)ShadowDialog.getLatestDialog()).getButton(-1).performClick(); idle(50); assertTrue(a.app.closed);
    a.app.menu.enableOptionItemAction(0); idle(50); int n=ShadowDialog.getShownDialogs().size(); menuOpen(); assertEquals("OpenCPN khóa menu thì không mở",n,ShadowDialog.getShownDialogs().size());
  }
  @Test public void mob_button_needs_hold() throws Exception {
    ready(); int[] p=new int[2]; TextView b=find(decor,TextView.class,"MOB"); b.getLocationInWindow(p);
    tap(decor,p[0]+20,p[1]+20); idle(1500); assertEquals("chạm nhanh không được kích hoạt",0,ev().size());
    touch(decor,0,p[0]+20,p[1]+20); idle(700); assertEquals(0,ev().size()); idle(400); assertEquals(1,ev().size()); assertTrue(ev().get(0).contains("MOB_activate")); touch(decor,1,p[0]+20,p[1]+20); idle(50); assertEquals(1,ev().size());
  }
  @Test public void kho_button_states() throws Exception {
    ready(); assertNotNull(find(decor,TextView.class,"☁ Kho")); ChartConf.markDirty(base()); idle(2300); assertNotNull(find(decor,TextView.class,"☁ Nạp mới")); shot(decor,"overlay_new");
    new File(base(),ChartConf.DIRTY).delete(); File t=new File(ChartConf.storeDir(base()),".tai"); t.mkdirs(); new File(t,"x").createNewFile(); idle(2300); assertNotNull("tải xong khi Kho đã đóng",find(decor,TextView.class,"☁ Nạp mới"));
  }
  static final String SET="ChartDir:/sdcard/Charts;ChartDir:/x/Kho;prefb_lookahead:0;prefb_quilt:1;prefb_showgrid:0;prefb_showoutlines:0;prefb_showdepthunits:1;prefb_lockwp:0;prefb_confirmdelete:1;prefb_expertmode:1;prefb_showlightldesc:0;prefb_showimptext:0;prefb_showSCAMIN:1;prefb_showsound:1;prefb_showATONLabels:1;prefs_navmode:North Up;prefs_chartInitDir:/sdcard;prefs_UIScaleFactor:30;prefs_chartScaleFactor:50;prefs_displaycategory:Standard;prefs_vectorgraphicsstyle:Paper Chart;prefs_vectorboundarystyle:Plain;prefs_vectorchartcolors:4 Color;prefs_shallowdepth:2;prefs_safetydepth:3;prefs_deepdepth:6;prefb_internalGPS:1;";
  void settings(String frag,String shot) throws Exception {
    Intent i=new Intent().putExtra("SettingsString",SET).putExtra("SETTINGS_STRING",SET).putExtra("DETECTEDSERIALPORTS_STRING",""); if(frag!=null) i.putExtra(android.preference.PreferenceActivity.EXTRA_SHOW_FRAGMENT,frag).putExtra(android.preference.PreferenceActivity.EXTRA_NO_HEADERS,true);
    ActivityController<OCPNSettingsActivity> c=Robolectric.buildActivity(OCPNSettingsActivity.class,i).setup(); idle(300); shot(c.get().getWindow().getDecorView(),shot);
    java.lang.reflect.Method m=OCPNSettingsActivity.class.getDeclaredMethod("createSettingsString"); m.setAccessible(true); m.invoke(c.get()); String s=(String)Bridge.field(OCPNSettingsActivity.class,"m_newSettings").get(c.get()); System.out.println("SETTINGS "+shot+" "+s); assertTrue("không được mất thư mục hải đồ: "+s,s.contains("ChartDir:/sdcard/Charts;ChartDir:/x/Kho;")); c.pause().stop().destroy(); }
  @Test public void real_settings_headers() throws Exception { settings(null,"set_headers"); }
  @Test public void real_settings_display() throws Exception { settings("org.opencpn.OCPNSettingsFragmentDisplay","set_display"); }
  @Test public void real_settings_charts() throws Exception { settings("org.opencpn.OCPNSettingsFragmentCharts","set_charts"); }
  @Test public void real_settings_conn() throws Exception { settings("org.opencpn.OCPNSettingsFragmentConnections","set_conn"); }
  @Test public void real_settings_vector() throws Exception { settings("org.opencpn.OCPNSettingsActivity$ChartsVectorSettings","set_vector"); }
  @Test public void license_clock_and_info() throws Exception {
    ActivityController<LicenseActivity> c=Robolectric.buildActivity(LicenseActivity.class,new Intent()); LicenseActivity l=c.get(); l.sp=RuntimeEnvironment.getApplication().getSharedPreferences("t",0); l.id="A12345678901"; l.info=true;
    long now=System.currentTimeMillis(); l.sp.edit().putLong("seen",now+400L*86400000).commit(); l.save("X",now); assertEquals("giờ máy chủ sửa được mốc sai",now,l.sp.getLong("seen",0)); l.save("X",0); assertTrue(l.sp.getLong("seen",0)>=now);
    LicenseActivity.Lic k=new LicenseActivity.Lic(); k.type=2; k.exp=now+200L*86400000; l.showInfo(k); View d=l.getWindow().getDecorView(); lay(d,1179,2553); l.keyBox.setText("HD-7K2M-QX4T-9A"); shot(d,"lic_info"); assertNotEquals("chữ phải khác màu nền",Color.WHITE,l.keyBox.getCurrentTextColor());
  }
  @Test public void geo_uri(){ assertTrue(Bridge.geo(20,106,0,3).endsWith("?z=12")); assertTrue(Bridge.geo(20,106,1e9,3).endsWith("?z=19")); assertTrue(Bridge.geo(20,106,1e-9,3).endsWith("?z=3")); }
  @Test @Config(qualifiers="w851dp-h393dp-land-xxhdpi") public void menu_land() throws Exception { ready(); menuOpen(); lay(dlg(),decor.getWidth(),decor.getHeight()); shot(dlg(),"menu_land"); for(String x:new String[]{"Tạo tuyến","Kho hải đồ","Đèn ENC","Thoát"}){ int[] q=new int[2]; View v=tile(x); v.getLocationInWindow(q); assertTrue(x+" phải thấy ngay "+(q[1]+v.getHeight()),q[1]+v.getHeight()<=decor.getHeight()); } }
  @Test @Config(sdk=35) public void bars_android15() throws Exception {
    ActivityController<OCPNSettingsActivity> c=Robolectric.buildActivity(OCPNSettingsActivity.class,new Intent().putExtra("SettingsString",SET)).setup(); idle(100); View v=c.get().findViewById(android.R.id.content);
    v.dispatchApplyWindowInsets(new WindowInsets.Builder().setInsets(WindowInsets.Type.statusBars(),android.graphics.Insets.of(0,120,0,0)).setInsets(WindowInsets.Type.navigationBars(),android.graphics.Insets.of(0,0,0,60)).build());
    assertEquals(120,v.getPaddingTop()); assertEquals(60,v.getPaddingBottom());
  }

  // ---------- link thư mục tổng ----------
  static String entry(String id,String href,String name){ return "<div class=\"flip-entry\" id=\"entry-"+id+"\" tabindex=\"0\" role=\"link\"><div class=\"flip-entry-info\"><a href=\""+href+"\" target=\"_blank\"><div class=\"flip-entry-visual\"></div><div class=\"flip-entry-title\">"+name+"</div></a></div><div class=\"flip-entry-last-modified\"><div>17 thg 11</div></div></div>"; }
  static String dir(String id,String n){ return entry(id,"https://drive.google.com/drive/folders/"+id,n); }
  static String fil(String id,String n){ return entry(id,"https://drive.google.com/file/d/"+id+"/view?usp=drive_web",n); }
  static String page(String t,String... e){ return "<html><head><title>"+t+"</title></head><body><div class=\"flip-entries\">"+String.join("",e)+"</div></body></html>"; }
  static final String ROOT="1RootRootRootRoot01", A="1FolderAAAAAAAAAA01", B="1FolderBBBBBBBBBB01", PRIV="1PrivatePrivate0001";
  static Map<String,String> drive(){ Map<String,String> m=new HashMap<>();
    m.put(ROOT,page("Hải đồ &amp; Biển",dir(A,"Vịnh Bắc Bộ"),dir(B,"Vịnh Thái Lan"),dir(PRIV,"Riêng"),fil("1FileRootZip000001","TongQuat.zip"),fil("1FileReadme0000001","huong dan.pdf"),dir(ROOT,"vòng lặp")));
    m.put(A,page("A",fil("1FileA00000000001","00_Overview.mbtiles"),fil("1FileA00000000002","Hai Phong.kap"),fil("1FileA00000000003","Hai Phong.kap"),fil("1FileRar000000001","CM93.rar")));
    m.put(B,page("B",fil("1FileB00000000001","00_Overview.mbtiles"))); return m; }
  static void stub(){ Map<String,String> m=drive(); ChartStoreActivity.net=u->{ String id=DriveFolder.id(u); if(!m.containsKey(id)) throw new FileNotFoundException(u); return m.get(id); }; ChartStoreActivity.sizer=u->u.contains("1FileRootZip")?3_000_000L:20_000_000L; }
  @Test public void drive_folder_scan() throws Exception {
    stub(); assertEquals(ROOT,DriveFolder.id("https://drive.google.com/drive/u/0/folders/"+ROOT+"?usp=sharing")); assertEquals(ROOT,DriveFolder.id("https://drive.google.com/drive/folders/"+ROOT+"?resourcekey=0-abc&usp=x")); assertEquals("0-abc",DriveFolder.key("https://drive.google.com/drive/folders/"+ROOT+"?resourcekey=0-abc&usp=x"));
    assertNull(DriveFolder.id("https://drive.google.com/file/d/1FileA00000000001/view")); assertNull(DriveFolder.id("https://example.com/folders/abcdefghijkl"));
    DriveFolder.Result r=DriveFolder.scan("https://drive.google.com/drive/folders/"+ROOT,ChartStoreActivity.net,null); List<String> p=new ArrayList<>(); for(DriveFolder.F f:r.files) p.add(f.path);
    assertEquals(Arrays.asList("TongQuat.zip","Vịnh Bắc Bộ/00_Overview.mbtiles","Vịnh Bắc Bộ/Hai Phong.kap","Vịnh Bắc Bộ/Hai Phong (2).kap","Vịnh Thái Lan/00_Overview.mbtiles"),p);
    assertEquals("Hải đồ & Biển",r.title); assertEquals(2,r.skipped); assertEquals(1,r.unreadable); assertEquals(3,r.folders);
  }
  static final byte[] SQL="SQLite format 3\0abcdefgh".getBytes();
  @Test @Config(shadows=ViTest.Lic.class) public void folder_link_download_missing_and_all() throws Exception {
    stub(); ShadowStatFs.registerStats(ChartConf.storeDir(base()).getAbsolutePath(),20_000_000,10_000_000,10_000_000);
    ActivityController<ChartStoreActivity> c=Robolectric.buildActivity(ChartStoreActivity.class).setup(); ChartStoreActivity s=c.get(); idle(100); View d=s.getWindow().getDecorView(); DownloadManager dm=(DownloadManager)s.getSystemService(Context.DOWNLOAD_SERVICE);
    // dán cả câu có link, để trống tên
    ((ClipboardManager)s.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("","Xem: https://drive.google.com/drive/folders/"+ROOT+"?usp=drive_link"));
    find(d,TextView.class,"+ Thêm link").performClick(); idle(50); AlertDialog ad=(AlertDialog)ShadowDialog.getLatestDialog(); ad.getButton(-1).performClick();
    waitFor(()->s.scanning.isEmpty()&&s.links().length()==1&&s.links().getJSONObject(0).optLong("at")>0);
    List<ChartStoreActivity.Item> f=ChartStoreActivity.items(s.links().getJSONObject(0)); assertEquals(5,f.size()); assertEquals("Hải đồ & Biển/Vịnh Bắc Bộ/00_Overview.mbtiles",f.get(1).file()); assertEquals("Vịnh Bắc Bộ",f.get(1).note);
    assertNotNull(find(d,TextView.class,"5 tệp · 79 MB · đã có 0")); assertNotNull(find(d,TextView.class,"⬇ Tải tệp chưa có (5)")); assertNotNull(find(d,TextView.class,"⬇ Tải tất cả (5)"));
    // tải tệp chưa có
    find(d,TextView.class,"⬇ Tải tệp chưa có (5)").performClick(); idle(50); ((AlertDialog)ShadowDialog.getLatestDialog()).getButton(-1).performClick(); idle(1100); assertEquals(5,shadowOf(dm).getRequestCount());
    assertTrue(s.progText.getText().toString(),s.progText.getText().toString().startsWith("Xong 0/5 tệp"));
    find(d,TextView.class,"⬇ Tải tất cả (5)").performClick(); idle(50); assertEquals("đang tải thì không xếp hàng lần hai",5,shadowOf(dm).getRequestCount());
    // 3 tệp xong, 1 tệp bị Drive trả trang web, 1 tệp lỗi mạng
    File t=new File(ChartConf.storeDir(base()),".tai"); t.mkdirs(); org.json.JSONObject dl=s.state("dl");
    String[] id={"drv_1FileRootZip000001","drv_1FileA00000000001","drv_1FileA00000000002","drv_1FileA00000000003","drv_1FileB00000000001"};
    zip(new File(t,dl.getJSONObject(id[0]).getString("tmp")),"x.kap"); Files.write(new File(t,dl.getJSONObject(id[1]).getString("tmp")).toPath(),SQL); Files.write(new File(t,dl.getJSONObject(id[2]).getString("tmp")).toPath(),"!BSB/NA=x".getBytes()); Files.write(new File(t,dl.getJSONObject(id[4]).getString("tmp")).toPath(),"<!DOCTYPE html><html>Quota exceeded".getBytes());
    for(int i=0;i<5;i++) shadowOf(shadowOf(dm).getRequest(dl.getJSONObject(id[i]).getLong("dl"))).setStatus(i==3?DownloadManager.STATUS_FAILED:DownloadManager.STATUS_SUCCESSFUL);
    waitFor(()->s.state("dl").length()==0);
    File k=new File(ChartConf.storeDir(base()),"Hai do & Bien"); assertTrue(new File(k,"TongQuat/x.kap").exists()); assertTrue(new File(ChartConf.storeDir(base()),"basemap/Hai do & Bien/Vinh Bac Bo/Hai do & Bien - Vinh Bac Bo - 00_Overview.mbtiles").exists()); assertTrue(new File(k,"Vinh Bac Bo/Hai Phong.kap").exists()); assertNotNull(find(d,TextView.class,"Hải đồ & Biển")); assertFalse("trang web không được lọt vào kho",new File(k,"Vịnh Thái Lan/00_Overview.mbtiles").exists());
    assertEquals(0,t.list().length); assertTrue(ChartConf.isDirty(base())); assertNotNull(find(d,TextView.class,"đã có 3")); assertNotNull(find(d,TextView.class,"⬇ Tải tệp chưa có (2)"));
    View e=ShadowDialog.getLatestDialog().getWindow().getDecorView(); assertNotNull("gom 2 lỗi vào một hộp",find(e,TextView.class,"Google Drive chưa cho tải")); lay(d,d.getWidth(),d.getHeight()); shot(d,"folder"); shot((View)s.linkBox.getParent(),"folder_card"); find(e,TextView.class,"Đóng");
    // tệp mới trên Drive: quét lại thấy ngay, dung lượng cũ không hỏi lại
    Map<String,String> m=drive(); m.put(B,page("B",fil("1FileB00000000001","00_Overview.mbtiles"),fil("1FileB00000000002","Moi.mbtiles"))); ChartStoreActivity.net=u->m.getOrDefault(DriveFolder.id(u),"flip-entries"); int[] asked={0}; ChartStoreActivity.sizer=u->{asked[0]++;return 1000L;};
    find(d,TextView.class,"↻ Quét lại").performClick(); waitFor(()->s.scanning.isEmpty()&&ChartStoreActivity.items(s.links().getJSONObject(0)).size()==6); assertEquals(1,asked[0]); assertNotNull(find(d,TextView.class,"⬇ Tải tệp chưa có (3)"));
    // mất mạng khi quét lại: giữ danh sách cũ
    ChartStoreActivity.net=u->{throw new IOException("mất mạng");}; find(d,TextView.class,"↻ Quét lại").performClick(); waitFor(()->s.scanning.isEmpty()); assertEquals(6,ChartStoreActivity.items(s.links().getJSONObject(0)).size());
    // tải tất cả: gồm cả tệp đã có, hỏi rõ
    int before=shadowOf(dm).getRequestCount(); find(d,TextView.class,"⬇ Tải tất cả (6)").performClick(); idle(50); View q=ShadowDialog.getLatestDialog().getWindow().getDecorView(); assertNotNull(find(q,TextView.class,"3 tệp đã có sẽ được tải lại")); ((AlertDialog)ShadowDialog.getLatestDialog()).getButton(-1).performClick(); idle(1100); assertEquals(before+6,shadowOf(dm).getRequestCount()); assertTrue("bản cũ còn nguyên tới khi bản mới xong",new File(k,"Vinh Bac Bo/Hai Phong.kap").exists());
    shot(d,"folder_progress"); c.pause().stop().destroy(); ChartStoreActivity.net=ChartStoreActivity::page; ChartStoreActivity.sizer=ChartStoreActivity::remoteSize;
  }
  @Test @Config(shadows=ViTest.Lic.class) public void folder_link_errors_and_space() throws Exception {
    stub(); ShadowStatFs.registerStats(ChartConf.storeDir(base()).getAbsolutePath(),20_000,10_000,10_000); ActivityController<ChartStoreActivity> c=Robolectric.buildActivity(ChartStoreActivity.class).setup(); ChartStoreActivity s=c.get(); idle(100); View d=s.getWindow().getDecorView();
    s.add("https://drive.google.com/drive/folders/1KhongChiaSe000001",""); waitFor(()->s.scanning.isEmpty()); assertNotNull(find(ShadowDialog.getLatestDialog().getWindow().getDecorView(),TextView.class,"Bất kỳ ai có đường liên kết"));
    s.removeLink(s.links().getJSONObject(0).getString("id")); s.add("https://drive.google.com/drive/folders/"+ROOT,"Kho A"); waitFor(()->s.scanning.isEmpty()); s.add("https://drive.google.com/drive/folders/"+ROOT+"?x=1",""); waitFor(()->s.scanning.isEmpty()); assertEquals("không thêm trùng",1,s.links().length());
    find(d,TextView.class,"⬇ Tải tệp chưa có (5)").performClick(); idle(50); assertNotNull(find(ShadowDialog.getLatestDialog().getWindow().getDecorView(),TextView.class,"Không đủ bộ nhớ")); assertEquals(0,shadowOf((DownloadManager)s.getSystemService(Context.DOWNLOAD_SERVICE)).getRequestCount());
    ChartStoreActivity.net=ChartStoreActivity::page; ChartStoreActivity.sizer=ChartStoreActivity::remoteSize;
  }
  // ---------- màn hình đen khi quay lại ----------
  @Test public void repaint_after_return() throws Exception {
    ready(); int u=org.qtproject.qt5.android.QtNative.updates; idle(1500); assertEquals("bình thường thì không vẽ thừa",u,org.qtproject.qt5.android.QtNative.updates); assertEquals(0,ev().size());
    ac.pause().stop(); idle(3000); ev().clear(); ac.start().resume(); idle(1500); int n=0; for(String e:ev()) if(e.contains("ID_CMD_NULL_REFRESH")) n++; assertEquals(2,n); assertEquals(u+2,org.qtproject.qt5.android.QtNative.updates);
    ev().clear(); idle(5000); assertEquals("vẽ lại xong thì thôi",0,ev().size());
    ac.pause(); ac.resume(); idle(100); ac.pause(); ev().clear(); idle(2000); assertEquals("rời màn hình thì hủy lệnh vẽ",0,ev().size());
  }
  @Test public void screens_over_chart_keep_surface() throws Exception {
    android.content.pm.PackageManager pm=RuntimeEnvironment.getApplication().getPackageManager(); int checked=0;
    for(String n:new String[]{"org.opencpn.vi.ChartStoreActivity","org.opencpn.vi.LicenseInfoActivity","org.opencpn.OCPNSettingsActivity","org.opencpn.OCPNGRIBActivity","bms.ocpnfilemanager.activity.FileManagerActivity"}){
      android.content.res.TypedArray t=new ContextThemeWrapper(RuntimeEnvironment.getApplication(),pm.getActivityInfo(new ComponentName(RuntimeEnvironment.getApplication(),n),0).theme).obtainStyledAttributes(new int[]{android.R.attr.windowIsTranslucent,android.R.attr.windowBackground}); assertTrue(n,t.getBoolean(0,false)); android.graphics.drawable.Drawable b=t.getDrawable(1); assertTrue(n+" nền phải đặc",b instanceof android.graphics.drawable.ColorDrawable&&((android.graphics.drawable.ColorDrawable)b).getAlpha()==255); checked++; }
    assertEquals(5,checked);
  }
  /** Lỗi bản 1.7: vài giây đầu của cú quay bị học nhầm thành độ trôi rồi trừ mất. */
  @Test public void rot_turn_not_learnt() { for(double turn:new double[]{-20,-15,-12,12,15,20}) for(double b:new double[]{-0.07,0,0.07}) for(int s=0;s<5;s++){ RotFilter f=new RotFilter(); Random R=new Random(s); double h=100; for(int i=0;i<50*150;i++){ double t=i<50*60?0:turn; h+=t/3000; f.add(t+(b+0.08*R.nextGaussian())*60,5,CompassView.norm(h+0.2*R.nextGaussian()),0.02); } assertEquals("quay "+turn+" trôi "+b,turn,f.value(),2); } }
  /** Lỗi 1.7.1: tải về rồi mà OpenCPN không hiện (.mbtiles ngoài thư mục basemap bị ẩn, tệp trùng tên bị bỏ, đường dẫn có dấu). */
  @Test public void charts_visible_to_opencpn() throws Exception {
    File nf=new File("/home/claude/drvtest/names.txt"); Assume.assumeTrue("cần danh sách tên tệp thật, mỗi dòng một đường dẫn",nf.exists()); List<String> real=Files.readAllLines(nf.toPath()); Set<String> names=new HashSet<>(); int n=0;
    for(String l:real){ String p="2026/"+l, q=ChartConf.local(p); assertTrue(q,q.matches("\\p{ASCII}+")); assertEquals("chạy lại không đổi",q,ChartConf.local(q)); if(!p.endsWith(".mbtiles")) continue; n++;
      assertTrue(q.startsWith("basemap/")); assertTrue("trùng tên "+q,names.add(new File(q).getName().toLowerCase())); }
    assertEquals(224,n);
    // máy đã tải bằng bản cũ: chuyển chỗ, không mất tệp, Kho vẫn biết là đã có
    File st=ChartConf.storeDir(base()); String[] old={"2026/hải đồ nội địa/00_Overview_Z4-10.mbtiles","2026/hải đồ châu á/00_Overview_Z4-10.mbtiles","GEBCO/a.mbtiles","VN_OSM_L8_01/x.kap","le.mbtiles","ENC/US5.000","ENC/US5.001"};
    for(String o:old){ File f=new File(st,o); f.getParentFile().mkdirs(); Files.write(f.toPath(),o.getBytes("UTF-8")); }
    Files.write(new File(base(),"opencpn.conf").toPath(),"[Settings]\nA=1\n".getBytes()); new File(base(),"chartlist.dat").createNewFile();
    assertTrue("lần mở đầu sau khi nâng cấp phải tự sắp lại",ChartConf.apply(base())); assertFalse(new File(base(),"chartlist.dat").exists());
    for(String o:old){ List<File> f=ChartConf.at(st,o); assertEquals(o,1,f.size()); assertEquals(o,new String(Files.readAllBytes(f.get(0).toPath()),"UTF-8")); assertEquals(o.endsWith(".mbtiles"),f.get(0).getParent().contains("basemap")); }
    assertFalse(new File(st,"2026").exists()); assertEquals("zip chỉ có mbtiles: vẫn biết đã có",1,ChartConf.at(st,"GEBCO").size()); assertFalse("lần sau không làm lại",ChartConf.apply(base()));
    Files.write(new File(base(),"opencpn.conf").toPath(),"[Settings]\nTileBasemapZoomFactor=8\n".getBytes()); ChartConf.markDirty(base()); ChartConf.apply(base()); assertTrue(new String(Files.readAllBytes(new File(base(),"opencpn.conf").toPath())).contains("Factor=8\n"));
  }
  @Test public void rot_still_phone() { RotFilter f=new RotFilter(); Random R=new Random(1); int ch=0; double last=0; for(int i=0;i<50*120;i++){ double r=(0.08*R.nextGaussian()+0.05)*60; f.add(r,5,100+0.1*R.nextGaussian(),0.02); if(f.value()!=last){ch++;last=f.value();} } assertEquals(0,last,0); assertTrue("đổi số "+ch,ch<=4); }
}
