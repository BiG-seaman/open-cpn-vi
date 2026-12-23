package org.opencpn.vi;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.DownloadManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.StatFs;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Kho hải đồ – cách dùng như Hải đồ VN: bấm mục, chọn tệp, xem dung lượng còn trống, tải, rồi nạp vào OpenCPN.
 * Chạy ở tiến trình riêng (:kho) nên khởi động lại được OpenCPN sau khi tải xong.
 */
public class ChartStoreActivity extends Activity {
    static final int BG = 0xFF0B2233, CARD = 0xFF12324A, BOX = 0xFF0F2A3D, BTN = 0xFF1D4460, BLUE = 0xFF0A84D6, RED = 0xFFB3392F,
            TEXT = 0xFFEAF2F7, SOFT = 0xFF8FB3C9, OK = 0xFF7EE787, BAD = 0xFFFF8A80;
    static final String CATALOG = "https://raw.githubusercontent.com/BiG-seaman/open-cpn-vi/hai-do-nen/kho.json";
    static final long MARGIN = 100L << 20;

    /** Một tệp trong kho. */
    static class Item {
        final String id, name, note, url; final long size;
        Item(JSONObject o) { id = o.optString("id"); name = o.optString("name"); note = o.optString("note"); url = o.optString("url"); size = o.optLong("size", -1); }
        boolean zip() { return file().toLowerCase(Locale.ROOT).endsWith(".zip"); }
        String file() { String s = Uri.parse(url).getLastPathSegment(); return safe(s == null ? id : s); }
    }

    SharedPreferences sp;
    DownloadManager dm;
    File base, dir;
    final Handler ui = new Handler(Looper.getMainLooper());
    final Set<String> unpacking = new HashSet<>();
    LinearLayout catBox, linkBox, localBox, progBox;
    TextView progText, reloadNote;
    ProgressBar prog;
    View reload;
    JSONArray cats = new JSONArray();
    final Runnable poll = this::poll;

