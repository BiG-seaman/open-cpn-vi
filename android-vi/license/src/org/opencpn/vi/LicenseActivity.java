package org.opencpn.vi;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.util.Base64;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.AlgorithmParameters;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPublicKeySpec;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Màn hình bản quyền cho OpenCPN tiếng Việt – dùng chung máy chủ haido-license với Hải đồ VN.
 * Giấy phép = base32( ver | loại | hết hạn (phút từ 2025-01-01) | chữ ký ECDSA P-256 ), ký trên "HDVN|" + ID máy.
 */
public class LicenseActivity extends Activity {
    static final String SERVER = "https://haido-license.cong0586568569.workers.dev";
    static final String PLAT = "opencpn";
    static final String VER = "5.14.2";
    static final String PUB_X = "JHFE7eoHin_Bs2NC9g8Cff7vLRmfD3Kp8GwZWT1KqAs";
    static final String PUB_Y = "f6HYQldnPEGZiTlbKD3XzrPPLIv-uyRnw-ahC28hDOY";
    static final String PHONE = "0586568569";
    static final long EPOCH = 1735689600000L; // 2025-01-01 UTC
    static final String B32 = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
    static final String MAIN = "org.opencpn.MyQtActivity";

    static final int NAVY = 0xFF0B2A4A, TEAL = 0xFF0E7C86, RED = 0xFFC0392B, GREEN = 0xFF1E8449;

    SharedPreferences sp;
    String id;
    final Handler ui = new Handler(Looper.getMainLooper());
    TextView status;
    EditText keyBox;
    ProgressBar spin;
    boolean info;

