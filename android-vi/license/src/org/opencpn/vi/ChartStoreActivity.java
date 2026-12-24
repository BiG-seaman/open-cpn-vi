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
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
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
        final String id, name, note, url, path; final long size;
        Item(JSONObject o) { path = o.optString("path"); id = o.optString("id"); name = o.optString("name"); note = o.optString("note"); url = o.optString("url"); size = o.optLong("size", -1); }
        boolean zip() { return file().toLowerCase(Locale.ROOT).endsWith(".zip"); }
        String file() { if (!path.isEmpty()) return path; String s = Uri.parse(url).getLastPathSegment(); return safe(s == null ? id : s); }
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
        JSONArray l = links();              // tự quét lại thư mục đã quá 12 giờ để thấy tệp mới
        for (int i = 0; i < l.length(); i++) if (folder(l.optJSONObject(i)) && Math.abs(System.currentTimeMillis() - l.optJSONObject(i).optLong("at")) > 12 * 3600000L) scan(l.optJSONObject(i), true);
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
        List<Item> r = new ArrayList<>(); JSONArray f = cat.optJSONArray("files"); String d = cat.optString("dir");
        for (int i = 0; f != null && i < f.length(); i++) {
            JSONObject o = f.optJSONObject(i); String p = o.optString("path"); int cut = p.lastIndexOf('/');
            if (!p.isEmpty()) try { o = new JSONObject(o.toString()).put("path", d + "/" + p).put("note", cut > 0 ? p.substring(0, cut) : ""); } catch (JSONException ignored) {}
            r.add(new Item(o));
        }
        return r;
    }

    // ---------- trạng thái ----------
    JSONObject state(String key) { try { return new JSONObject(sp.getString(key, "{}")); } catch (JSONException e) { return new JSONObject(); } }
    void put(String key, String id, Object v) { JSONObject o = state(key); try { if (v == null) o.remove(id); else o.put(id, v); } catch (JSONException ignored) {} sp.edit().putString(key, o.toString()).apply(); }
    /** "done": id → tên tệp/thư mục trong kho. Tệp bị xóa ngoài app thì coi như chưa có. */
    boolean have(String id) { String f = state("done").optString(id); return !f.isEmpty() && !ChartConf.at(dir, f).isEmpty(); }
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
        l.addView(text("Dán link thư mục Google Drive (chia sẻ \"Bất kỳ ai có đường liên kết\"): app tự quét mọi hải đồ bên trong, kể cả thư mục con. Link một tệp cũng dùng được.", 12.5f, SOFT, false));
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
            if (folder(links.optJSONObject(i))) { linkBox.addView(folderCard(links.optJSONObject(i)), lp(-1, -2, 0, 0, dp(12))); continue; }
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
        Map<String, List<File>> fs = new TreeMap<>();
        for (File d : new File[]{dir, new File(dir, ChartConf.SHOW)}) { File[] k = d.listFiles((x, m) -> !m.startsWith(".")); if (k != null) for (File f : k) if (!f.getName().equals("basemap")) fs.computeIfAbsent(f.getName(), x -> new ArrayList<>()).add(f); }
        Set<String> loading = new HashSet<>(); JSONObject dl = state("dl");
        for (Iterator<String> it = dl.keys(); it.hasNext(); ) { JSONObject d = dl.optJSONObject(it.next()); if (d != null) loading.add(ChartConf.ascii(d.optString("file"))); }
        int n = 0;
        for (Map.Entry<String, List<File>> en : fs.entrySet()) { String f = en.getKey(); List<File> all = en.getValue(); long z = 0; for (File x : all) z += size(x);
            if (loading.contains(f)) continue;
            n++;
            LinearLayout r = row(), t = col();
            t.addView(text(title(f), 15, TEXT, true)); t.addView(text(human(z), 12.5f, SOFT, false));
            r.addView(t, lp(0, -2, 1, 0, 0));
            r.addView(btn("Xóa", RED, () -> ask("Xóa \"" + title(f) + "\" khỏi máy? Muốn dùng lại phải tải lại.", "Xóa", () -> { for (File x : all) delete(x); ChartConf.markDirty(base); refresh(); })), lp(-2, -2, 0, dp(8), 0));
            localBox.addView(r, lp(-1, -2, 0, 0, dp(10)));
        }
        localBox.addView(text((n == 0 ? "Chưa tải hải đồ nào từ kho. " : "") + "Bộ nhớ máy còn trống: " + human(free()), 12.5f, SOFT, false), lp(-1, -2, 0, 0, dp(8)));
    }

    /** Tên dễ hiểu của tệp đã tải (tra ngược từ danh mục và link). */
    String title(String file) {
        JSONObject done = state("done"); String id = null;
        for (Iterator<String> it = done.keys(); it.hasNext(); ) { String k = it.next(); if (file.equals(ChartConf.ascii(done.optString(k)))) id = k; }
        if (id == null) {
            JSONArray l = links(); for (int i = 0; i < l.length(); i++) { String d = l.optJSONObject(i).optString("dir"); if (!d.isEmpty() && file.equals(ChartConf.ascii(d))) return d; }
            return file;
        }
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
            d.dismiss(); for (Item f : l) queue(f, f.url, f.file(), f.size); started();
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
        n.setHint("Tên (bỏ trống: lấy tên thư mục)"); n.setSingleLine(true); u.setHint("https://drive.google.com/drive/folders/…"); u.setSingleLine(true);
        u.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        ClipData cd = ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).getPrimaryClip();
        if (cd != null && cd.getItemCount() > 0 && cd.getItemAt(0).getText() != null && cd.getItemAt(0).getText().toString().contains("http")) u.setText(firstUrl(cd.getItemAt(0).getText().toString()));
        b.addView(u); b.addView(n);
        new AlertDialog.Builder(this).setTitle("Thêm link hải đồ").setView(b).setNegativeButton("Hủy", null).setPositiveButton("Lưu", (d, w) -> {
            String url = firstUrl(u.getText().toString()), name = n.getText().toString().trim();
            if (!url.matches("https?://\\S+")) { toast("Link phải bắt đầu bằng http:// hoặc https://"); return; }
            add(url, name);
        }).show();
    }
    static String firstUrl(String s) { Matcher m = Pattern.compile("https?://\\S+").matcher(s); return m.find() ? m.group() : s.trim(); }
    void add(String url, String name) {
        JSONArray a = links(); String fid = DriveFolder.id(url);
        for (int i = 0; fid != null && i < a.length(); i++) if (fid.equals(DriveFolder.id(a.optJSONObject(i).optString("url")))) { toast("Thư mục này đã có trong danh sách, đang quét lại."); scan(a.optJSONObject(i), false); return; }
        JSONObject l = new JSONObject();
        try { l.put("id", "link_" + System.currentTimeMillis()).put("name", name.isEmpty() && fid == null ? "Hải đồ " + (a.length() + 1) : name).put("url", url); } catch (JSONException ignored) {}
        a.put(l); saveLinks(a); refresh();
        if (fid != null) scan(l, false);
    }
    void removeLink(String id) {
        JSONArray a = links(), b = new JSONArray();
        for (int i = 0; i < a.length(); i++) if (!id.equals(a.optJSONObject(i).optString("id"))) b.put(a.optJSONObject(i));
        saveLinks(b); refresh();
    }
    void saveLinks(JSONArray a) { sp.edit().putString("links", a.toString()).apply(); }

    // ---------- link thư mục tổng ----------
    static boolean folder(JSONObject l) { return DriveFolder.id(l.optString("url")) != null; }
    /** id link → dòng trạng thái đang quét. Chỉ dùng trên luồng giao diện. */
    final Map<String, String> scanning = new HashMap<>();

    /** Quét lại mọi thư mục con, giữ dung lượng đã biết. quiet: tự quét lúc mở Kho, lỗi mạng thì thôi, vẫn dùng danh sách cũ. */
    void scan(JSONObject link, boolean quiet) {
        String id = link.optString("id"), url = link.optString("url");
        if (scanning.containsKey(id)) return;
        scanning.put(id, "Đang quét thư mục…"); refresh();
        Map<String, Long> old = new HashMap<>(); for (Item x : items(link)) if (x.size > 0) old.put(x.id, x.size);
        new Thread(() -> {
            String err = null; DriveFolder.Result r = null; JSONArray files = new JSONArray();
            try {
                r = DriveFolder.scan(url, net, (d, f) -> say(id, "Đang quét… " + d + " thư mục, " + f + " tệp hải đồ"));
                Map<String, Long> sizes = sizes(id, r.files, old);
                for (DriveFolder.F f : r.files) files.put(new JSONObject().put("id", "drv_" + f.id).put("name", f.name).put("path", f.path).put("url", f.url).put("size", sizes.getOrDefault("drv_" + f.id, -1L)));
            } catch (FileNotFoundException e) { err = "Không đọc được thư mục. Trên Google Drive bấm Chia sẻ ▸ Quyền truy cập chung ▸ Bất kỳ ai có đường liên kết, rồi bấm Quét lại.";
            } catch (Exception e) { err = "Không quét được thư mục. Kiểm tra mạng rồi bấm Quét lại."; }
            String fe = err; DriveFolder.Result fr = r;
            ui.post(() -> {
                scanning.remove(id);
                if (fe == null) store(id, fr, files);
                if (isDestroyed()) return;
                refresh(); if (fe != null && !quiet) alert(fe);
            });
        }).start();
    }
    private void say(String id, String s) { ui.post(() -> { if (scanning.containsKey(id) && !isDestroyed()) { scanning.put(id, s); TextView t = linkBox.findViewWithTag(id); if (t != null) t.setText(s); } }); }
    private void store(String id, DriveFolder.Result r, JSONArray files) {
        JSONArray a = links();
        for (int i = 0; i < a.length(); i++) { JSONObject l = a.optJSONObject(i); if (!id.equals(l.optString("id"))) continue;
            try {
                if (l.optString("name").isEmpty()) l.put("name", r.title.isEmpty() ? "Thư mục " + (i + 1) : r.title);
                if (l.optString("dir").isEmpty()) l.put("dir", freeDir(a, safe(l.optString("name"))));
                l.put("files", files).put("at", System.currentTimeMillis()).put("skip", r.skipped).put("closed", r.unreadable);
            } catch (JSONException ignored) {}
        }
        saveLinks(a);
    }
    /** Mỗi link một thư mục riêng trong kho: hai link có tệp trùng tên không ghi đè nhau. */
    private String freeDir(JSONArray links, String want) {
        Set<String> used = new HashSet<>(); for (int i = 0; i < links.length(); i++) used.add(ChartConf.ascii(links.optJSONObject(i).optString("dir")).toLowerCase(Locale.ROOT));
        String d = want; for (int i = 2; used.contains(ChartConf.ascii(d).toLowerCase(Locale.ROOT)) || !ChartConf.at(dir, d).isEmpty(); i++) d = want + " " + i;
        return d;
    }
    static DriveFolder.Net net = ChartStoreActivity::page;                 // đổi được khi kiểm thử
    static Function<String, Long> sizer = ChartStoreActivity::remoteSize;
    static long remoteSize(String url) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(15000); c.setReadTimeout(20000); c.setRequestProperty("Range", "bytes=0-0");
            String r = c.getResponseCode() == 206 ? c.getHeaderField("Content-Range") : null; c.disconnect();
            if (r != null && r.matches(".*/\\d+")) return Long.parseLong(r.substring(r.lastIndexOf('/') + 1));
        } catch (Exception ignored) {}
        return -1;
    }
    static String page(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(30000); c.setRequestProperty("User-Agent", "Mozilla/5.0");
        try {
            int code = c.getResponseCode();
            if (code == 401 || code == 403 || code == 404) throw new FileNotFoundException(url);
            if (code != 200) throw new IOException("HTTP " + code);
            try (InputStream in = c.getInputStream()) { return readAll(in); }
        } finally { c.disconnect(); }
    }
    /** Trang danh sách không ghi dung lượng: hỏi 1 byte đầu của từng tệp, 6 tệp một lúc. */
    private Map<String, Long> sizes(String link, List<DriveFolder.F> files, Map<String, Long> known) throws InterruptedException {
        Map<String, Long> out = new ConcurrentHashMap<>(known); ExecutorService ex = Executors.newFixedThreadPool(6); AtomicInteger n = new AtomicInteger();
        for (DriveFolder.F f : files) if (!out.containsKey("drv_" + f.id)) ex.execute(() -> {
            long z = sizer.apply(f.url); if (z >= 0) out.put("drv_" + f.id, z);
            say(link, "Đang hỏi dung lượng… " + n.incrementAndGet() + "/" + files.size() + " tệp");
        });
        ex.shutdown(); ex.awaitTermination(5, TimeUnit.MINUTES); ex.shutdownNow();
        return out;
    }

    View folderCard(JSONObject l) {
        String id = l.optString("id"), name = l.optString("name").isEmpty() ? "Thư mục mới" : l.optString("name"), busy = scanning.get(id);
        List<Item> f = items(l), miss = new ArrayList<>(); long sum = 0; boolean unknown = false;
        for (Item x : f) { if (!have(x.id)) miss.add(x); if (x.size > 0) sum += x.size; else unknown = true; }
        LinearLayout c = col(); c.setBackground(round(BOX, 12)); c.setPadding(dp(12), dp(10), dp(12), dp(12));
        c.addView(text("📁 " + name, 16, TEXT, true));
        String st = busy != null ? busy : l.optLong("at") == 0 ? "Chưa quét được. Bấm Quét lại."
            : f.isEmpty() ? "Không có tệp hải đồ nào (.mbtiles, .kap, .zip, .000)."
            : f.size() + " tệp · " + (unknown ? "hơn " : "") + human(sum) + " · đã có " + (f.size() - miss.size());
        if (busy == null && l.optInt("skip") > 0) st += "\nBỏ qua " + l.optInt("skip") + " tệp không phải hải đồ OpenCPN đọc được.";
        if (busy == null && l.optInt("closed") > 0) st += "\n" + l.optInt("closed") + " thư mục con chưa chia sẻ công khai nên không đọc được.";
        TextView t = text(st, 13, SOFT, false); t.setTag(id); c.addView(t, lp(-1, -2, 0, 0, dp(3)));
        if (!f.isEmpty()) {
            LinearLayout r = row(); r.setBaselineAligned(false); c.addView(r, lp(-1, -2, 0, 0, dp(10)));
            r.addView(miss.isEmpty() ? btn("✅ Đã có đủ", BTN, () -> toast("Mọi tệp trong thư mục đã có trên máy."))
                : btn("⬇ Tải tệp chưa có (" + miss.size() + ")", BLUE, () -> downloadAll(name, miss, false)), lp(0, -1, 1.25f, 0, 0));
            r.addView(btn("⬇ Tải tất cả (" + f.size() + ")", BTN, () -> downloadAll(name, f, true)), lp(0, -1, 1, dp(8), 0));
        }
        LinearLayout q = row(); c.addView(q, lp(-1, -2, 0, 0, dp(8)));
        if (!f.isEmpty()) q.addView(btn("Chọn tệp", BTN, () -> pick(name, f)), lp(0, -2, 1, 0, 0));
        q.addView(btn("↻ Quét lại", BTN, () -> scan(l, false)), lp(0, -2, 1, f.isEmpty() ? 0 : dp(8), 0));
        TextView x = btn("✕", BTN, () -> ask("Bỏ thư mục \"" + name + "\" khỏi danh sách? Hải đồ đã tải vẫn giữ nguyên.", "Bỏ link", () -> removeLink(id)));
        x.setContentDescription("Bỏ link " + name); q.addView(x, lp(dp(48), -2, 0, dp(8), 0));
        return c;
    }

    void downloadAll(String name, List<Item> files, boolean all) {
        List<Item> todo = new ArrayList<>(); long down = 0, need = 0; int again = 0, unknown = 0;
        for (Item f : files) { if (busy(f.id)) continue; todo.add(f); if (have(f.id)) again++; if (f.size < 0) unknown++; down += Math.max(0, f.size); need += Math.max(0, f.size) * (f.zip() ? 2 : 1); }
        if (todo.isEmpty()) { toast("Các tệp này đang tải."); return; }
        if (need + MARGIN > free()) {
            alert("Không đủ bộ nhớ: cần khoảng " + human(need + MARGIN) + ", máy còn trống " + human(free()) + ".\n\nBấm \"Chọn tệp\" để tải từng vùng cần dùng.");
            return;
        }
        ask("Tải " + todo.size() + " tệp" + (down > 0 ? " (" + human(down) + ")" : "") + (all ? "" : " chưa có") + " trong \"" + name + "\"?"
            + (again > 0 ? "\n" + again + " tệp đã có sẽ được tải lại từ đầu." : "") + (unknown > 0 ? "\n" + unknown + " tệp chưa rõ dung lượng." : "")
            + "\nMáy còn trống " + human(free()) + ". Nên dùng Wi-Fi.", "Tải", () -> { for (Item f : todo) queue(f, f.url, f.file(), f.size); started(); });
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
    void enqueue(Item it, String url, String file, long size) { queue(it, url, file, size); started(); }
    void started() { refresh(); ui.removeCallbacks(poll); ui.post(poll); }
    void queue(Item it, String url, String file, long size) {
        if (busy(it.id)) return;
        try {
            if (state("dl").length() == 0) sp.edit().putInt("bn", 0).putLong("bb", 0).apply();       // lượt tải mới
            String tmp = it.id + "_" + file.substring(file.lastIndexOf('/') + 1);
            delete(new File(dir, ".tai/" + tmp));
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url)).setTitle("Kho hải đồ").setDescription(it.name)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setDestinationInExternalFilesDir(this, null, ChartConf.SUB + "/.tai/" + tmp);
            put("dl", it.id, new JSONObject().put("dl", dm.enqueue(r)).put("name", it.name).put("file", file).put("tmp", tmp).put("size", size));
            sp.edit().putInt("bn", sp.getInt("bn", 0) + 1).putLong("bb", sp.getLong("bb", 0) + Math.max(0, size)).apply();
        } catch (Exception e) { problem("Không bắt đầu tải được \"" + it.name + "\": " + e.getMessage()); }
    }
    /** Tải hàng trăm tệp mà lỗi thì gom vào một hộp thoại, không bật từng cái. */
    void problem(String s) {
        if (isFinishing() || isDestroyed()) return;
        if (errBox == null || !errBox.isShowing()) { errs.clear(); errBox = new AlertDialog.Builder(this).setTitle("Có tệp bị lỗi").setMessage("").setPositiveButton("Đóng", null).create(); errBox.show(); }
        errs.add(s); int n = errs.size();
        errBox.setMessage(String.join("\n\n", errs.subList(0, Math.min(6, n))) + (n > 6 ? "\n\n… và " + (n - 6) + " tệp khác. Bấm \"Tải tệp chưa có\" để tải lại." : ""));
    }
    private AlertDialog errBox; private final List<String> errs = new ArrayList<>();

    private boolean wasBusy;
    void poll() {
        JSONObject all = state("dl"); long left = 0; int n = 0, wait = 0; boolean blind = false; List<String> run = new ArrayList<>();
        List<String> ids = new ArrayList<>(); for (Iterator<String> i = all.keys(); i.hasNext(); ) ids.add(i.next());
        // một câu hỏi cho mọi tệp: hỏi từng tệp mỗi giây sẽ giật khi có cả trăm tệp
        long[] q = new long[ids.size()]; for (int i = 0; i < q.length; i++) { JSONObject o = all.optJSONObject(ids.get(i)); q[i] = o == null ? -1 : o.optLong("dl"); }
        Map<Long, long[]> st = new HashMap<>();
        if (q.length > 0) try (Cursor c = dm.query(new DownloadManager.Query().setFilterById(q))) {
            while (c != null && c.moveToNext()) st.put(c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)), new long[]{c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)), c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)), c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))});
        }
        boolean changed = false;
        for (String id : ids) {
            JSONObject o = all.optJSONObject(id); if (o == null) { put("dl", id, null); continue; }
            String name = o.optString("name"); n++;
            if (unpacking.contains(id)) { run.add("• " + name + ": đang đưa vào kho…"); continue; }
            long[] x = st.get(o.optLong("dl"));
            if (x != null && x[0] == DownloadManager.STATUS_SUCCESSFUL) { finishFile(id, o); run.add("• " + name + ": đang đưa vào kho…"); continue; }
            if (x == null || x[0] == DownloadManager.STATUS_FAILED) {
                put("dl", id, null); n--; changed = true;
                if (x != null) { dm.remove(o.optLong("dl")); problem("Tải \"" + name + "\" bị lỗi: " + reason((int) x[1])); }
                continue;
            }
            long g = Math.max(0, x[2]), t = x[3] > 0 ? x[3] : o.optLong("size", -1);
            if (t > 0) left += Math.max(0, t - g); else blind = true;
            if (x[0] == DownloadManager.STATUS_PENDING) { wait++; continue; }
            run.add("• " + name + ": " + human(g) + (t > 0 ? " / " + human(t) : "") + (x[0] == DownloadManager.STATUS_PAUSED ? " (chờ mạng)" : ""));
        }
        if (changed) refresh();
        int bn = Math.max(n, sp.getInt("bn", 0)); long bb = sp.getLong("bb", 0);
        progBox.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
        prog.setIndeterminate(bb <= 0 || blind); if (bb > 0 && !blind) prog.setProgress((int) Math.max(0, Math.min(1000, (bb - left) * 1000 / bb)));
        StringBuilder s = new StringBuilder();
        if (bn > 1) s.append("Xong ").append(bn - n).append("/").append(bn).append(" tệp").append(left > 0 ? ", còn " + human(left) : "").append('\n');
        for (int i = 0; i < Math.min(5, run.size()); i++) s.append(run.get(i)).append('\n');
        if (run.size() > 5) s.append("• và ").append(run.size() - 5).append(" tệp khác đang tải\n");
        if (wait > 0) s.append("• ").append(wait).append(" tệp chờ tới lượt");
        progText.setText(s.toString().trim());
        if (n > 0) { ui.removeCallbacks(poll); ui.postDelayed(poll, 1000); }
        else if (wasBusy && ChartConf.isDirty(base) && !isFinishing() && (errBox == null || !errBox.isShowing())) ask("Đã tải xong. Hải đồ mới chỉ hiện sau khi khởi động lại OpenCPN.\n\nLúc mở lại, OpenCPN báo cần cập nhật cơ sở dữ liệu hải đồ: bấm OK và chờ quét xong. Nếu đang dẫn đường thì nên làm khi tàu đã ổn định.", "Khởi động lại ngay", this::restart);
        wasBusy = n > 0;
    }
    static String reason(int r) {
        if (r == 401 || r == 403 || r == 404) return "không tìm thấy tệp hoặc tệp chưa được chia sẻ (" + r + ").";
        if (r == DownloadManager.ERROR_INSUFFICIENT_SPACE) return "máy hết bộ nhớ.";
        return "mã " + r + ". Kiểm tra mạng rồi tải lại.";
    }

    void finishFile(String id, JSONObject o) {
        if (!unpacking.add(id)) return;
        File tmp = new File(dir, ".tai/" + o.optString("tmp")); String file = o.optString("file");
        unpacker.execute(() -> {
            String err = null, out = file;
            try {
                sniff(tmp, file);
                if (file.toLowerCase(Locale.ROOT).endsWith(".zip")) {
                    out = file.substring(0, file.length() - 4);
                    File part = new File(dir, ".tai/" + id + "_x"), dst = new File(dir, ChartConf.ascii(out));
                    delete(part);
                    if (unzip(tmp, part) == 0) throw new IOException("tệp zip không có hải đồ (.kap, .mbtiles, ENC, CM93)");
                    for (File f : ChartConf.at(dir, out)) delete(f); dst.getParentFile().mkdirs(); if (!part.renameTo(dst)) throw new IOException("không ghi được vào kho");
                    ChartConf.arrange(dir, dst); dst.delete();
                } else { for (File f : ChartConf.at(dir, out)) delete(f); File dst = new File(dir, ChartConf.local(out)); dst.getParentFile().mkdirs(); if (!tmp.renameTo(dst)) throw new IOException("không ghi được vào kho"); }
            } catch (Exception e) { err = e.getMessage(); delete(new File(dir, ".tai/" + id + "_x")); }
            delete(tmp);
            String fe = err, fo = out;
            ui.post(() -> {
                unpacking.remove(id); put("dl", id, null);
                if (fe == null) { put("done", id, fo); ChartConf.markDirty(base); }
                if (isDestroyed()) return;
                if (fe != null) problem("Không đưa được \"" + o.optString("name") + "\" vào kho: " + fe);
                started();
            });
        });
    }
    /** Từng tệp một: giải nén song song nhiều tệp zip làm máy đơ. */
    private static final ExecutorService unpacker = Executors.newSingleThreadExecutor();
    /** Drive trả về trang web thay cho tệp khi tệp chưa chia sẻ hoặc bị tải quá nhiều; không để trang đó lọt vào kho. */
    static void sniff(File f, String name) throws IOException {
        byte[] b = new byte[64]; int n; try (InputStream in = new FileInputStream(f)) { n = in.read(b); }
        String h = new String(b, 0, Math.max(0, n), StandardCharsets.ISO_8859_1).trim().toLowerCase(Locale.ROOT);
        if (h.startsWith("<!doctype") || h.startsWith("<html")) throw new IOException("Google Drive chưa cho tải (tệp chưa chia sẻ, hoặc bị giới hạn vì tải nhiều). Thử lại sau vài giờ.");
        if (name.toLowerCase(Locale.ROOT).endsWith(".mbtiles") && !h.startsWith("sqlite format 3")) throw new IOException("tệp .mbtiles hỏng hoặc tải thiếu");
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
