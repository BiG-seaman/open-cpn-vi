package org.opencpn.vi;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Menu ⋮ của OpenCPN dạng bảng ô chạm to, chia nhóm theo việc: Dẫn đường, Hải đồ, Ứng dụng. */
class AppMenu {
    private static final int BG = 0xFF0B2233, TILE = 0xFF1A3C55, ON = 0xFF0A84D6, RED = 0xFFB3392F, TEXT = 0xFFEAF2F7, SOFT = 0xFF8FB3C9;
    private final Activity act;
    private final NavOverlay nav;
    private final Bridge br;
    private final Dialog d;
    private static final int COLS = 4;
    private LinearLayout body, line;
    private LinearLayout[] half;         // máy ngang / máy tính bảng: hai cột nhóm cạnh nhau
    private int used, groups;

    AppMenu(Activity a, NavOverlay n, Bridge b) { act = a; nav = n; br = b; d = new Dialog(a); }

    void show() {
        DisplayMetrics m = act.getResources().getDisplayMetrics();
        boolean wide = m.widthPixels >= dp(680);
        int width = Math.min(m.widthPixels, dp(wide ? 800 : 480));
        LinearLayout root = col();
        GradientDrawable g = new GradientDrawable(); g.setColor(BG); float r = dp(18); g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        root.setBackground(g); root.setPadding(dp(12), dp(14), dp(12), 0);
        LinearLayout head = new LinearLayout(act); head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(text("Menu", 20, TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
        TextView x = text("Đóng", 15, TEXT, true); x.setGravity(Gravity.CENTER); x.setMinHeight(dp(44)); x.setPadding(dp(16), 0, dp(16), 0);
        x.setBackground(ripple(TILE, 10)); x.setOnClickListener(v -> d.dismiss()); head.addView(x);
        root.addView(head);
        body = col(); body.setPadding(0, 0, 0, dp(16));
        ScrollView sv = new ScrollView(act); sv.setVerticalScrollBarEnabled(false); sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(-1, -2, 1));

        half = new LinearLayout[]{body, body};
        if (wide) {
            LinearLayout two = new LinearLayout(act); two.setBaselineAligned(false); body.addView(two);
            for (int i = 0; i < 2; i++) { half[i] = col(); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1); if (i == 1) p.leftMargin = dp(16); two.addView(half[i], p); }
        }

        boolean drawing = br.state("routeActiveState"), track = br.state("trackActive");
        group("Dẫn đường");
        tile("route", drawing ? "Kết thúc tuyến" : "Tạo tuyến", drawing ? ON : TILE, () -> post(drawing ? "route_finish" : "route_create"));
        tile("track", track ? "Dừng ghi vệt" : "Ghi vệt", track ? ON : TILE, () -> post("track_toggle"));
        tile("compass", nav.roseOn() ? "Ẩn la bàn" : "Hiện la bàn", nav.roseOn() ? ON : TILE, nav::toggleRose);
        tile("mob", "Người rơi (MOB)", RED, nav::mob);
        group("Hải đồ");
        tile("cloud", "Kho hải đồ", TILE, nav::openStore);
        tile("tide", "Thủy triều", TILE, () -> post("tides_toggle"));
        tile("current", "Dòng chảy", TILE, () -> post("currents_toggle"));
        tile("map", "Google Maps", TILE, () -> { if (!br.openInMaps()) toast("Máy chưa có ứng dụng bản đồ."); });
        group("Hiển thị: bật / tắt");
        tile("text", "Chữ trên ENC", TILE, () -> post("enc_text_toggle"));
        tile("depth", "Độ sâu ENC", TILE, () -> post("enc_soundings_toggle"));
        tile("light", "Đèn ENC", TILE, () -> post("enc_lights_toggle"));
        tile("full", "Toàn màn hình", TILE, () -> { if (!br.fullscreen()) toast("Không đổi được chế độ màn hình."); });
        group("Ứng dụng");
        tile("settings", "Cài đặt nhanh", TILE, () -> post("Settings_basic"));
        tile("folder", "Quản lý tệp", TILE, () -> { if (!br.fileManager()) toast("Không mở được Quản lý tệp."); });
        tile("key", "Bản quyền", TILE, () -> act.startActivity(new Intent(act, LicenseActivity.class).putExtra("info", true)));
        tile("exit", "Thoát", TILE, this::exit);
        fill();
        TextView tip = text("Cài đặt đầy đủ (kết nối AIS, GPS, tàu, đơn vị): nút bánh răng trên thanh công cụ hải đồ.", 12.5f, SOFT, false);
        tip.setPadding(dp(4), dp(14), dp(4), 0); body.addView(tip);

        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        FrameLayout shell = new FrameLayout(act); shell.setOnClickListener(v -> d.dismiss());
        root.setClickable(true);
        shell.addView(root, new FrameLayout.LayoutParams(width, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        shell.setOnApplyWindowInsetsListener((v, in) -> { v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop() + dp(24), in.getSystemWindowInsetRight(), 0);
            body.setPadding(0, 0, 0, dp(16) + in.getSystemWindowInsetBottom()); return in; });
        d.setContentView(shell);
        Window w = d.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND); w.setDimAmount(0.45f);
        w.setWindowAnimations(android.R.style.Animation_InputMethod);
        d.show();
    }