    // ---------- vòng đời ----------
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = getSharedPreferences("ocpn_vi_license", MODE_PRIVATE);
        id = machineId(this);
        Lic l = current();
        info = getIntent().getBooleanExtra("info", false);
        if (info && l != null) { showInfo(l); return; }      // mở từ menu: xem hạn, gia hạn
        if (l != null) {               // còn hạn: làm mới giấy phép ngầm
            refreshInBackground();
            if (l.type == 1) { showTrial(l); return; }   // đang dùng thử: hiện mục mua bản quyền
            launchMain();
            return;
        }
        showChecking();
        new Thread(() -> {
            Res r = callTrial();
            ui.post(() -> {
                if (r.lic != null && r.lic.valid()) { save(r.code, r.time); launchMain(); }
                else showLock(r);
            });
        }).start();
    }

    @Override
    protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); }

    /** Còn bản quyền hoặc còn hạn dùng thử (Kho hải đồ hỏi). */
    static boolean hasValidLicense(Context c) {
        SharedPreferences p = c.getSharedPreferences("ocpn_vi_license", MODE_PRIVATE);
        Lic l = verify(p.getString("code", null), machineId(c));
        return l != null && l.valid() && System.currentTimeMillis() + 86400000L >= p.getLong("seen", 0);
    }

    /**
     * Tối ưu đồ họa một lần: bật OpenGL, tăng tốc kéo dịch, nén + bộ đệm texture, tắt viền hải đồ.
     * Chỉ áp dụng khi OpenCPN chưa chạy và đã có opencpn.conf; sau đó người dùng vẫn tự đổi được trong Cài đặt.
     */
    void applyPerformanceDefaults() {
        final String FLAG = "perf_v1";
        if (sp.getBoolean(FLAG, false)) return;
        try {
            java.io.File conf = new java.io.File(getExternalFilesDir(null), "opencpn.conf");
            if (!conf.exists()) return;
            String[][] kv = {
                {"OpenGL", "1"}, {"UseAcceleratedPanning", "1"},
                {"GPUTextureCompression", "1"}, {"GPUTextureCompressionCaching", "1"},
                {"GPUTextureMemSize", "256"}, {"ShowChartOutlines", "0"},
                {"PolygonSmoothing", "0"}, {"SmoothPanZoom", "0"}
            };
            java.util.List<String> lines = new java.util.ArrayList<>(java.nio.file.Files.readAllLines(conf.toPath(), StandardCharsets.UTF_8));
            int sec = -1, end = lines.size();
            for (int i = 0; i < lines.size(); i++) {
                String l = lines.get(i).trim();
                if (l.startsWith("[")) {
                    if (sec >= 0 && end == lines.size()) end = i;
                    if (l.equalsIgnoreCase("[Settings]")) { sec = i; end = lines.size(); }
                }
            }
            if (sec < 0) { lines.add("[Settings]"); sec = lines.size() - 1; end = lines.size(); }
            for (String[] p : kv) {
                boolean found = false;
                for (int i = sec + 1; i < end; i++) {
                    String l = lines.get(i);
                    int eq = l.indexOf('=');
                    if (eq > 0 && l.substring(0, eq).trim().equals(p[0])) { lines.set(i, p[0] + "=" + p[1]); found = true; break; }
                }
                if (!found) { lines.add(sec + 1, p[0] + "=" + p[1]); end++; }
            }
            java.nio.file.Files.write(conf.toPath(), lines, StandardCharsets.UTF_8);
            sp.edit().putBoolean(FLAG, true).apply();
        } catch (Exception ignored) {}
    }

    void launchMain() {
        if (info && ViInit.qtAlive()) { finish(); return; }
        if (!ViInit.qtAlive()) {                          // OpenCPN đang chạy thì tệp cấu hình thuộc về nó
            applyPerformanceDefaults();
            try { ChartConf.apply(getExternalFilesDir(null)); } catch (Exception e) { android.util.Log.e(ViInit.TAG, "chart dir", e); }
        }
        Intent src = getIntent();
        Intent i = new Intent(src);
        i.setClassName(getPackageName(), MAIN);
        if (src.getAction() == null || Intent.ACTION_MAIN.equals(src.getAction())) {
            i.setAction(Intent.ACTION_MAIN);
            i.addCategory(Intent.CATEGORY_LAUNCHER);
        }
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivity(i); } catch (Exception e) { Toast.makeText(this, "Không mở được OpenCPN: " + e, Toast.LENGTH_LONG).show(); }
        finish();
        overridePendingTransition(0, 0);
    }

    // ---------- ID máy: A + 11 ký tự base32 ----------
    static String machineId(Context c) {
        String a = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ANDROID_ID);
        if (a == null) a = "unknown";
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(("OpenCPN-VI|" + a + "|" + c.getPackageName()).getBytes(StandardCharsets.UTF_8));
            return "A" + b32(h).substring(0, 11);
        } catch (Exception e) { return "A00000000000"; }
    }
    static String fmtId(String s) { return s.substring(0, 4) + "-" + s.substring(4, 8) + "-" + s.substring(8, 12); }

    // ---------- giấy phép ----------
    static class Lic { int type; long exp; boolean valid() { return exp > System.currentTimeMillis(); } }
    static class Res { String code; Lic lic; String err; boolean ended; String upd; long first, time; }

    Lic current() {
        Lic l = verify(sp.getString("code", null), id);
        if (l == null) return null;
        long now = System.currentTimeMillis(), seen = sp.getLong("seen", 0);
        if (now + 86400000L < seen) return null;           // đồng hồ bị lùi
        if (now > seen) sp.edit().putLong("seen", now).apply();
        return l.valid() ? l : null;
    }
    /**
     * "seen" là mốc chống lùi đồng hồ. Khi vừa hỏi được máy chủ thì lấy đúng giờ máy chủ: nếu đồng hồ máy từng nhảy
     * tới tương lai rồi được chỉnh lại, mốc cũ sẽ khóa app lúc ngoài khơi không có mạng dù bản quyền còn hạn.
     */
    void save(String code, long serverTime) {
        if (code == null) return;
        sp.edit().putString("code", code).putLong("seen", serverTime > EPOCH ? serverTime : Math.max(System.currentTimeMillis(), sp.getLong("seen", 0))).apply();
    }

    static Lic verify(String code, String id) {
        try {
            if (code == null) return null;
            byte[] raw = unb32(code);
            if (raw == null || raw.length < 70 || raw[0] != 1) return null;
            byte[] p = new byte[6]; System.arraycopy(raw, 0, p, 0, 6);
            byte[] sig = new byte[64]; System.arraycopy(raw, 6, sig, 0, 64);
            byte[] tail = ("HDVN|" + id).getBytes(StandardCharsets.UTF_8);
            byte[] msg = new byte[6 + tail.length];
            System.arraycopy(p, 0, msg, 0, 6); System.arraycopy(tail, 0, msg, 6, tail.length);
            Signature s = Signature.getInstance("SHA256withECDSA");
            s.initVerify(pubKey());
            s.update(msg);
            if (!s.verify(der(sig))) return null;
            Lic l = new Lic();
            l.type = p[1];
            long mins = ((p[2] & 255L) << 24) | ((p[3] & 255L) << 16) | ((p[4] & 255L) << 8) | (p[5] & 255L);
            l.exp = EPOCH + mins * 60000L;
            return l;
        } catch (Exception e) { return null; }
    }
    static PublicKey pubKey() throws Exception {
        AlgorithmParameters ap = AlgorithmParameters.getInstance("EC");
        ap.init(new ECGenParameterSpec("secp256r1"));
        ECParameterSpec spec = ap.getParameterSpec(ECParameterSpec.class);
        BigInteger x = new BigInteger(1, Base64.decode(PUB_X, Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP));
        BigInteger y = new BigInteger(1, Base64.decode(PUB_Y, Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP));
        return KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(new ECPoint(x, y), spec));
    }
    static byte[] der(byte[] rs) {
        byte[] r = intDer(rs, 0), s = intDer(rs, 32);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(0x30); o.write(r.length + s.length); o.write(r, 0, r.length); o.write(s, 0, s.length);
        return o.toByteArray();
    }
    static byte[] intDer(byte[] rs, int off) {
        int i = off, end = off + 32;
        while (i < end - 1 && rs[i] == 0) i++;
        boolean pad = (rs[i] & 0x80) != 0;
        int len = end - i + (pad ? 1 : 0);
        byte[] out = new byte[len + 2];
        out[0] = 2; out[1] = (byte) len;
        System.arraycopy(rs, i, out, 2 + (pad ? 1 : 0), end - i);
        return out;
    }
    static String b32(byte[] bytes) {
        StringBuilder sb = new StringBuilder(); int bits = 0, val = 0;
        for (byte b : bytes) { val = (val << 8) | (b & 255); bits += 8; while (bits >= 5) { sb.append(B32.charAt((val >>> (bits - 5)) & 31)); bits -= 5; } }
        if (bits > 0) sb.append(B32.charAt((val << (5 - bits)) & 31));
        return sb.toString();
    }
    static byte[] unb32(String s) {
        ByteArrayOutputStream o = new ByteArrayOutputStream(); int bits = 0, val = 0;
        for (char ch : s.trim().toUpperCase(Locale.ROOT).toCharArray()) {
            int v = B32.indexOf(ch); if (v < 0) return null;
            val = (val << 5) | v; bits += 5;
            if (bits >= 8) { o.write((val >>> (bits - 8)) & 255); bits -= 8; }
        }
        return o.toByteArray();
    }

    // ---------- mạng ----------
    static volatile long serverTime;     // giờ máy chủ ở lần gọi gần nhất (tiêu đề Date)
    static JSONObject post(String path, JSONObject body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(SERVER + path).openConnection();
        c.setConnectTimeout(12000); c.setReadTimeout(15000);
        c.setRequestMethod("POST"); c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        try (OutputStream os = c.getOutputStream()) { os.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
        int code = c.getResponseCode();
        serverTime = c.getDate();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] buf = new byte[4096]; int n;
        if (in != null) while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
        return new JSONObject(o.toString("UTF-8"));
    }
    Res callTrial() {
        Res r = new Res();
        try {
            JSONObject j = post("/trial", new JSONObject().put("id", id).put("plat", PLAT).put("ver", VER));
            r.time = serverTime;
            if (j.has("error")) { r.err = j.getString("error"); return r; }
            r.code = j.optString("code", null);
            r.lic = verify(r.code, id);
            r.ended = j.optBoolean("ended", false);
            r.first = j.optLong("first", 0);
            JSONObject u = j.optJSONObject("upd");
            if (u != null) r.upd = u.optString("msg", null);
            if (r.lic == null) r.err = "Giấy phép từ máy chủ không hợp lệ";
        } catch (Exception e) { r.err = "Không kết nối được máy chủ bản quyền. Hãy bật mạng rồi bấm Kiểm tra lại."; }
        return r;
    }
    void refreshInBackground() {
        final Context app = getApplicationContext();
        new Thread(() -> {
            Res r = callTrial();
            if (r.code != null && r.lic != null) save(r.code, r.time);   // gồm cả trường hợp bị End: lần mở sau sẽ khoá
            if (r.upd != null) ui.post(() -> Toast.makeText(app, r.upd, Toast.LENGTH_LONG).show());
        }).start();
    }

    // ---------- giao diện ----------
    int dp(float v) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }
    GradientDrawable round(int color, int radius) { GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(dp(radius)); return g; }
    TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }
    Button button(String s, int color, View.OnClickListener l) {
        Button b = new Button(this); b.setText(s); b.setAllCaps(false); b.setTextSize(16); b.setTextColor(Color.WHITE);
        b.setBackground(round(color, 10)); b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(52)); lp.topMargin = dp(10); b.setLayoutParams(lp);
        return b;
    }
    LinearLayout page() {
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(NAVY); sv.setFillViewport(true);
        LinearLayout outer = new LinearLayout(this); outer.setGravity(Gravity.CENTER_HORIZONTAL); outer.setPadding(dp(16), dp(24), dp(16), dp(24));
        LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(Color.WHITE, 16)); card.setPadding(dp(20), dp(22), dp(20), dp(22));
        int w = Math.min(getResources().getDisplayMetrics().widthPixels - dp(32), dp(520));
        outer.addView(card, new LinearLayout.LayoutParams(w, -2));
        sv.addView(outer); setContentView(sv);
        sv.setClipToPadding(false);
        sv.setOnApplyWindowInsetsListener((v, in) -> { v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom()); return in; });
        TextView h = text("OpenCPN tiếng Việt", 24, NAVY, true); card.addView(h);
        card.addView(text("Hải đồ điện tử · Bản quyền Hải đồ VN", 14, 0xFF5D6D7E, false));
        return card;
    }
    void showChecking() {
        LinearLayout c = page();
        spin = new ProgressBar(this); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.topMargin = dp(24); lp.gravity = Gravity.CENTER_HORIZONTAL;
        c.addView(spin, lp);
        TextView t = text("Đang kiểm tra bản quyền…", 16, NAVY, false); t.setGravity(Gravity.CENTER); t.setPadding(0, dp(12), 0, 0); c.addView(t);
    }
    void showLock(Res r) {
        LinearLayout c = page();
        Lic old = verify(sp.getString("code", null), id);
        String head;
        long now = System.currentTimeMillis(), seen = sp.getLong("seen", 0);
        if (old != null && old.exp > now && now + 86400000L < seen)
            head = "Đồng hồ máy đang chậm hơn lần dùng trước (" + date(seen) + "). Hãy chỉnh đúng ngày giờ, hoặc bật mạng rồi bấm Kiểm tra lại.";
        else if (r.err != null && r.lic == null && old == null) head = r.err;
        else if (r.ended) head = "Bản dùng thử đã bị chấm dứt.";
        else if (r.lic != null && r.lic.type == 1) head = "Đã hết hạn dùng thử 7 ngày.";
        else head = "Giấy phép đã hết hạn.";
        TextView st = text(head, 16, RED, true); st.setPadding(0, dp(16), 0, dp(4)); c.addView(st);
        c.addView(text("Mua bản quyền 1 năm bằng chuyển khoản QR (tự kích hoạt), hoặc nhập mã kích hoạt người bán gửi.", 14, 0xFF34495E, false));

        purchaseBlock(c, old, r.err);
    }

    void purchaseBlock(LinearLayout c, Lic old, String err) {
        // ID máy
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setBackground(round(0xFFEAF2F8, 10));
        box.setPadding(dp(14), dp(10), dp(14), dp(10));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2); blp.topMargin = dp(16); c.addView(box, blp);
        box.addView(text("ID máy", 13, 0xFF5D6D7E, false));
        TextView idv = text(fmtId(id), 24, NAVY, true); idv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD); idv.setTextIsSelectable(true); box.addView(idv);
        TextView copy = text("Chạm để sao chép", 13, TEAL, false); box.addView(copy);
        box.setOnClickListener(v -> {
            ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("ID máy", fmtId(id)));
            Toast.makeText(this, "Đã sao chép ID máy", Toast.LENGTH_SHORT).show();
        });

        c.addView(button("Thanh toán QR – 365 ngày", GREEN, v -> {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(SERVER + "/pay?id=" + id + "&app=" + PLAT));
            try { startActivity(i); } catch (Exception e) { Toast.makeText(this, "Không mở được trình duyệt", Toast.LENGTH_LONG).show(); }
            status.setText("Sau khi chuyển khoản xong, quay lại đây và bấm \"Kiểm tra lại\".");
        }));

        keyBox = new EditText(this); keyBox.setHint("Mã kích hoạt HD-XXXX-XXXX-XX"); keyBox.setSingleLine(true);
        keyBox.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        keyBox.setTextSize(17); keyBox.setTypeface(Typeface.MONOSPACE);
        keyBox.setTextColor(NAVY); keyBox.setHintTextColor(0xFF7F8C9A);      // chủ đề app nền tối, thẻ này nền trắng
        GradientDrawable kb = round(0xFFF4F7FA, 10); kb.setStroke(dp(1.5f), 0xFF9FB3C4); keyBox.setBackground(kb);
        keyBox.setPadding(dp(14), dp(13), dp(14), dp(13));
        LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(-1, -2); klp.topMargin = dp(18); c.addView(keyBox, klp);
        c.addView(button("Kích hoạt", NAVY, v -> redeem()));
        c.addView(button("Kiểm tra lại", TEAL, v -> recheck()));

        status = text("", 14, 0xFF34495E, false); status.setPadding(0, dp(12), 0, 0); c.addView(status);
        if (err != null && old != null) status.setText(err);
        if (old != null) status.append((status.length() > 0 ? "\n" : "") + "Hạn cũ: " + new SimpleDateFormat("dd/MM/yyyy", Locale.ROOT).format(new Date(old.exp)));

        TextView ct = text("Liên hệ mua bản quyền: 0586 568 569", 14, TEAL, true); ct.setPadding(0, dp(16), 0, 0);
        ct.setOnClickListener(v -> { try { startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + PHONE))); } catch (Exception ignored) {} });
        c.addView(ct);
        }

    /** Mở từ menu ⋮ ▸ Bản quyền khi OpenCPN đang chạy: xem hạn, mua hoặc gia hạn rồi quay lại hải đồ. */
    void showInfo(Lic l) {
        trialScreen = l.type == 1;
        LinearLayout c = page();
        long left = Math.max(0, (l.exp - System.currentTimeMillis() + 86399999L) / 86400000L);
        TextView st = text((l.type == 1 ? "Đang dùng thử" : "Bản quyền còn hiệu lực") + ": còn " + left + " ngày (đến " + date(l.exp) + ")", 16, l.type == 1 ? TEAL : GREEN, true);
        st.setPadding(0, dp(16), 0, dp(4)); c.addView(st);
        c.addView(button("Quay lại hải đồ", NAVY, v -> finish()));
        TextView h = text(l.type == 1 ? "Mua bản quyền" : "Gia hạn", 18, NAVY, true); h.setPadding(0, dp(22), 0, dp(2)); c.addView(h);
        purchaseBlock(c, null, null);
        c.addView(text("Phiên bản " + version(this) + ". OpenCPN là phần mềm mã nguồn mở (GPLv2), mã nguồn bản Việt: github.com/BiG-seaman/open-cpn-vi", 12, 0xFF5D6D7E, false));
    }
    static String version(Context c) { try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; } catch (Exception e) { return VER; } }

    boolean trialScreen;
    void showTrial(Lic l) {
        trialScreen = true;
        LinearLayout c = page();
        long left = Math.max(0, (l.exp - System.currentTimeMillis() + 86399999L) / 86400000L);
        TextView st = text("Đang dùng thử – còn " + left + " ngày (đến " + date(l.exp) + ")", 16, TEAL, true);
        st.setPadding(0, dp(16), 0, dp(4)); c.addView(st);
        c.addView(button("Tiếp tục dùng thử", NAVY, v -> launchMain()));
        TextView h = text("Mua bản quyền", 18, NAVY, true); h.setPadding(0, dp(22), 0, dp(2)); c.addView(h);
        c.addView(text("Thanh toán QR để dùng 365 ngày (tự kích hoạt), hoặc nhập mã kích hoạt người bán gửi.", 14, 0xFF34495E, false));
        purchaseBlock(c, null, null);
    }

    void busy(String msg) { status.setText(msg); }
    void recheck() {
        busy("Đang kiểm tra…");
        new Thread(() -> {
            Res r = callTrial();
            ui.post(() -> {
                if (r.lic != null && r.lic.valid() && (r.lic.type == 2 || !trialScreen)) { save(r.code, r.time); Toast.makeText(this, (r.lic.type == 2 ? "Đã kích hoạt bản quyền đến " : "Dùng thử đến ") + date(r.lic.exp), Toast.LENGTH_LONG).show(); launchMain(); }
                else if (r.lic != null && r.lic.valid()) busy("Chưa nhận được thanh toán. Máy vẫn đang dùng thử đến " + date(r.lic.exp) + ".");
                else busy(r.err != null ? r.err : "Chưa có giấy phép mới cho máy này.");
            });
        }).start();
    }
    void redeem() {
        String k = keyBox.getText().toString().trim();
        if (k.isEmpty()) { busy("Hãy nhập mã kích hoạt."); return; }
        busy("Đang kích hoạt…");
        new Thread(() -> {
            String msg; Lic l = null; String code = null;
            try {
                JSONObject j = post("/redeem", new JSONObject().put("id", id).put("key", k));
                if (j.has("error")) msg = j.getString("error");
                else { code = j.optString("code", null); l = verify(code, id); msg = l == null ? "Giấy phép không hợp lệ" : null; }
            } catch (Exception e) { msg = "Không kết nối được máy chủ. Kiểm tra mạng."; }
            final String fm = msg; final Lic fl = l; final String fc = code;
            ui.post(() -> {
                if (fl != null && fl.valid()) { save(fc, serverTime); Toast.makeText(this, "Kích hoạt thành công, dùng đến " + date(fl.exp), Toast.LENGTH_LONG).show(); launchMain(); }
                else busy(fm != null ? fm : "Mã đã hết hạn.");
            });
        }).start();
    }
    static String date(long t) { return new SimpleDateFormat("dd/MM/yyyy", Locale.ROOT).format(new Date(t)); }
}
