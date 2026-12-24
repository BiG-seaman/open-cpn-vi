package org.opencpn.vi;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/**
 * Báo cho OpenCPN biết có hải đồ mới. Chỉ được gọi khi OpenCPN KHÔNG chạy (đang chạy thì nó ghi đè tệp cấu hình).
 *
 * OpenCPN 5.14 không tự dò thư mục lúc mở: nó đọc thẳng chartlist.dat. Muốn nhận hải đồ mới phải
 * (1) có dòng ChartDirN trong [ChartDirectories] và (2) xóa chartlist.dat để nó quét lại từ đầu.
 */
final class ChartConf {
    static final String SUB = "Charts/KhoHaiDo", DIRTY = "Charts/.kho_dirty", V2 = "Charts/.kho_v2", SHOW = "basemap/";

    private ChartConf() {}

    static File storeDir(File base) { File d = new File(base, SUB); d.mkdirs(); return d; }
    static void markDirty(File base) { try { storeDir(base); new File(base, DIRTY).createNewFile(); } catch (IOException ignored) {} }
    static boolean isDirty(File base) { return new File(base, DIRTY).exists(); }

    /**
     * Chỗ đặt tệp trong kho để OpenCPN hiện được nó:
     * (1) .mbtiles phải nằm dưới thư mục có chữ "basemap", nếu không OpenCPN tự ẩn khi kho còn loại hải đồ khác;
     * (2) tên tệp phải khác nhau trong toàn kho, vì OpenCPN bỏ tệp trùng tên dù khác thư mục (00_Overview_Z4-10.mbtiles…);
     * (3) đường dẫn không dấu, vì bản Android không chắc đọc được đường dẫn có dấu.
     */
    static String local(String rel) {
        String p = ascii(rel); if (p.startsWith(SHOW)) p = p.substring(SHOW.length());
        String low = p.toLowerCase(Locale.ROOT); boolean mb = low.endsWith(".mbtiles");
        int cut = p.lastIndexOf('/');
        if (cut > 0 && mb) {
            String pre = p.substring(0, cut).replace("/", " - ") + " - ", name = p.substring(cut + 1);
            if (pre.length() > 120) pre = Integer.toHexString(pre.hashCode()) + " - ";
            if (!name.startsWith(pre)) p = p.substring(0, cut + 1) + pre + name;
        }
        return mb ? SHOW + p : p;
    }
    static String ascii(String s) {
        StringBuilder o = new StringBuilder();
        for (char c : Normalizer.normalize(s, Normalizer.Form.NFD).toCharArray()) {
            if (c == 'đ') o.append('d'); else if (c == 'Đ') o.append('D');
            else if (c < 128) o.append(c);
            else if (Character.getType(c) != Character.NON_SPACING_MARK) o.append('u').append(Integer.toHexString(c));
        }
        return o.toString();
    }
    /** Tệp đã tải, dù do bản cũ (đặt đúng tên gốc) hay bản này đặt. */
    static List<File> at(File store, String rel) {
        List<File> l = new ArrayList<>();
        for (String p : new LinkedHashSet<>(Arrays.asList(local(rel), SHOW + ascii(rel), ascii(rel), rel))) { File f = new File(store, p); if (f.exists()) l.add(f); }
        return l;
    }
    /** Chuyển mọi tệp trong thư mục con về đúng chỗ (đổi tên, không chép lại). */
    static void arrange(File store, File from) {
        File[] k = from.listFiles(); if (k == null) return;
        String root = store.getPath() + "/";
        for (File f : k) {
            if (f.getName().startsWith(".")) continue;
            if (f.isDirectory()) { arrange(store, f); f.delete(); continue; }     // delete() chỉ xóa được thư mục đã rỗng
            String rel = f.getPath().substring(root.length()), to = local(rel);
            if (to.equals(rel)) continue;
            File t = new File(store, to); t.getParentFile().mkdirs();
            if (!t.exists()) f.renameTo(t);
        }
    }

    /** @return true nếu đã xử lý xong (OpenCPN sẽ quét lại hải đồ ở lần mở này). */
    static boolean apply(File base) throws IOException {
        File v2 = new File(base, V2);
        if (!v2.exists()) {                                     // hải đồ tải bằng bản 1.7.1 trở về trước
            File d = storeDir(base); String[] had = d.list((x, n) -> !n.startsWith("."));
            if (had != null && had.length > 0) { arrange(d, d); markDirty(base); }
            v2.createNewFile();
        }
        File conf = new File(base, "opencpn.conf");
        if (!isDirty(base) || !conf.exists()) return false;     // chưa có cấu hình: chờ OpenCPN tạo ở lần chạy đầu
        List<String> in = Files.readAllLines(conf.toPath(), StandardCharsets.UTF_8);
        List<String> out = zoom(addDir(in, storeDir(base).getAbsolutePath()));
        if (!out.equals(in)) {
            File tmp = new File(base, "opencpn.conf.tmp");
            Files.write(tmp.toPath(), out, StandardCharsets.UTF_8);
            Files.move(tmp.toPath(), conf.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        Files.deleteIfExists(new File(base, "chartlist.dat").toPath());
        Files.deleteIfExists(new File(base, "CHRTLIST.DAT").toPath());
        Files.deleteIfExists(new File(base, DIRTY).toPath());
        return true;
    }

    /** Mặc định OpenCPN thôi vẽ .mbtiles khi phóng quá 4 lần tỷ lệ gốc: chỉ có tệp tổng quát thì phóng vào sẽ trống. Nâng lên 16. */
    static List<String> zoom(List<String> in) {
        List<String> l = new ArrayList<>(in); int sec = -1;
        for (int i = 0; i < l.size(); i++) {
            String s = l.get(i).trim();
            if (s.startsWith("[")) { if (sec >= 0) break; if (s.equalsIgnoreCase("[Settings]")) sec = i; }
            else if (sec >= 0 && s.startsWith("TileBasemapZoomFactor=")) return l;           // người dùng đã tự đặt
        }
        if (sec < 0) { l.add("[Settings]"); sec = l.size() - 1; }
        l.add(sec + 1, "TileBasemapZoomFactor=16");
        return l;
    }

    /** Thêm thư mục vào [ChartDirectories]; giữ nguyên mọi dòng khác. */
    static List<String> addDir(List<String> in, String dir) {
        List<String> l = new ArrayList<>(in);
        int sec = -1, at = -1, max = 0;
        for (int i = 0; i < l.size(); i++) {
            String s = l.get(i).trim();
            if (s.startsWith("[")) {
                if (sec >= 0) break;
                if (s.equalsIgnoreCase("[ChartDirectories]")) { sec = i; at = i + 1; }
            } else if (sec >= 0 && !s.isEmpty()) {
                at = i + 1;
                int eq = s.indexOf('=');
                if (eq < 0) continue;
                String v = s.substring(eq + 1);
                int caret = v.indexOf('^');
                if ((caret >= 0 ? v.substring(0, caret) : v).equals(dir)) return l;     // đã có
                if (s.startsWith("ChartDir")) try { max = Math.max(max, Integer.parseInt(s.substring(8, eq).trim())); } catch (NumberFormatException ignored) {}
            }
        }
        if (sec < 0) { l.add("[ChartDirectories]"); at = l.size(); }
        l.add(at, "ChartDir" + (max + 1) + "=" + dir + "^");
        return l;
    }
}
