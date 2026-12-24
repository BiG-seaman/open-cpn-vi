package org.opencpn.vi;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Đọc danh sách hải đồ trong một thư mục Google Drive chia sẻ công khai, kể cả thư mục con. Không cần đăng nhập hay khóa API. */
final class DriveFolder {
    static final int MAX_DEPTH = 6, MAX_FOLDERS = 300;
    private static final Pattern ENTRY = Pattern.compile("<div class=\"flip-entry\" id=\"entry-([-\\w]+)\".*?<a href=\"([^\"]+)\".*?<div class=\"flip-entry-title\">([^<]*)</div>", Pattern.DOTALL),
        TITLE = Pattern.compile("<title>([^<]*)</title>"), KEY = Pattern.compile("[?&]resourcekey=([-\\w]+)");

    interface Net { String get(String url) throws IOException; }
    interface Progress { void at(int folders, int files); }

    static final class F { String id, name, path, url; }
    static final class Result { String title = ""; final List<F> files = new ArrayList<>(); int skipped, unreadable, folders; }

    /** Mã thư mục trong link, null nếu không phải link thư mục Drive. */
    static String id(String url) {
        if (!url.contains("drive.google.com")) return null;
        Matcher m = Pattern.compile("(?:/folders/|embeddedfolderview\\?(?:[^#]*&)?id=)([-\\w]{10,})").matcher(url);
        return m.find() ? m.group(1) : null;
    }
    static String key(String url) { Matcher m = KEY.matcher(url.replace("&amp;", "&")); return m.find() ? m.group(1) : null; }
    static String listUrl(String id, String key) { return "https://drive.google.com/embeddedfolderview?id=" + id + (key == null ? "" : "&resourcekey=" + key) + "&hl=vi"; }
    static String fileUrl(String id, String key) { return "https://drive.usercontent.google.com/download?id=" + id + (key == null ? "" : "&resourcekey=" + key) + "&export=download&confirm=t"; }

    /** Loại tệp OpenCPN mở được (hoặc .zip chứa chúng). */
    static boolean chart(String name) { return name.toLowerCase(Locale.ROOT).matches(".*\\.(mbtiles|kap|zip|\\d{3})"); }

    static Result scan(String url, Net net, Progress p) throws IOException {
        Result r = new Result();
        walk(id(url), key(url), "", 0, r, new HashSet<>(), new HashSet<>(), net, p);
        return r;
    }

    private static void walk(String id, String key, String dir, int depth, Result r, Set<String> seen, Set<String> paths, Net net, Progress p) throws IOException {
        if (!seen.add(id) || r.folders >= MAX_FOLDERS) return;
        String h;
        try { h = net.get(listUrl(id, key)); if (!h.contains("flip-entries")) throw new FileNotFoundException(); }
        catch (FileNotFoundException e) { if (depth == 0) throw e; r.unreadable++; return; }
        r.folders++;
        if (depth == 0) { Matcher t = TITLE.matcher(h); if (t.find()) r.title = text(t.group(1)); }
        List<String[]> sub = new ArrayList<>();
        for (Matcher m = ENTRY.matcher(h); m.find(); ) {
            String href = m.group(2).replace("&amp;", "&"), name = text(m.group(3)), k = key(href);
            Matcher real = Pattern.compile("/(?:d|folders)/([-\\w]{10,})").matcher(href);         // lối tắt: lấy mã của tệp đích
            String fid = real.find() ? real.group(1) : m.group(1);
            if (href.contains("/folders/")) { sub.add(new String[]{fid, k, name}); continue; }
            if (!chart(name)) { r.skipped++; continue; }
            F f = new F(); f.id = fid; f.name = name; f.url = fileUrl(fid, k); f.path = unique(paths, dir + ChartStoreActivity.safe(name)); r.files.add(f);
        }
        if (p != null) p.at(r.folders, r.files.size());
        if (depth < MAX_DEPTH) for (String[] s : sub) walk(s[0], s[1], dir + ChartStoreActivity.safe(s[2]) + "/", depth + 1, r, seen, paths, net, p);
    }
    /** Drive cho phép hai tệp trùng tên trong một thư mục; bộ nhớ máy thì không. */
    private static String unique(Set<String> used, String path) {
        int dot = path.lastIndexOf('.'); String a = path.substring(0, dot), b = path.substring(dot), out = path;
        for (int i = 2; !used.add(out.toLowerCase(Locale.ROOT).replaceAll("\\.zip$", "")); i++) out = a + " (" + i + ")" + b;
        return out;
    }
    private static String text(String s) {
        Matcher m = Pattern.compile("&#(\\d{1,6});").matcher(s); StringBuffer o = new StringBuffer();
        while (m.find()) m.appendReplacement(o, Matcher.quoteReplacement(new String(Character.toChars(Integer.parseInt(m.group(1))))));
        return m.appendTail(o).toString().replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&amp;", "&").trim();
    }
    private DriveFolder() {}
}
