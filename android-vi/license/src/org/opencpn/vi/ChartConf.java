package org.opencpn.vi;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Báo cho OpenCPN biết có hải đồ mới. Chỉ được gọi khi OpenCPN KHÔNG chạy (đang chạy thì nó ghi đè tệp cấu hình).
 *
 * OpenCPN 5.14 không tự dò thư mục lúc mở: nó đọc thẳng chartlist.dat. Muốn nhận hải đồ mới phải
 * (1) có dòng ChartDirN trong [ChartDirectories] và (2) xóa chartlist.dat để nó quét lại từ đầu.
 */
final class ChartConf {
    static final String SUB = "Charts/KhoHaiDo", DIRTY = "Charts/.kho_dirty";

    private ChartConf() {}

    static File storeDir(File base) { File d = new File(base, SUB); d.mkdirs(); return d; }
    static void markDirty(File base) { try { storeDir(base); new File(base, DIRTY).createNewFile(); } catch (IOException ignored) {} }
    static boolean isDirty(File base) { return new File(base, DIRTY).exists(); }

    /** @return true nếu đã xử lý xong (OpenCPN sẽ quét lại hải đồ ở lần mở này). */
    static boolean apply(File base) throws IOException {
        File conf = new File(base, "opencpn.conf");
        if (!isDirty(base) || !conf.exists()) return false;     // chưa có cấu hình: chờ OpenCPN tạo ở lần chạy đầu
        List<String> in = Files.readAllLines(conf.toPath(), StandardCharsets.UTF_8);
        List<String> out = addDir(in, storeDir(base).getAbsolutePath());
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