    private void post(String a) { if (!br.action(a)) toast("OpenCPN chưa sẵn sàng, thử lại sau."); }
    private void exit() {
        new AlertDialog.Builder(act).setMessage("Thoát OpenCPN? Dẫn đường, ghi vệt và GPS chạy nền sẽ dừng.")
            .setPositiveButton("Thoát", (x, w) -> ViInit.cleanExit(act)).setNegativeButton("Ở lại", null).show();
    }

    private void group(String name) {
        fill();
        TextView t = text(name, 13, SOFT, true); t.setPadding(dp(4), dp(14), 0, dp(4)); half[groups++ % 2].addView(t);
    }
    private void tile(String icon, String label, int color, Runnable run) {
        if (line == null || used == COLS) { fill(); line = new LinearLayout(act); line.setBaselineAligned(false); half[(groups - 1) % 2].addView(line); }
        LinearLayout c = col(); c.setGravity(Gravity.CENTER_HORIZONTAL); c.setPadding(dp(2), dp(9), dp(2), dp(8)); c.setMinimumHeight(dp(78));
        ImageView i = new ImageView(act);
        int id = act.getResources().getIdentifier("vi_ic_" + icon, "drawable", act.getPackageName());
        if (id != 0) i.setImageResource(id);
        c.addView(i, new LinearLayout.LayoutParams(dp(28), dp(28)));
        TextView t = text(label, 12.5f, TEXT, false); t.setGravity(Gravity.CENTER); t.setMaxLines(2); t.setPadding(0, dp(5), 0, 0); c.addView(t);
        c.setBackground(ripple(color, 12)); c.setContentDescription(label);
        c.setOnClickListener(v -> { d.dismiss(); run.run(); });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1); p.setMargins(dp(3), dp(3), dp(3), dp(3));
        line.addView(c, p); used++;
    }
    /** Chèn ô trống cho hàng cuối để các ô luôn rộng bằng nhau. */
    private void fill() {
        if (line == null) return;
        for (; used < COLS; used++) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1); p.setMargins(dp(3), dp(3), dp(3), dp(3)); line.addView(new View(act), p); }
        line = null; used = 0;
    }

    private RippleDrawable ripple(int c, int r) { GradientDrawable g = new GradientDrawable(); g.setColor(c); g.setCornerRadius(dp(r)); return new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), g, null); }
    private LinearLayout col() { LinearLayout l = new LinearLayout(act); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private TextView text(String s, float size, int color, boolean bold) { TextView t = new TextView(act); t.setText(s); t.setTextSize(size); t.setTextColor(color); if (bold) t.setTypeface(Typeface.DEFAULT_BOLD); return t; }
    private int dp(float v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, act.getResources().getDisplayMetrics())); }
    private void toast(String s) { Toast.makeText(act, s, Toast.LENGTH_LONG).show(); }
}