    // ---------- vòng đời ----------
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!LicenseActivity.hasValidLicense(this)) { startActivity(new Intent(this, LicenseActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish(); return; }
        sp = getSharedPreferences("ocpn_vi_kho", MODE_PRIVATE);
        dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
        base = getExternalFilesDir(null);
        if (base == null) { toast("Không truy cập được bộ nhớ máy."); finish(); return; }
        dir = ChartConf.storeDir(base);
        loadCatalog();
        build();
        fetchCatalog();
    }
    @Override protected void onResume() { super.onResume(); if (dir != null) { refresh(); ui.removeCallbacks(poll); ui.post(poll); } }
    @Override protected void onPause() { super.onPause(); ui.removeCallbacks(poll); }

    // ---------- danh mục ----------
    void loadCatalog() {
        try { cats = new JSONObject(sp.getString("catalog", "")).getJSONArray("cats"); return; } catch (JSONException ignored) {}
        try (InputStream in = getAssets().open("vi_kho.json")) { cats = new JSONObject(readAll(in)).getJSONArray("cats"); } catch (Exception ignored) {}
    }
    /** Danh mục mới trên GitHub (sửa kho.json là app tự thấy, không phải ra APK mới). */
    void fetchCatalog() {
        new Thread(() -> {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(CATALOG).openConnection();
                c.setConnectTimeout(10000); c.setReadTimeout(10000);
                if (c.getResponseCode() != 200) return;
                String s; try (InputStream in = c.getInputStream()) { s = readAll(in); }
                JSONArray a = new JSONObject(s).getJSONArray("cats");
                if (a.length() == 0) return;
                sp.edit().putString("catalog", s).apply();
                ui.post(() -> { cats = a; if (!isDestroyed()) refresh(); });
            } catch (Exception ignored) {}
        }).start();
    }
    static List<Item> items(JSONObject cat) {
        List<Item> r = new ArrayList<>(); JSONArray f = cat.optJSONArray("files");
        for (int i = 0; f != null && i < f.length(); i++) r.add(new Item(f.optJSONObject(i)));
        return r;
    }

    // ---------- trạng thái ----------
    JSONObject state(String key) { try { return new JSONObject(sp.getString(key, "{}")); } catch (JSONException e) { return new JSONObject(); } }
    void put(String key, String id, Object v) { JSONObject o = state(key); try { if (v == null) o.remove(id); else o.put(id, v); } catch (JSONException ignored) {} sp.edit().putString(key, o.toString()).apply(); }
    /** "done": id → tên tệp/thư mục trong kho. Tệp bị xóa ngoài app thì coi như chưa có. */
    boolean have(String id) { String f = state("done").optString(id); return !f.isEmpty() && new File(dir, f).exists(); }
    boolean busy(String id) { return state("dl").has(id) || unpacking.contains(id); }

    // ---------- giao diện ----------
    int dp(float v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics())); }
    GradientDrawable round(int color, int r) { GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(dp(r)); return g; }
    TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color); if (bold) t.setTypeface(Typeface.DEFAULT_BOLD); return t;
    }
    TextView btn(String s, int color, Runnable r) {
        TextView b = text(s, 15, Color.WHITE, true); b.setGravity(Gravity.CENTER); b.setMinHeight(dp(48));
        b.setPadding(dp(12), dp(10), dp(12), dp(10)); b.setBackground(round(color, 10));
        b.setClickable(true); b.setFocusable(true); b.setOnClickListener(v -> r.run()); return b;
    }
    LinearLayout col() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    LinearLayout row() { LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    static LinearLayout.LayoutParams lp(int w, int h, float wt, int l, int t) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h, wt); p.leftMargin = l; p.topMargin = t; return p; }
    LinearLayout card(LinearLayout root, String title) {
        LinearLayout c = col(); c.setBackground(round(CARD, 14)); c.setPadding(dp(14), dp(12), dp(14), dp(14));
        root.addView(c, lp(-1, -2, 0, 0, dp(12)));
        c.addView(text(title, 17, TEXT, true)); return c;
    }

    void build() {
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(BG); sv.setFillViewport(true);
        LinearLayout outer = row(); outer.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.TOP); sv.addView(outer);
        LinearLayout root = col(); root.setPadding(dp(14), dp(10), dp(14), dp(24));
        outer.addView(root, new LinearLayout.LayoutParams(Math.min(getResources().getDisplayMetrics().widthPixels, dp(720)), -2));
        sv.setOnApplyWindowInsetsListener((v, in) -> { v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom()); return in; });

        LinearLayout head = row(); root.addView(head);
        TextView back = btn("‹", BTN, this::finish); back.setTextSize(22); back.setPadding(0, 0, 0, dp(3)); back.setContentDescription("Quay lại hải đồ");
        head.addView(back, lp(dp(48), dp(48), 0, 0, 0));
        head.addView(text("☁ Kho hải đồ", 22, TEXT, true), lp(0, -2, 1, dp(12), 0));

        LinearLayout r = card(root, "Có hải đồ mới"); reload = r;
        reloadNote = text("Khởi động lại OpenCPN để hải đồ vừa thay đổi hiện lên.", 14, SOFT, false); r.addView(reloadNote);
        r.addView(btn("↻ Khởi động lại OpenCPN", BLUE, this::askRestart), lp(-1, -2, 0, 0, dp(10)));

        progBox = card(root, "Đang tải");
        prog = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal); prog.setMax(1000);
        prog.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFF4FC3F7));
        progBox.addView(prog, lp(-1, dp(10), 0, 0, dp(8)));
        progText = text("", 14, TEXT, false); progBox.addView(progText, lp(-1, -2, 0, 0, dp(6)));
        progBox.addView(btn("Dừng tải", RED, this::cancelAll), lp(-1, -2, 0, 0, dp(8)));
        progBox.setVisibility(View.GONE);

        LinearLayout k = card(root, "Tải hải đồ từ kho");
        catBox = col(); k.addView(catBox);
        k.addView(text("Hải đồ dựng từ OpenStreetMap, dùng tham khảo. Không thay thế hải đồ hàng hải chính thức.", 12.5f, SOFT, false), lp(-1, -2, 0, 0, dp(8)));

        LinearLayout l = card(root, "Link của tôi");
        l.addView(text("Google Drive (chia sẻ \"Bất kỳ ai có đường liên kết\"), Dropbox hoặc link tải trực tiếp. Tệp .mbtiles, .kap hoặc .zip.", 12.5f, SOFT, false));
        l.addView(btn("+ Thêm link", BTN, this::addLink), lp(-1, -2, 0, 0, dp(8)));
        linkBox = col(); l.addView(linkBox);

        LinearLayout o = card(root, "Hải đồ của bạn");
        localBox = col(); o.addView(localBox);
        setContentView(sv);
    }

    void refresh() {
        reload.setVisibility(ChartConf.isDirty(base) && state("dl").length() == 0 && unpacking.isEmpty() ? View.VISIBLE : View.GONE);
        catBox.removeAllViews();
        for (int i = 0; i < cats.length(); i++) {
            JSONObject c = cats.optJSONObject(i); if (c == null) continue;
            List<Item> f = items(c); int n = 0; long sum = 0;
            for (Item x : f) { if (have(x.id)) n++; sum += Math.max(0, x.size); }
            TextView b = btn("⬇ " + c.optString("name"), BLUE, () -> pick(c.optString("name"), f));
            catBox.addView(b, lp(-1, -2, 0, 0, dp(10)));
            catBox.addView(text(c.optString("note") + " · " + f.size() + " tệp, " + human(sum) + (n > 0 ? " · đã có " + n : ""), 12.5f, SOFT, false), lp(-1, -2, 0, dp(2), dp(3)));
        }
        linkBox.removeAllViews();
        JSONArray links = links();
        for (int i = 0; i < links.length(); i++) {
            Item it = new Item(links.optJSONObject(i));
            LinearLayout r = row(), t = col();
            t.addView(text((have(it.id) ? "✅ " : "") + it.name, 15, TEXT, true));
            TextView u = text(it.url, 12, SOFT, false); u.setSingleLine(true); u.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE); t.addView(u);
            r.addView(t, lp(0, -2, 1, 0, 0));
            r.addView(btn(busy(it.id) ? "…" : have(it.id) ? "Tải lại" : "Tải", BLUE, () -> { if (!busy(it.id)) probe(it); }), lp(-2, -2, 0, dp(8), 0));
            TextView x = btn("✕", BTN, () -> ask("Bỏ link \"" + it.name + "\" khỏi danh sách? Hải đồ đã tải vẫn giữ nguyên.", "Bỏ link", () -> removeLink(it.id)));
            x.setContentDescription("Bỏ link " + it.name); r.addView(x, lp(dp(48), -2, 0, dp(6), 0));
            linkBox.addView(r, lp(-1, -2, 0, 0, dp(10)));
        }
        localBox.removeAllViews();
        File[] fs = dir.listFiles((d, n) -> !n.startsWith("."));
        Set<String> loading = new HashSet<>(); JSONObject dl = state("dl");
        for (Iterator<String> it = dl.keys(); it.hasNext(); ) { JSONObject d = dl.optJSONObject(it.next()); if (d != null) loading.add(d.optString("file")); }
        int n = 0;
        if (fs != null) { Arrays.sort(fs); for (File f : fs) {
            if (loading.contains(f.getName())) continue;
            n++;
            LinearLayout r = row(), t = col();
            t.addView(text(title(f.getName()), 15, TEXT, true)); t.addView(text(human(size(f)), 12.5f, SOFT, false));
            r.addView(t, lp(0, -2, 1, 0, 0));
            r.addView(btn("Xóa", RED, () -> ask("Xóa \"" + title(f.getName()) + "\" khỏi máy? Muốn dùng lại phải tải lại.", "Xóa", () -> { delete(f); ChartConf.markDirty(base); refresh(); })), lp(-2, -2, 0, dp(8), 0));
            localBox.addView(r, lp(-1, -2, 0, 0, dp(10)));
        } }
        localBox.addView(text((n == 0 ? "Chưa tải hải đồ nào từ kho. " : "") + "Bộ nhớ máy còn trống: " + human(free()), 12.5f, SOFT, false), lp(-1, -2, 0, 0, dp(8)));
    }

    /** Tên dễ hiểu của tệp đã tải (tra ngược từ danh mục và link). */
    String title(String file) {
        JSONObject done = state("done"); String id = null;
        for (Iterator<String> it = done.keys(); it.hasNext(); ) { String k = it.next(); if (file.equals(done.optString(k))) id = k; }
        if (id == null) return file;
        for (int i = 0; i < cats.length(); i++) for (Item x : items(cats.optJSONObject(i))) if (x.id.equals(id)) return x.name;
        JSONArray l = links(); for (int i = 0; i < l.length(); i++) { Item x = new Item(l.optJSONObject(i)); if (x.id.equals(id)) return x.name; }
        return file;
    }

    /** Hộp chọn tệp như Hải đồ VN: đánh dấu, tổng dung lượng, bộ nhớ còn trống. */
    void pick(String name, List<Item> files) {
        Dialog d = new Dialog(this); d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout b = col(); b.setBackground(round(BOX, 14)); b.setPadding(dp(16), dp(16), dp(16), dp(14));
        int got = 0; for (Item f : files) if (have(f.id)) got++;
        b.addView(text(name, 18, TEXT, true));
        b.addView(text(files.size() + " tệp" + (got > 0 ? ", đã có " + got : "") + ". Chạm để chọn tệp muốn tải.", 14, SOFT, false));
        LinearLayout q = row(); b.addView(q, lp(-1, -2, 0, 0, dp(10)));
        Set<Item> sel = new LinkedHashSet<>(); List<CheckBox> boxes = new ArrayList<>();
        TextView sum = text("", 14.5f, TEXT, false), go = btn("", BLUE, () -> {
            List<Item> l = new ArrayList<>(); for (Item f : files) if (sel.contains(f)) l.add(f);
            d.dismiss(); for (Item f : l) enqueue(f, f.url, f.file(), f.size);
        });
        Runnable upd = () -> {
            long need = 0; for (Item f : sel) need += Math.max(0, f.size) * (f.zip() ? 2 : 1);
            long down = 0; for (Item f : sel) down += Math.max(0, f.size);
            boolean s = !sel.isEmpty() && need + MARGIN > free();
            sum.setText("Đã chọn: " + sel.size() + " tệp – " + human(down) + "\nBộ nhớ máy còn trống: " + human(free())
                + (s ? "\n⚠ Không đủ bộ nhớ, cần thêm khoảng " + human(need + MARGIN - free()) + " (gồm chỗ để giải nén)." : ""));
            sum.setTextColor(s ? BAD : TEXT);
            go.setText("⬇ Tải " + sel.size() + " tệp"); go.setVisibility(sel.isEmpty() || s ? View.GONE : View.VISIBLE);
        };
        q.addView(btn("Chọn tệp chưa có", BTN, () -> { for (int i = 0; i < files.size(); i++) boxes.get(i).setChecked(boxes.get(i).isEnabled() && !have(files.get(i).id)); }), lp(0, -2, 1.4f, 0, 0));
        q.addView(btn("Bỏ chọn", BTN, () -> { for (CheckBox c : boxes) c.setChecked(false); }), lp(0, -2, 1, dp(8), 0));
        LinearLayout list = col(); list.setPadding(0, 0, dp(10), 0); ScrollView sv = new ScrollView(this); sv.addView(list);
        for (Item f : files) {
            LinearLayout r = row(), t = col(); r.setPadding(0, dp(6), 0, dp(6));
            CheckBox c = new CheckBox(this); c.setButtonTintList(android.content.res.ColorStateList.valueOf(0xFF4FC3F7)); boxes.add(c);
            c.setEnabled(!busy(f.id)); c.setContentDescription(f.name);
            c.setOnCheckedChangeListener((v, on) -> { if (on) sel.add(f); else sel.remove(f); upd.run(); });
            r.addView(c);
            t.addView(text((have(f.id) ? "✅ " : "") + f.name, 14.5f, TEXT, false));
            t.addView(text(busy(f.id) ? "Đang tải" : f.note, 12, SOFT, false));
            r.addView(t, lp(0, -2, 1, dp(4), 0)); r.addView(text(human(f.size), 13, 0xFF9FC4DC, false), lp(-2, -2, 0, dp(8), 0));
            r.setOnClickListener(v -> { if (c.isEnabled()) c.toggle(); });
            list.addView(r);
        }
        b.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        b.addView(sum, lp(-1, -2, 0, 0, dp(8)));
        b.addView(text((got > 0 ? "✅ = đã có trên máy, chọn lại sẽ tải lại. " : "") + "Nên dùng Wi-Fi.", 12, SOFT, false), lp(-1, -2, 0, 0, dp(4)));
        LinearLayout a = row(); b.addView(a, lp(-1, -2, 0, 0, dp(10)));
        a.addView(btn("Đóng", BTN, d::dismiss), lp(0, -2, 1, 0, 0)); a.addView(go, lp(0, -2, 1.6f, dp(8), 0));
        upd.run();
        d.setContentView(b);
        d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        int w = Math.min(m.widthPixels - dp(24), dp(520));
        b.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        list.measure(View.MeasureSpec.makeMeasureSpec(w - dp(32), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        // chừa chỗ cho dòng cảnh báo và nút Tải (ẩn cho tới khi chọn)
        int fixed = b.getMeasuredHeight() - sv.getMeasuredHeight() + dp(24);
        d.getWindow().setLayout(w, Math.min(m.heightPixels - dp(64), fixed + list.getMeasuredHeight()));
        d.show();
        dialog = d;
    }
    Dialog dialog;

    // ---------- link của tôi ----------
    JSONArray links() { try { return new JSONArray(sp.getString("links", "[]")); } catch (JSONException e) { return new JSONArray(); } }
    void addLink() {
        LinearLayout b = col(); b.setPadding(dp(20), dp(8), dp(20), 0);
        EditText n = new EditText(this), u = new EditText(this);
        n.setHint("Tên vùng (vd: Quảng Ninh)"); n.setSingleLine(true); u.setHint("https://…"); u.setSingleLine(true);
        u.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        ClipData cd = ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).getPrimaryClip();
        if (cd != null && cd.getItemCount() > 0 && cd.getItemAt(0).getText() != null && cd.getItemAt(0).getText().toString().trim().startsWith("http")) u.setText(cd.getItemAt(0).getText().toString().trim());
        b.addView(n); b.addView(u);
        new AlertDialog.Builder(this).setTitle("Thêm link hải đồ").setView(b).setNegativeButton("Hủy", null).setPositiveButton("Lưu", (d, w) -> {
            String url = u.getText().toString().trim(), name = n.getText().toString().trim();
            if (!url.matches("https?://\\S+")) { toast("Link phải bắt đầu bằng http:// hoặc https://"); return; }
            if (url.contains("/folders/")) { toast("Đây là link thư mục. Hãy dán link của từng tệp."); return; }
            JSONArray a = links();
            try { a.put(new JSONObject().put("id", "link_" + System.currentTimeMillis()).put("name", name.isEmpty() ? "Hải đồ " + (a.length() + 1) : name).put("url", url)); } catch (JSONException ignored) {}
            sp.edit().putString("links", a.toString()).apply(); refresh();
        }).show();
    }
    void removeLink(String id) {
        JSONArray a = links(), b = new JSONArray();
        for (int i = 0; i < a.length(); i++) if (!id.equals(a.optJSONObject(i).optString("id"))) b.put(a.optJSONObject(i));
        sp.edit().putString("links", b.toString()).apply(); refresh();
    }
    static String directUrl(String url) {
        if (url.contains("drive.google.com")) {
            Matcher m = Pattern.compile("(?:/d/|[?&]id=)([\\w-]{20,})").matcher(url);
            if (m.find()) return "https://drive.usercontent.google.com/download?id=" + m.group(1) + "&export=download&confirm=t";
        }
        return url.contains("dropbox.com") ? url.replace("dl=0", "dl=1") : url;
    }
    static String fileName(String cd, String url, String name) {
        String f = null;
        if (cd != null) {
            Matcher m = Pattern.compile("filename\\*=UTF-8''([^;]+)", Pattern.CASE_INSENSITIVE).matcher(cd);
            if (m.find()) try { f = URLDecoder.decode(m.group(1), "UTF-8"); } catch (Exception ignored) {}
            if (f == null) { m = Pattern.compile("filename=\"?([^\";]+)", Pattern.CASE_INSENSITIVE).matcher(cd); if (m.find()) f = m.group(1); }
        }
        if (f == null) { String p = Uri.parse(url).getLastPathSegment(); if (p != null && p.matches(".+\\.\\w{2,8}")) f = p; }
        return safe(f == null ? name + ".mbtiles" : f);
    }
    static String safe(String s) { String r = s.replaceAll("[\\\\/:*?\"<>|;^=\\p{Cntrl}]", "_").trim().replaceAll("^\\.+", ""); return r.isEmpty() ? "haido" : r; }

    /** Link tự thêm: hỏi máy chủ tên, dung lượng, và phát hiện link chưa chia sẻ trước khi tải. */
    void probe(Item it) {
        toast("Đang kiểm tra link…");
        new Thread(() -> {
            String err = null, file = null; long len = -1; String url = directUrl(it.url);
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(15000); c.setReadTimeout(20000); c.setRequestProperty("Range", "bytes=0-0");
                int code = c.getResponseCode(); String ct = c.getContentType(), cr = c.getHeaderField("Content-Range");
                if (code >= 400) err = "Máy chủ báo lỗi " + code + ". Kiểm tra lại link.";
                else if (ct != null && ct.startsWith("text/html")) err = "Link không tải trực tiếp được. Với Google Drive: Chia sẻ ▸ Bất kỳ ai có đường liên kết.";
                if (cr != null && cr.matches(".*/\\d+")) len = Long.parseLong(cr.substring(cr.lastIndexOf('/') + 1)); else if (code == 200) len = c.getContentLengthLong();
                file = fileName(c.getHeaderField("Content-Disposition"), url, it.name);
                c.disconnect();
            } catch (Exception e) { err = "Không kết nối được. Kiểm tra mạng và link."; }
            String fe = err, ff = file; long fl = len;
            ui.post(() -> {
                if (isDestroyed()) return;
                if (fe != null) { alert(fe); return; }
                String x = ff.toLowerCase(Locale.ROOT);
                if (!x.matches(".*\\.(mbtiles|kap|zip|000)")) { alert("OpenCPN không đọc được tệp \"" + ff + "\". Cần tệp .mbtiles, .kap hoặc .zip."); return; }
                long need = fl * (x.endsWith(".zip") ? 2 : 1) + MARGIN;
                if (fl > 0 && need > free()) { alert("Không đủ bộ nhớ: tệp " + human(fl) + ", máy còn trống " + human(free()) + "."); return; }
                ask("Tải \"" + ff + "\"" + (fl > 0 ? " (" + human(fl) + ")" : "") + "?", "Tải", () -> enqueue(it, url, ff, fl));
            });
        }).start();
    }

    // ---------- tải ----------
    /** Tệp tải để ở .tai (ẩn với danh sách), xong mới chuyển vào kho: OpenCPN không bao giờ thấy tệp dở dang. */
    void enqueue(Item it, String url, String file, long size) {
        if (busy(it.id)) return;
        try {
            String tmp = it.id + "_" + file;
            delete(new File(dir, ".tai/" + tmp));
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url)).setTitle("Kho hải đồ").setDescription(it.name)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setDestinationInExternalFilesDir(this, null, ChartConf.SUB + "/.tai/" + tmp);
            put("dl", it.id, new JSONObject().put("dl", dm.enqueue(r)).put("name", it.name).put("file", file).put("tmp", tmp).put("size", size));
        } catch (Exception e) { alert("Không bắt đầu tải được: " + e.getMessage()); }
        refresh(); ui.removeCallbacks(poll); ui.post(poll);
    }

    void poll() {
        JSONObject all = state("dl"); long got = 0, tot = 0; int n = 0; StringBuilder s = new StringBuilder();
        List<String> ids = new ArrayList<>(); for (Iterator<String> i = all.keys(); i.hasNext(); ) ids.add(i.next());
        for (String id : ids) {
            JSONObject o = all.optJSONObject(id); if (o == null) { put("dl", id, null); continue; }
            String name = o.optString("name"); n++;
            if (unpacking.contains(id)) { s.append("• ").append(name).append(": đang đưa vào kho…\n"); continue; }
            int st = -1, why = 0; long g = 0, t = o.optLong("size", -1);
            try (Cursor c = dm.query(new DownloadManager.Query().setFilterById(o.optLong("dl")))) {
                if (c != null && c.moveToFirst()) {
                    st = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)); why = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON));
                    g = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                    long x = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)); if (x > 0) t = x;
                }
            }
            if (st == DownloadManager.STATUS_SUCCESSFUL) { finishFile(id, o); s.append("• ").append(name).append(": đang đưa vào kho…\n"); continue; }
            if (st == DownloadManager.STATUS_FAILED || st == -1) {
                put("dl", id, null); n--;
                if (st == DownloadManager.STATUS_FAILED) { dm.remove(o.optLong("dl")); alert("Tải \"" + name + "\" bị lỗi: " + reason(why)); }
                refresh(); continue;
            }
            got += g; if (t > 0) tot += t;
            s.append("• ").append(name).append(": ").append(human(g)).append(t > 0 ? " / " + human(t) : "")
             .append(st == DownloadManager.STATUS_PAUSED ? " (chờ mạng)" : st == DownloadManager.STATUS_PENDING ? " (chờ tới lượt)" : "").append('\n');
        }
        progBox.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
        prog.setIndeterminate(tot <= 0); if (tot > 0) prog.setProgress((int) Math.min(1000, got * 1000 / tot));
        progText.setText(s.toString().trim());
        if (n > 0) { ui.removeCallbacks(poll); ui.postDelayed(poll, 1000); }
    }
    static String reason(int r) {
        if (r == 401 || r == 403 || r == 404) return "không tìm thấy tệp hoặc tệp chưa được chia sẻ (" + r + ").";
        if (r == DownloadManager.ERROR_INSUFFICIENT_SPACE) return "máy hết bộ nhớ.";
        return "mã " + r + ". Kiểm tra mạng rồi tải lại.";
    }

    void finishFile(String id, JSONObject o) {
        if (!unpacking.add(id)) return;
        File tmp = new File(dir, ".tai/" + o.optString("tmp")); String file = o.optString("file");
        new Thread(() -> {
            String err = null, out = file;
            try {
                if (file.toLowerCase(Locale.ROOT).endsWith(".zip")) {
                    out = file.substring(0, file.length() - 4);
                    File part = new File(dir, ".tai/" + id + "_x"), dst = new File(dir, out);
                    delete(part);
                    if (unzip(tmp, part) == 0) throw new IOException("tệp zip không có hải đồ (.kap, .mbtiles, ENC, CM93)");
                    delete(dst); if (!part.renameTo(dst)) throw new IOException("không ghi được vào kho");
                } else { File dst = new File(dir, out); delete(dst); if (!tmp.renameTo(dst)) throw new IOException("không ghi được vào kho"); }
            } catch (Exception e) { err = e.getMessage(); delete(new File(dir, ".tai/" + id + "_x")); }
            delete(tmp);
            String fe = err, fo = out;
            ui.post(() -> {
                unpacking.remove(id); put("dl", id, null);
                if (fe == null) { put("done", id, fo); ChartConf.markDirty(base); }
                if (isDestroyed()) return;
                if (fe != null) alert("Không đưa được \"" + o.optString("name") + "\" vào kho: " + fe);
                refresh(); ui.removeCallbacks(poll); ui.post(poll);
            });
        }).start();
    }
    /** @return số tệp hải đồ đã giải nén. */
    static int unzip(File zip, File to) throws IOException {
        int n = 0; String root = to.getCanonicalPath() + File.separator;
        if (!to.mkdirs() && !to.isDirectory()) throw new IOException("không tạo được thư mục");
        try (ZipInputStream z = new ZipInputStream(new BufferedInputStream(new FileInputStream(zip), 1 << 16))) {
            byte[] buf = new byte[1 << 16];
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                File f = new File(to, e.getName());
                if (!f.getCanonicalPath().startsWith(root)) continue;          // chặn đường dẫn ../
                if (e.isDirectory()) { f.mkdirs(); continue; }
                f.getParentFile().mkdirs();
                try (FileOutputStream o = new FileOutputStream(f)) { for (int k; (k = z.read(buf)) > 0; ) o.write(buf, 0, k); }
                if (f.getName().toLowerCase(Locale.ROOT).matches(".*\\.(kap|mbtiles|000|gemf|[a-gz])")) n++;
            }
        }
        return n;
    }
    void cancelAll() {
        ask("Dừng mọi lượt đang tải? Phần đã tải dở sẽ bị xóa.", "Dừng", () -> {
            JSONObject all = state("dl"); List<String> ids = new ArrayList<>(); for (Iterator<String> i = all.keys(); i.hasNext(); ) ids.add(i.next());
            for (String id : ids) if (!unpacking.contains(id)) { dm.remove(all.optJSONObject(id).optLong("dl")); put("dl", id, null); }
            refresh(); ui.removeCallbacks(poll); ui.post(poll);
        });
    }

    // ---------- khởi động lại OpenCPN ----------
    void askRestart() { ask("OpenCPN sẽ đóng rồi mở lại để quét hải đồ mới. Nếu đang dẫn đường hoặc ghi vệt nước thì nên làm khi tàu đã ổn định.\n\nLúc mở lại, OpenCPN hỏi cập nhật cơ sở dữ liệu hải đồ: bấm OK và chờ.", "Khởi động lại", this::restart); }
    void restart() {
        reloadNote.setText("Đang đóng OpenCPN…");
        new Thread(() -> {
            int pid = mainPid();
            if (pid > 0) try {
                Bundle r = getContentResolver().call(ViInit.URI, "exit", null, null);
                if (r != null && r.getBoolean("qt")) {
                    for (int i = 0; i < 60 && mainPid() == pid; i++) Thread.sleep(250);
                    if (mainPid() == pid) { Process.killProcess(pid); Thread.sleep(800); }     // quá 15 giây không tự đóng
                }
            } catch (Exception ignored) {}
            ui.post(() -> { startActivity(new Intent(this, LicenseActivity.class).setAction(Intent.ACTION_MAIN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)); finish(); });
        }).start();
    }
    int mainPid() {
        List<ActivityManager.RunningAppProcessInfo> l = ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).getRunningAppProcesses();
        if (l != null) for (ActivityManager.RunningAppProcessInfo p : l) if (p.processName.equals(getPackageName())) return p.pid;
        return -1;
    }

    // ---------- tiện ích ----------
    long free() { try { return new StatFs(dir.getAbsolutePath()).getAvailableBytes(); } catch (Exception e) { return 0; } }
    static long size(File f) { if (f.isFile()) return f.length(); long s = 0; File[] k = f.listFiles(); if (k != null) for (File x : k) s += size(x); return s; }
    static void delete(File f) { File[] k = f.listFiles(); if (k != null) for (File x : k) delete(x); f.delete(); }
    static String human(long b) {
        if (b < 0) return "chưa rõ dung lượng";
        if (b < 1L << 30) return String.format(Locale.GERMANY, b < 10L << 20 ? "%.1f MB" : "%.0f MB", b / 1048576.0);
        return String.format(Locale.GERMANY, "%.2f GB", b / 1073741824.0);
    }
    static String readAll(InputStream in) throws IOException { ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[8192]; for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n); return new String(o.toByteArray(), StandardCharsets.UTF_8); }
    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }
    void alert(String s) { if (!isFinishing() && !isDestroyed()) new AlertDialog.Builder(this).setMessage(s).setPositiveButton("Đóng", null).show(); }
    void ask(String s, String yes, Runnable r) { new AlertDialog.Builder(this).setMessage(s).setPositiveButton(yes, (d, w) -> r.run()).setNegativeButton("Hủy", null).show(); }
}
