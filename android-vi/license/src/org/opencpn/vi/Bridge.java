package org.opencpn.vi;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.util.Log;

import org.json.JSONObject;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Locale;

/**
 * Gọi vào mã Java gốc của OpenCPN 5.14.2 (AppController, MenuController, NativeBridgeManager) qua reflection.
 * Mọi lời gọi đều có thể hỏng khi đổi bản OpenCPN: nơi dùng phải chịu được kết quả false / null.
 */
final class Bridge {
    private final Activity act;
    private Object app;
    private Field ready, optionsOn;

    Bridge(Activity a) { act = a; }

    static Field field(Class<?> c, String n) throws NoSuchFieldException { Field f = c.getDeclaredField(n); f.setAccessible(true); return f; }
    private Object app() throws Exception { if (app == null) app = act.getClass().getMethod("getAppController").invoke(act); return app; }
    private Object menu() throws Exception { Object a = app(); return a == null ? null : a.getClass().getMethod("getMenuController").invoke(a); }

    /** OpenCPN đặt cờ này = true khi hải đồ sẵn sàng, = false khi mở hộp thoại Cài đặt / thuộc tính. Không đọc được: coi như chưa sẵn sàng. */
    boolean chartInFront() {
        try {
            Object a = app(); if (a == null) return false;
            if (ready == null) ready = field(a.getClass(), "m_backButtonEnable");
            return ready.getBoolean(a);
        } catch (Throwable t) { return false; }
    }
    /** OpenCPN khóa menu khi đang mở hộp thoại; tôn trọng khóa đó. */
    boolean menuAllowed() {
        try {
            Object m = menu(); if (m == null) return false;
            if (optionsOn == null) optionsOn = field(m.getClass(), "m_optionsItemActionEnable");
            return optionsOn.getBoolean(m);
        } catch (Throwable t) { return true; }
    }
    /** trackActive (đang ghi vệt) hoặc routeActiveState (đang vẽ tuyến). */
    boolean state(String name) {
        try { Object m = menu(), s = field(m.getClass(), "menuState").get(m); return field(s.getClass(), name).getBoolean(s); } catch (Throwable t) { return false; }
    }

    /** Lệnh menu của OpenCPN: route_create, track_toggle, MOB_activate, Settings_basic, tides_toggle… */
    boolean action(String name) {
        try {
            ClassLoader l = act.getClassLoader();
            Object json = l.loadClass("org.opencpn.JSONHelpers").getMethod("makeEvent", int.class, String.class, String.class, Object.class).invoke(null, 0, "menuAction", "action", name);
            l.loadClass("org.opencpn.NativeBridgeManager").getMethod("postJsonEvent", String.class).invoke(null, json);
            return true;
        } catch (Throwable t) { Log.e(ViInit.TAG, "action " + name, t); return false; }
    }
    /**
     * Vẽ lại hải đồ sau khi quay về từ màn hình khác. libgorp.so của bản 5.14.2 không còn tự làm việc này lúc onResume
     * (mã nguồn thì có: ID_CMD_INVALIDATE), nên bề mặt OpenGL vừa tạo lại có thể đen cho tới lần vẽ kế tiếp.
     */
    void repaint(boolean relayout) {
        try {
            ClassLoader l = act.getClassLoader();
            l.loadClass("org.qtproject.qt5.android.QtNative").getMethod("updateWindow").invoke(null);
            Object json = l.loadClass("org.opencpn.JSONHelpers").getMethod("makeEvent", int.class, String.class).invoke(null, 0, "ID_CMD_NULL_REFRESH");
            l.loadClass("org.opencpn.NativeBridgeManager").getMethod("postJsonEvent", String.class).invoke(null, json);
            if (relayout) { Object h = app().getClass().getMethod("getHostEnvironment").invoke(app()); h.getClass().getMethod("scheduleLayoutUpdate").invoke(h); }
        } catch (Throwable t) { Log.e(ViInit.TAG, "repaint", t); }
    }
    boolean fullscreen() {
        try { Object h = app().getClass().getMethod("getHostEnvironment").invoke(app()); h.getClass().getMethod("toggleFullscreen").invoke(h); return true; }
        catch (Throwable t) { Log.e(ViInit.TAG, "fullscreen", t); return false; }
    }
    @SuppressWarnings("deprecation")
    boolean fileManager() {
        try {
            act.startActivityForResult(new Intent("OPEN", Uri.fromFile(act.getExternalFilesDir(null))).setClassName(act, "bms.ocpnfilemanager.activity.FileManagerActivity"), 0x15bc);
            return true;
        } catch (Throwable t) { Log.e(ViInit.TAG, "files", t); return false; }
    }
    /** Mở tâm khung hải đồ bằng ứng dụng bản đồ trên máy. Màn hình Google Maps có sẵn trong app dùng khóa của tác giả OpenCPN nên không dùng được với APK ký lại. */
    boolean openInMaps() {
        try {
            Object lib = act.getClassLoader().loadClass("org.opencpn.OCPNNativeLib").getMethod("getInstance").invoke(null);
            Method q = lib.getClass().getMethod("SyncQuery", String.class);
            JSONObject o = new JSONObject((String) q.invoke(lib, new JSONObject().put("query", "GET_VP").toString()));
            act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(geo(o.getDouble("clat"), o.getDouble("clon"), o.optDouble("scale", 0), act.getResources().getDisplayMetrics().density))));
            return true;
        } catch (Throwable t) { Log.e(ViInit.TAG, "maps", t); return false; }
    }
    /** ppm: số điểm ảnh trên một mét của khung hải đồ. */
    static String geo(double lat, double lon, double ppm, double density) {
        double z = ppm > 0 ? Math.log(ppm / density * 156543.034 * Math.cos(Math.toRadians(lat))) / Math.log(2) : 12;
        return String.format(Locale.US, "geo:%.6f,%.6f?z=%d", lat, lon, Math.max(3, Math.min(19, Math.round(z))));
    }
}
