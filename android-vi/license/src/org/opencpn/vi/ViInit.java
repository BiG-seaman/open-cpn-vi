package org.opencpn.vi;

import android.app.Activity;
import android.app.Application;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.Log;
import android.view.View;
import android.view.WindowInsets;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;

/**
 * Khởi động cùng tiến trình chính (trước mọi màn hình) để gắn hoa la bàn lên cửa sổ OpenCPN mà không phải sửa mã gốc.
 * Đồng thời nhận lệnh "exit" từ Kho hải đồ (chạy ở tiến trình riêng).
 */
public class ViInit extends ContentProvider {
    static final String MAIN = "org.opencpn.MyQtActivity", TAG = "OpenCPN-VI";
    static final Uri URI = Uri.parse("content://org.opencpn.opencpn.vi");
    private static WeakReference<Activity> qt = new WeakReference<>(null);

    /** OpenCPN đang chạy trong tiến trình này. */
    static boolean qtAlive() { return qt.get() != null; }

    @Override public boolean onCreate() {
        ((Application) getContext().getApplicationContext()).registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            private NavOverlay nav;
            private boolean is(Activity a) { return MAIN.equals(a.getClass().getName()); }
            @Override public void onActivityCreated(Activity a, Bundle b) { if (is(a)) { qt = new WeakReference<>(a); nav = null; } }
            @Override public void onActivityStarted(Activity a) { if (!is(a) && a.getClass().getName().startsWith("org.opencpn.OCPN")) keepBarsClear(a); }
            @Override public void onActivityResumed(Activity a) {
                if (!is(a)) return;
                // lỗi ở phần thêm vào không được phép làm hỏng OpenCPN
                try { if (nav == null) nav = new NavOverlay(a); nav.resume(); } catch (Throwable t) { Log.e(TAG, "overlay", t); }
            }
            @Override public void onActivityPaused(Activity a) { if (is(a) && nav != null) try { nav.pause(); } catch (Throwable t) { Log.e(TAG, "overlay", t); } }
            @Override public void onActivityStopped(Activity a) { if (is(a) && nav != null) nav.left(true); }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
            @Override public void onActivityDestroyed(Activity a) { if (is(a)) { qt = new WeakReference<>(null); nav = null; } }
        });
        return true;
    }

    /** Android 15+ vẽ tràn dưới thanh trạng thái; các màn hình Cài đặt / GRIB gốc không chừa chỗ nên dòng đầu bị che. */
    private static void keepBarsClear(Activity a) {
        if (Build.VERSION.SDK_INT < 35) return;
        View c = a.findViewById(android.R.id.content);
        if (c == null || c.getTag() != null) return;
        c.setTag(TAG);
        c.setOnApplyWindowInsetsListener((v, in) -> {
            Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            return WindowInsets.CONSUMED;
        });
        c.requestApplyInsets();
    }

    @Override public Bundle call(String method, String arg, Bundle extras) {
        Bundle r = new Bundle();
        r.putInt("pid", Process.myPid());
        Activity a = qt.get();
        r.putBoolean("qt", a != null);
        if ("exit".equals(method) && a != null) new Handler(Looper.getMainLooper()).post(() -> cleanExit(a));
        return r;
    }

    /** Thoát như khi bấm Back hai lần: dừng dịch vụ GPS, để OpenCPN lưu dữ liệu rồi tự đóng. */
    static void cleanExit(Activity a) {
        try {
            Object app = a.getClass().getMethod("getAppController").invoke(a);
            Method m = app.getClass().getDeclaredMethod("preClose");
            m.setAccessible(true);
            m.invoke(app);
        } catch (Throwable t) { Log.e(TAG, "exit", t); a.finish(); }
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
