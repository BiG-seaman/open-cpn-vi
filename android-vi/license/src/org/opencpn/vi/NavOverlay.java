package org.opencpn.vi;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.Locale;

/** Lớp phủ trên hải đồ OpenCPN: hoa la bàn, cột nút (la bàn, Kho, MOB) và menu ⋮. */
class NavOverlay {
    private static final int TICK = 250;
    final Activity act;
    final SharedPreferences sp;
    final PhoneNav nav;
    final FrameLayout host;
    final CompassView rose;
    final LinearLayout col;
    private final View roseBtn;
    private final TextView khoBtn, mobBtn;
    private final Bridge br;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean shown;
    private int ticks, khoState = -1;

    NavOverlay(Activity a) {
        act = a;
        br = new Bridge(a);
        sp = a.getSharedPreferences("ocpn_vi_nav", Activity.MODE_PRIVATE);
        nav = new PhoneNav(a.getApplicationContext());
        host = new FrameLayout(a);
        host.setVisibility(View.GONE);

        rose = new CompassView(a);
        rose.headUp = sp.getBoolean("head", false);
        rose.night = sp.getBoolean("night", false);
        boolean wide = a.getResources().getConfiguration().smallestScreenWidthDp >= 600;
        host.addView(rose, new FrameLayout.LayoutParams(dp(wide ? 162 : 142), -2));
        drag(rose, rose, "rose", this::toggleHead, this::menu);

        col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        roseBtn = new RoseIcon();
        roseBtn.setContentDescription("Đóng / mở hoa la bàn");
        col.addView(roseBtn, new LinearLayout.LayoutParams(dp(46), dp(46)));
        khoBtn = pill("☁ Kho");
        khoBtn.setContentDescription("Kho hải đồ");
        mobBtn = pill("MOB");
        mobBtn.setContentDescription("Người rơi xuống nước: giữ 1 giây để đánh dấu");
        mobBtn.setBackground(box(0xF0B3392F, 0x8CFFFFFF, 9));
        for (View v : new View[]{khoBtn, mobBtn}) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.topMargin = dp(8); col.addView(v, lp);
        }
        host.addView(col, new FrameLayout.LayoutParams(-2, -2));
        drag(roseBtn, col, "col", this::toggleRose, null);
        drag(khoBtn, col, "col", this::openStore, null);
        drag(mobBtn, col, "col", () -> toast("Giữ nút MOB 1 giây để đánh dấu người rơi xuống nước."), this::mob, 1000);
        host.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (r - l != or - ol || b - t != ob - ot) place(); });
        rose.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (b - t != ob - ot) place(); });
        col.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (r - l != or - ol || b - t != ob - ot) place(); });
        sync();
    }

    void resume() {
        ViewGroup decor = (ViewGroup) act.getWindow().getDecorView();
        if (host.getParent() == null) decor.addView(host, new FrameLayout.LayoutParams(-1, -1));
        h.removeCallbacks(tick); h.post(tick);
        if (!away) return;                                       // lần mở đầu: OpenCPN tự vẽ
        h.postDelayed(paint, 250); h.postDelayed(paintAll, 900);
    }
    /** @param stopped màn hình khác đã che kín hải đồ (bề mặt vẽ bị hủy), không chỉ tạm dừng. */
    void left(boolean stopped) { away = true; gone |= stopped; }
    private boolean away, gone;
    private final Runnable paint = () -> bridge().repaint(false), paintAll = () -> { bridge().repaint(gone); gone = false; };
    private Bridge bridge() { return br; }
    void pause() { left(false); h.removeCallbacks(tick); h.removeCallbacks(paint); h.removeCallbacks(paintAll); nav.stop(); shown = false; host.setVisibility(View.GONE); }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            boolean want = br.chartInFront() && follow();
            if (ticks++ % 8 == 0) { hookMenu(); if (want) kho(); }
            if (want != shown) {
                shown = want;
                host.setVisibility(want ? View.VISIBLE : View.GONE);
                rose.snap();
            }
            if (shown && roseOn()) {
                nav.start(); nav.startGps();
                double hd = nav.heading();
                rose.hdg = Double.isNaN(hd) ? hd : CompassView.norm(hd + sp.getFloat("ofs", 0));
                rose.fromPhone = true;
                rose.rot = nav.rot(); rose.sog = nav.sog(); rose.cog = nav.cog();
                rose.changed();
            } else nav.stop();
            h.postDelayed(this, TICK);
        }
    };

    /** Thay menu ⋮ gốc (một cột chữ dài) bằng AppMenu. OpenCPN tạo lại thanh công cụ khi xoay máy nên phải kiểm tra lại. */
    private void hookMenu() {
        int id = act.getResources().getIdentifier("btn_overflow", "id", act.getPackageName());
        View b = id == 0 ? null : act.findViewById(id);
        if (b == null || b.getTag(id) != null) return;
        b.setTag(id, Boolean.TRUE);
        b.setOnClickListener(v -> openMenu());
    }
    void openMenu() { if (br.menuAllowed()) new AppMenu(act, this, br).show(); }

    /** Nút Kho đổi chữ khi đang tải hoặc khi có hải đồ mới chờ nạp, để không phải mở Kho ra xem. */
    private void kho() {
        int st = 0;
        try {
            File base = act.getExternalFilesDir(null);
            if (base != null) {
                String[] tmp = new File(ChartConf.storeDir(base), ".tai").list();
                if (tmp != null && tmp.length > 0) st = downloading() ? 1 : 2;
                else if (ChartConf.isDirty(base)) st = 2;
            }
        } catch (Exception ignored) {}
        if (st == khoState) return;
        khoState = st;
        khoBtn.setText(st == 1 ? "☁ Đang tải" : st == 2 ? "☁ Nạp mới" : "☁ Kho");
        khoBtn.setBackground(box(st == 2 ? 0xFF0A84D6 : 0xE00C2030, 0x59FFFFFF, 9));
    }
    private boolean downloading() {
        DownloadManager dm = (DownloadManager) act.getSystemService(Activity.DOWNLOAD_SERVICE);
        try (Cursor c = dm.query(new DownloadManager.Query().setFilterByStatus(DownloadManager.STATUS_RUNNING | DownloadManager.STATUS_PENDING | DownloadManager.STATUS_PAUSED))) {
            return c != null && c.getCount() > 0;
        }
    }

    /** Cho lớp phủ nằm khít vùng hải đồ (dưới thanh công cụ Android, trên thanh điều hướng). */
    private boolean follow() {
        View q = qtView((ViewGroup) act.findViewById(android.R.id.content));
        if (q == null || q.getWidth() == 0) return false;
        int[] a = new int[2], b = new int[2];
        q.getLocationInWindow(a);
        ((View) host.getParent()).getLocationInWindow(b);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) host.getLayoutParams();
        int l = a[0] - b[0], t = a[1] - b[1];
        if (lp.width != q.getWidth() || lp.height != q.getHeight() || lp.leftMargin != l || lp.topMargin != t) {
            lp.gravity = Gravity.TOP | Gravity.LEFT;
            lp.width = q.getWidth(); lp.height = q.getHeight(); lp.leftMargin = l; lp.topMargin = t;
            host.setLayoutParams(lp);
        }
        return true;
    }
    private static View qtView(View v) {
        if (v == null) return null;
        if (v.getClass().getName().startsWith("org.qtproject.qt5.android.")) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View r = qtView(((ViewGroup) v).getChildAt(i)); if (r != null) return r;
        }
        return null;
    }

    // ---------- thao tác ----------
    boolean roseOn() { return sp.getBoolean("show", true); }

    private void sync() {
        rose.setVisibility(roseOn() ? View.VISIBLE : View.INVISIBLE);
        roseBtn.setBackground(box(roseOn() ? 0xFF1565C0 : 0xE00C2030, roseOn() ? 0xBFFFFFFF : 0x52FFFFFF, 12));
        rose.changed();
    }
    void toggleRose() { sp.edit().putBoolean("show", !roseOn()).apply(); sync(); }
    void toggleHead() {
        rose.headUp = !rose.headUp;
        sp.edit().putBoolean("head", rose.headUp).apply(); sync();
        toast(rose.headUp ? "Hoa la bàn xoay theo mũi tàu. Muốn hải đồ cũng xoay: Tùy chọn khung hải đồ ▸ Mũi tàu hướng lên."
                          : "Hoa la bàn: Bắc thực ở trên.");
    }
    /** Đánh dấu vị trí tàu trong OpenCPN và tạo tuyến quay lại. */
    void mob() {
        mobBtn.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        toast(br.action("MOB_activate") ? "Đã đánh dấu MOB tại vị trí tàu trên hải đồ. Kiểm tra GPS đang có vị trí."
                                        : "KHÔNG đánh dấu được MOB. Ghi lại vị trí bằng tay ngay!");
    }
    void openStore() {
        act.startActivity(new Intent(act, ChartStoreActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
    private void menu() {
        String[] it = {"Hiệu chỉnh hướng mũi tàu…", rose.night ? "Độ sáng ban ngày" : "Giảm sáng ban đêm", "Đưa về vị trí ban đầu", "Ẩn hoa la bàn"};
        new AlertDialog.Builder(act).setTitle("Hoa la bàn").setItems(it, (d, i) -> {
            if (i == 0) calibrate();
            else if (i == 1) { rose.night = !rose.night; sp.edit().putBoolean("night", rose.night).apply(); rose.changed(); }
            else if (i == 2) { sp.edit().remove("rose_x").remove("rose_y").remove("col_x").remove("col_y").apply(); place(); }
            else toggleRose();
        }).show();
    }
    private void calibrate() {
        double raw = nav.heading();
        if (Double.isNaN(raw)) { toast("Chưa có dữ liệu la bàn của máy."); return; }
        EditText e = new EditText(act);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        e.setHint("0 – 359.9");
        new AlertDialog.Builder(act).setTitle("Hướng mũi tàu thật lúc này")
            .setMessage("Đặt máy cố định rồi nhập hướng theo la bàn tàu, hướng cầu cảng hoặc tim luồng. Đang đo: " + CompassView.fmt(raw)
                + ", độ lệch đang dùng: " + String.format(Locale.US, "%+.1f°", sp.getFloat("ofs", 0)))
            .setView(e)
            .setPositiveButton("Lưu", (d, w) -> {
                try {
                    float v = Float.parseFloat(e.getText().toString().replace(',', '.'));
                    if (v < 0 || v > 360) throw new NumberFormatException();
                    double cur = nav.heading();
                    sp.edit().putFloat("ofs", CompassView.delta(v, Double.isNaN(cur) ? raw : cur)).apply();
                } catch (NumberFormatException x) { toast("Hãy nhập số từ 0 đến 359.9"); }
            })
            .setNeutralButton("Xóa độ lệch", (d, w) -> sp.edit().remove("ofs").apply())
            .setNegativeButton("Hủy", null).show();
    }

    // ---------- kéo thả ----------
    private void drag(View handle, View target, String key, Runnable tap, Runnable hold) { drag(handle, target, key, tap, hold, 600); }
    private void drag(View handle, View target, String key, Runnable tap, Runnable hold, int holdMs) {
        final int slop = ViewConfiguration.get(act).getScaledTouchSlop();
        final float[] s = new float[4]; final boolean[] st = new boolean[2];     // st: đang kéo, đã giữ lâu
        final Runnable onHold = () -> { st[1] = true; hold.run(); };
        handle.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    s[0] = e.getRawX(); s[1] = e.getRawY(); s[2] = target.getX(); s[3] = target.getY(); st[0] = st[1] = false;
                    if (hold != null) h.postDelayed(onHold, holdMs);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float mx = e.getRawX() - s[0], my = e.getRawY() - s[1];
                    if (!st[0] && !st[1] && Math.hypot(mx, my) > slop) { st[0] = true; h.removeCallbacks(onHold); }
                    if (st[0]) moveTo(target, s[2] + mx, s[3] + my);
                    return true;
                case MotionEvent.ACTION_UP:
                    h.removeCallbacks(onHold);
                    if (st[0]) sp.edit().putFloat(key + "_x", frac(target.getX(), host.getWidth(), target.getWidth()))
                                        .putFloat(key + "_y", frac(target.getY(), host.getHeight(), target.getHeight())).apply();
                    else if (!st[1]) { v.performClick(); tap.run(); }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    h.removeCallbacks(onHold);
                    return true;
                default: return true;
            }
        });
    }
    private int pad() { return dp(10); }
    private float frac(float at, int room, int size) { float r = room - size - 2 * pad(); return r <= 0 ? 0 : Math.max(0, Math.min(1, (at - pad()) / r)); }
    private void moveTo(View v, float x, float y) {
        v.setX(Math.max(pad(), Math.min(host.getWidth() - v.getWidth() - pad(), x)));
        v.setY(Math.max(pad(), Math.min(host.getHeight() - v.getHeight() - pad(), y)));
    }
    /** Đặt vị trí theo tỷ lệ màn hình nên xoay ngang/dọc vẫn nằm trong khung. */
    void place() {
        if (host.getWidth() == 0) return;
        for (Object[] o : new Object[][]{{rose, "rose", 0f, 0.36f}, {col, "col", 1f, 0.30f}}) {
            View v = (View) o[0]; String k = (String) o[1];
            float x = sp.getFloat(k + "_x", (Float) o[2]), y = sp.getFloat(k + "_y", (Float) o[3]);
            moveTo(v, pad() + x * (host.getWidth() - v.getWidth() - 2 * pad()), pad() + y * (host.getHeight() - v.getHeight() - 2 * pad()));
        }
    }

    // ---------- tiện ích ----------
    private int dp(float v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, act.getResources().getDisplayMetrics())); }
    private GradientDrawable box(int bg, int stroke, int r) { GradientDrawable g = new GradientDrawable(); g.setColor(bg); g.setCornerRadius(dp(r)); g.setStroke(dp(1.5f), stroke); return g; }
    private TextView pill(String s) {
        TextView t = new TextView(act);
        t.setText(s); t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12); t.setTypeface(Typeface.DEFAULT_BOLD); t.setTextColor(0xFFEAF2F7);
        t.setGravity(Gravity.CENTER); t.setSingleLine(true); t.setMinWidth(dp(56)); t.setPadding(dp(8), dp(9), dp(8), dp(9));
        t.setBackground(box(0xE00C2030, 0x59FFFFFF, 9));
        return t;
    }
    private void toast(String s) { Toast.makeText(act, s, Toast.LENGTH_LONG).show(); }

    /** Biểu tượng la bàn 32 x 32 của Hải đồ VN. */
    private class RoseIcon extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path star = new Path();
        RoseIcon() {
            super(act);
            float[] q = {16, 4.5f, 18.4f, 13.6f, 27.5f, 16, 18.4f, 18.4f, 16, 27.5f, 13.6f, 18.4f, 4.5f, 16, 13.6f, 13.6f};
            star.moveTo(q[0], q[1]); for (int i = 2; i < q.length; i += 2) star.lineTo(q[i], q[i + 1]); star.close();
        }
        @Override protected void onDraw(Canvas c) {
            float k = dp(28) / 32f;
            c.translate((getWidth() - 32 * k) / 2, (getHeight() - 32 * k) / 2); c.scale(k, k);
            p.setColor(0xFFEAF2F7);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.8f); c.drawCircle(16, 16, 12.5f, p);
            p.setStyle(Paint.Style.FILL); c.drawPath(star, p);
            p.setColor(0xFF1565C0); c.drawCircle(16, 16, 2.6f, p);
            p.setColor(Color.WHITE); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.4f); c.drawCircle(16, 16, 2.6f, p);
        }
    }
}
