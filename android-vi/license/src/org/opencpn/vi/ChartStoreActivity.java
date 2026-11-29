package org.opencpn.vi;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Kho hải đồ: dán link (Google Drive hoặc link tải trực tiếp), bấm tải về thư mục hải đồ của OpenCPN. */
public class ChartStoreActivity extends Activity {
    static final int NAVY = 0xFF0B2A4A, TEAL = 0xFF0E7C86, RED = 0xFFC0392B, GREEN = 0xFF1E8449, GREY = 0xFF5D6D7E;
    static final String SUB = "Charts/KhoHaiDo";

    SharedPreferences sp;
    DownloadManager dm;
    final Handler ui = new Handler(Looper.getMainLooper());
    LinearLayout listBox, localBox, progBox;
    TextView progText;
    ProgressBar prog;
    EditText nameBox, urlBox;
    final Runnable poll = this::pollDownloads;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!LicenseActivity.hasValidLicense(this)) {     // phải có bản quyền mới dùng kho
            startActivity(new Intent(this, LicenseActivity.class));
            finish();
            return;
        }
        sp = getSharedPreferences("ocpn_vi_store", MODE_PRIVATE);
        dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        build();
    }

    @Override protected void onResume() { super.onResume(); if (dm != null) { refreshAll(); ui.post(poll); } }
    @Override protected void onPause() { super.onPause(); ui.removeCallbacks(poll); }

    static File chartDir(Context c) {
        File d = new File(c.getExternalFilesDir(null), SUB);
        if (!d.exists()) d.mkdirs();
        return d;
    }

    // ---------- giao diện ----------
    int dp(float v) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }
    GradientDrawable round(int color, int r) { GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(dp(r)); return g; }
    TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD); return t;
    }
    Button btn(String s, int color, View.OnClickListener l) {
        Button b = new Button(this); b.setText(s); b.setAllCaps(false); b.setTextSize(15); b.setTextColor(Color.WHITE);
        b.setBackground(round(color, 10)); b.setOnClickListener(l); b.setPadding(dp(14), 0, dp(14), 0); return b;
    }
    LinearLayout card(LinearLayout parent) {
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(round(Color.WHITE, 14)); c.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(12);
        parent.addView(c, lp); return c;
    }
    LinearLayout row() { LinearLayout r = new LinearLayout(this); r.setOrientation(LinearLayout.HORIZONTAL); r.setGravity(Gravity.CENTER_VERTICAL); return r; }
    LinearLayout.LayoutParams weight(int topDp) { LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1f); lp.topMargin = dp(topDp); return lp; }

    void build() {
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(0xFFEEF3F7);
        LinearLayout outer = new LinearLayout(this); outer.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(dp(14), dp(14), dp(14), dp(24));
        int w = Math.min(getResources().getDisplayMetrics().widthPixels, dp(720));
        outer.addView(root, new LinearLayout.LayoutParams(w, -2));
        sv.addView(outer); setContentView(sv);

        LinearLayout head = new LinearLayout(this); head.setOrientation(LinearLayout.VERTICAL); head.setBackground(round(NAVY, 14));
        head.setPadding(dp(16), dp(14), dp(16), dp(14)); root.addView(head);
        head.addView(text("Kho hải đồ", 24, Color.WHITE, true));
        head.addView(text("Dán link Google Drive hoặc link tải trực tiếp (.mbtiles, .kap, .zip, ENC…). Hải đồ được lưu vào thư mục OpenCPN tự đọc.", 14, 0xFFD6EAF8, false));

        // thêm link
        LinearLayout add = card(root);
        add.addView(text("Thêm link", 17, NAVY, true));
        nameBox = new EditText(this); nameBox.setHint("Tên vùng (vd: Quảng Ninh)"); nameBox.setSingleLine(true); add.addView(nameBox);
        urlBox = new EditText(this); urlBox.setHint("Dán link vào đây"); urlBox.setSingleLine(true);
        urlBox.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI); add.addView(urlBox);
        LinearLayout r1 = row(); add.addView(r1);
        Button paste = btn("Dán", GREY, v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            ClipData cd = cm.getPrimaryClip();
            if (cd != null && cd.getItemCount() > 0 && cd.getItemAt(0).getText() != null) urlBox.setText(cd.getItemAt(0).getText().toString().trim());
        });
        Button save = btn("Lưu vào kho", TEAL, v -> addLink(false));
        Button now = btn("Tải ngay", GREEN, v -> addLink(true));
        LinearLayout.LayoutParams a = weight(8); a.rightMargin = dp(6); r1.addView(paste, a);
        LinearLayout.LayoutParams bb = weight(8); bb.rightMargin = dp(6); r1.addView(save, bb);
        r1.addView(now, weight(8));

        // tiến trình
        progBox = card(root); progBox.setVisibility(View.GONE);
        progBox.addView(text("Đang tải", 17, NAVY, true));
        prog = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal); prog.setMax(1000); progBox.addView(prog, new LinearLayout.LayoutParams(-1, dp(14)));
        progText = text("", 14, GREY, false); progBox.addView(progText);

        // danh sách link
        LinearLayout lc = card(root);
        lc.addView(text("Link trong kho", 17, NAVY, true));
        listBox = new LinearLayout(this); listBox.setOrientation(LinearLayout.VERTICAL); lc.addView(listBox);

        // hải đồ trên máy
        LinearLayout loc = card(root);
        loc.addView(text("Hải đồ đã tải trên máy", 17, NAVY, true));
        localBox = new LinearLayout(this); localBox.setOrientation(LinearLayout.VERTICAL); loc.addView(localBox);

        LinearLayout foot = card(root);
        foot.addView(text("Sau khi tải xong: thoát hẳn OpenCPN rồi mở lại để nạp hải đồ mới. Hải đồ MBTiles cần bật OpenGL (Cài đặt → Hiển thị).", 14, GREY, false));
        Button open = btn("Mở OpenCPN", NAVY, v -> { startActivity(new Intent(this, LicenseActivity.class)); finish(); });
        LinearLayout.LayoutParams ol = new LinearLayout.LayoutParams(-1, dp(50)); ol.topMargin = dp(10); foot.addView(open, ol);
    }

    // ---------- kho link ----------
    JSONArray links() { try { return new JSONArray(sp.getString("links", "[]")); } catch (Exception e) { return new JSONArray(); } }
    void saveLinks(JSONArray a) { sp.edit().putString("links", a.toString()).apply(); }

    void addLink(boolean start) {
        String url = urlBox.getText().toString().trim(), name = nameBox.getText().toString().trim();
        if (!url.startsWith("http")) { toast("Link phải bắt đầu bằng http:// hoặc https://"); return; }
        if (name.isEmpty()) name = "Hải đồ " + (links().length() + 1);
        try {
            JSONArray a = links();
            JSONObject o = new JSONObject().put("name", name).put("url", url).put("id", System.currentTimeMillis());
            a.put(o); saveLinks(a);
            urlBox.setText(""); nameBox.setText("");
            refreshAll();
            if (start) startDownload(o);
            else toast("Đã lưu vào kho");
        } catch (Exception e) { toast("Lỗi: " + e.getMessage()); }
    }

    void removeLink(long id) {
        JSONArray a = links(), b = new JSONArray();
        for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null && o.optLong("id") != id) b.put(o); }
        saveLinks(b); refreshAll();
    }

    void refreshAll() { refreshLinks(); refreshLocal(); }

    void refreshLinks() {
        listBox.removeAllViews();
        JSONArray a = links();
        if (a.length() == 0) { listBox.addView(text("Chưa có link nào. Dán link ở trên rồi bấm Lưu vào kho.", 14, GREY, false)); return; }
        for (int i = 0; i < a.length(); i++) {
            final JSONObject o = a.optJSONObject(i); if (o == null) continue;
            LinearLayout item = new LinearLayout(this); item.setOrientation(LinearLayout.VERTICAL);
            item.setBackground(round(0xFFF4F6F7, 10)); item.setPadding(dp(12), dp(10), dp(12), dp(10));
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(-1, -2); ip.topMargin = dp(8); listBox.addView(item, ip);
            item.addView(text(o.optString("name"), 16, NAVY, true));
            String st = o.optString("file", "");
            TextView u = text(st.isEmpty() ? shortUrl(o.optString("url")) : "✓ " + st, 13, st.isEmpty() ? GREY : GREEN, false);
            u.setSingleLine(true); item.addView(u);
            LinearLayout r = row(); item.addView(r);
            Button d = btn(st.isEmpty() ? "Tải về máy" : "Tải lại", GREEN, v -> startDownload(o));
            Button x = btn("Xóa link", RED, v -> confirm("Xóa link \"" + o.optString("name") + "\" khỏi kho? (Hải đồ đã tải vẫn giữ)", () -> removeLink(o.optLong("id"))));
            LinearLayout.LayoutParams l1 = weight(8); l1.rightMargin = dp(6); r.addView(d, l1); r.addView(x, weight(8));
        }
    }

    void refreshLocal() {
        localBox.removeAllViews();
        File[] fs = chartDir(this).listFiles();
        boolean any = false;
        if (fs != null) for (final File f : fs) {
            if (f.getName().endsWith(".part")) continue;
            any = true;
            LinearLayout r = row(); r.setPadding(0, dp(6), 0, dp(6));
            LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL);
            col.addView(text(f.getName(), 15, NAVY, true));
            col.addView(text(human(size(f)) + (f.isDirectory() ? " · thư mục" : ""), 13, GREY, false));
            r.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
            Button del = btn("Xóa", RED, v -> confirm("Xóa hải đồ \"" + f.getName() + "\" khỏi máy?", () -> { delete(f); refreshLocal(); }));
            r.addView(del, new LinearLayout.LayoutParams(-2, dp(44)));
            localBox.addView(r);
        }
        StatFs s = new StatFs(chartDir(this).getAbsolutePath());
        localBox.addView(text((any ? "" : "Chưa có hải đồ nào.\n") + "Bộ nhớ trống: " + human(s.getAvailableBytes()), 13, GREY, false));
    }

    // ---------- tải ----------
    static String directUrl(String url) {
        Matcher m = Pattern.compile("drive\\.google\\.com/(?:file/d/|open\\?id=|uc\\?(?:export=download&)?id=)([\\w-]{20,})").matcher(url);
        if (m.find()) return "https://drive.usercontent.google.com/download?id=" + m.group(1) + "&export=download&confirm=t";
        Matcher m2 = Pattern.compile("[?&]id=([\\w-]{20,})").matcher(url);
        if (url.contains("drive.google.com") && m2.find()) return "https://drive.usercontent.google.com/download?id=" + m2.group(1) + "&export=download&confirm=t";
        if (url.contains("dropbox.com")) return url.replace("dl=0", "dl=1");
        return url;
    }

    void startDownload(final JSONObject o) {
        final String url = directUrl(o.optString("url"));
        progBox.setVisibility(View.VISIBLE); prog.setIndeterminate(true); progText.setText("Đang kiểm tra link…");
        new Thread(() -> {
            String err = null, fname = null, ctype = null; long len = -1;
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setInstanceFollowRedirects(true); c.setConnectTimeout(15000); c.setReadTimeout(20000);
                c.setRequestProperty("Range", "bytes=0-0");
                int code = c.getResponseCode();
                ctype = c.getContentType();
                String cd = c.getHeaderField("Content-Disposition");
                String cr = c.getHeaderField("Content-Range");
                if (cr != null && cr.contains("/")) try { len = Long.parseLong(cr.substring(cr.lastIndexOf('/') + 1).trim()); } catch (Exception ignored) {}
                if (len < 0) len = c.getContentLengthLong();
                c.disconnect();
                if (code >= 400) err = "Máy chủ trả lỗi " + code + ". Kiểm tra link.";
                else if (ctype != null && ctype.startsWith("text/html")) err = "Link không tải trực tiếp được. Với Google Drive: bấm Chia sẻ → \"Bất kỳ ai có đường liên kết\".";
                fname = fileName(cd, url, o.optString("name"));
            } catch (Exception e) { err = "Không kết nối được: " + e.getMessage(); }
            final String fe = err, fn = fname; final long fl = len;
            ui.post(() -> {
                if (fe != null) { prog.setIndeterminate(false); progText.setText(fe); return; }
                long free = new StatFs(chartDir(this).getAbsolutePath()).getAvailableBytes();
                long need = fn.toLowerCase(Locale.ROOT).endsWith(".zip") ? fl * 2 : fl;
                if (fl > 0 && need > free) { prog.setIndeterminate(false); progText.setText("Không đủ bộ nhớ: cần " + human(need) + ", còn " + human(free)); return; }
                enqueue(o, url, fn, fl);
            });
        }).start();
    }

    void enqueue(JSONObject o, String url, String fname, long len) {
        File target = new File(chartDir(this), fname);
        if (target.exists()) delete(target);
        DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
        r.setTitle("Kho hải đồ: " + o.optString("name"));
        r.setDescription(fname);
        r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        r.setDestinationInExternalFilesDir(this, null, SUB + "/" + fname);
        r.setAllowedOverMetered(true); r.setAllowedOverRoaming(true);
        long did = dm.enqueue(r);
        try {
            JSONArray a = links();
            for (int i = 0; i < a.length(); i++) { JSONObject x = a.optJSONObject(i); if (x != null && x.optLong("id") == o.optLong("id")) { x.put("dl", did); x.put("pending", fname); x.remove("file"); } }
            saveLinks(a);
        } catch (Exception ignored) {}
        toast("Bắt đầu tải " + fname + (len > 0 ? " (" + human(len) + ")" : "") + ". Có thể tắt màn hình này, tải vẫn chạy.");
        ui.removeCallbacks(poll); ui.post(poll);
    }

    void pollDownloads() {
        JSONArray a = links(); boolean active = false, changed = false; StringBuilder sb = new StringBuilder(); long sum = 0, tot = 0;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i); if (o == null || !o.has("dl")) continue;
            long did = o.optLong("dl");
            Cursor c = dm.query(new DownloadManager.Query().setFilterById(did));
            if (c == null) continue;
            try {
                if (!c.moveToFirst()) { o.remove("dl"); changed = true; continue; }
                int st = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                long got = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                long all = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                String name = o.optString("name");
                if (st == DownloadManager.STATUS_SUCCESSFUL) {
                    String fn = o.optString("pending");
                    o.remove("dl"); o.remove("pending"); changed = true;
                    finishFile(o, fn);
                } else if (st == DownloadManager.STATUS_FAILED) {
                    int reason = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON));
                    o.remove("dl"); o.remove("pending"); changed = true;
                    sb.append(name).append(": tải lỗi (mã ").append(reason).append(")\n");
                } else {
                    active = true; sum += got; if (all > 0) tot += all;
                    sb.append(name).append(": ").append(human(got)).append(all > 0 ? " / " + human(all) : "")
                      .append(st == DownloadManager.STATUS_PAUSED ? " (tạm dừng – chờ mạng)" : st == DownloadManager.STATUS_PENDING ? " (đang chờ)" : "").append("\n");
                }
            } finally { c.close(); }
        }
        if (changed) { saveLinks(a); refreshAll(); }
        if (active || sb.length() > 0) {
            progBox.setVisibility(View.VISIBLE);
            prog.setIndeterminate(active && tot == 0);
            if (tot > 0) prog.setProgress((int) (sum * 1000 / tot));
            if (!active) prog.setProgress(0);
            progText.setText(sb.toString().trim());
        }
        if (active) ui.postDelayed(poll, 1000);
    }

    void finishFile(final JSONObject o, final String fn) {
        final File f = new File(chartDir(this), fn);
        if (fn.toLowerCase(Locale.ROOT).endsWith(".zip") && f.exists()) {
            progText.setText("Đang giải nén " + fn + "…");
            new Thread(() -> {
                String err = null;
                File out = new File(chartDir(this), fn.substring(0, fn.length() - 4));
                try { unzip(f, out); f.delete(); } catch (Exception e) { err = e.getMessage(); }
                final String fe = err;
                ui.post(() -> {
                    markDone(o, fe == null ? out.getName() : fn);
                    progText.setText(fe == null ? "Đã tải và giải nén: " + out.getName() + "\nThoát rồi mở lại OpenCPN để nạp hải đồ." : "Giải nén lỗi: " + fe);
                    refreshAll();
                });
            }).start();
        } else {
            markDone(o, fn);
            progText.setText("Đã tải xong: " + fn + "\nThoát rồi mở lại OpenCPN để nạp hải đồ.");
        }
    }

    void markDone(JSONObject o, String file) {
        try {
            JSONArray a = links();
            for (int i = 0; i < a.length(); i++) { JSONObject x = a.optJSONObject(i); if (x != null && x.optLong("id") == o.optLong("id")) x.put("file", file); }
            saveLinks(a);
        } catch (Exception ignored) {}
        refreshLinks();
    }

    static void unzip(File zip, File dir) throws Exception {
        dir.mkdirs();
        String base = dir.getCanonicalPath() + File.separator;
        try (ZipInputStream z = new ZipInputStream(new BufferedInputStream(new FileInputStream(zip)))) {
            ZipEntry e; byte[] buf = new byte[1 << 16];
            while ((e = z.getNextEntry()) != null) {
                File f = new File(dir, e.getName());
                if (!f.getCanonicalPath().startsWith(base)) continue;   // chặn đường dẫn ../
                if (e.isDirectory()) { f.mkdirs(); continue; }
                f.getParentFile().mkdirs();
                try (FileOutputStream os = new FileOutputStream(f)) { int n; while ((n = z.read(buf)) > 0) os.write(buf, 0, n); }
            }
        }
    }

    static String fileName(String cd, String url, String name) {
        String fn = null;
        if (cd != null) {
            Matcher m = Pattern.compile("filename\\*=UTF-8''([^;]+)", Pattern.CASE_INSENSITIVE).matcher(cd);
            if (m.find()) try { fn = URLDecoder.decode(m.group(1), "UTF-8"); } catch (Exception ignored) {}
            if (fn == null) { Matcher m2 = Pattern.compile("filename=\"?([^\";]+)\"?", Pattern.CASE_INSENSITIVE).matcher(cd); if (m2.find()) fn = m2.group(1); }
        }
        if (fn == null) {
            String p = Uri.parse(url).getLastPathSegment();
            if (p != null && p.contains(".") && !p.equals("download")) fn = p;
        }
        if (fn == null) fn = name + ".mbtiles";
        fn = fn.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        return fn.isEmpty() ? "haido.mbtiles" : fn;
    }

    // ---------- tiện ích ----------
    static long size(File f) { if (f.isFile()) return f.length(); long s = 0; File[] k = f.listFiles(); if (k != null) for (File x : k) s += size(x); return s; }
    static void delete(File f) { File[] k = f.listFiles(); if (k != null) for (File x : k) delete(x); f.delete(); }
    static String human(long b) {
        if (b < 0) return "?";
        if (b < 1024 * 1024) return String.format(Locale.ROOT, "%.0f KB", b / 1024.0);
        if (b < 1024L * 1024 * 1024) return String.format(Locale.ROOT, "%.1f MB", b / 1048576.0);
        return String.format(Locale.ROOT, "%.2f GB", b / 1073741824.0);
    }
    static String shortUrl(String u) { return u.length() > 60 ? u.substring(0, 57) + "…" : u; }
    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }
    void confirm(String msg, Runnable yes) {
        new AlertDialog.Builder(this).setMessage(msg).setPositiveButton("Đồng ý", (d, w) -> yes.run()).setNegativeButton("Hủy", null).show();
    }
}
