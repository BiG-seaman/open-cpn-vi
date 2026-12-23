package org.opencpn.vi;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import android.app.*; import android.content.*; import android.graphics.*; import android.hardware.*; import android.location.*; import android.os.*; import android.view.*; import android.widget.*;
import org.junit.*; import org.junit.runner.RunWith; import org.opencpn.*; import org.robolectric.*; import org.robolectric.android.controller.ActivityController; import org.robolectric.annotation.*; import org.robolectric.shadows.*;
import java.io.*; import java.nio.file.*; import java.time.Duration; import java.util.*; import java.util.zip.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34, qualifiers="w393dp-h851dp-xxhdpi", shadows={ViTest.Lic.class}, instrumentedPackages={"org.opencpn.vi"})
@GraphicsMode(GraphicsMode.Mode.NATIVE) @LooperMode(LooperMode.Mode.PAUSED)
public class ViTest {
  @Implements(LicenseActivity.class) public static class Lic { static boolean ok=true; @Implementation protected static boolean hasValidLicense(Context c){return ok;} }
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
    for(int i=0;i<400;i++){ SystemClock.setCurrentTimeMillis(SystemClock.uptimeMillis()+20); ss.sendSensorEventToListeners(SensorEventBuilder.newBuilder().setSensor(sm.getDefaultSensor(4)).setValues(new float[]{0,0,(float)-Math.toRadians(0.2)}).build()); }
    assertEquals("quay phải 0,2°/s = 12°/phút",12,n.rot(),0.5); n.stop();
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
  @Test public void store_download_then_restart() throws Exception {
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
    assertEquals("[Settings]\nOpenGL=0\n[ChartDirectories]\nChartDir1=/sdcard/Charts^abc\nChartDir2="+new File(base(),"Charts/KhoHaiDo").getAbsolutePath()+"^\n[Zoom]\nA=1\n",conf);
    assertFalse(new File(base(),"chartlist.dat").exists()); assertFalse(ChartConf.isDirty(base()));
    // lần sau: không thêm trùng
    ChartConf.markDirty(base()); new File(base(),"chartlist.dat").createNewFile(); assertTrue(ChartConf.apply(base())); assertEquals(conf,new String(Files.readAllBytes(new File(base(),"opencpn.conf").toPath()))); assertFalse(new File(base(),"chartlist.dat").exists());
    assertFalse("không có gì mới thì không đụng vào",ChartConf.apply(base()));
  }
  @Test public void store_low_space_and_bad_zip() throws Exception {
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
  @Test @Config(qualifiers="w1280dp-h800dp-land-xhdpi") public void tablet() throws Exception { openQt(); a.app.setBackButtonState(1); idle(1200); shot(decor,"overlay_tablet"); ActivityController<ChartStoreActivity> c=Robolectric.buildActivity(ChartStoreActivity.class).setup(); idle(100); shot(c.get().getWindow().getDecorView(),"store_tablet"); }
}
