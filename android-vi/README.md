# Bản Android tiếng Việt (vá tài nguyên APK)

Các tệp ở đây được chèn vào APK OpenCPN 5.14.2 chính thức bằng apktool:

- `res/values-vi/strings.xml`: menu Android, GRIB, quản lý tệp, cài hải đồ (tiếng Việt; cũng được ghi đè vào `values/` để luôn hiện tiếng Việt)
- `res/xml/preferences_display_basic.xml`: màn hình "Cài đặt OpenCPN" thiết kế lại cho điện thoại, có mục **Kiểu thiết bị** (Điện thoại gọn / chữ lớn / Máy tính bảng / Máy tính bảng lớn)
- `assets/files/locale/vi_VN/LC_MESSAGES/*.mo`: biên dịch từ `po/opencpn_vi_VN.po` và `plugins/*/po/vi_VN.po`

Đóng gói: `apktool d -s` → chép tệp → `apktool b` → `zipalign -p 4` → `apksigner sign`.

## Khóa bản quyền (giống Hải đồ VN)

`license/src/org/opencpn/vi/LicenseActivity.java` là màn hình khởi động (LAUNCHER), dùng máy chủ `haido-license`:
- `/trial` (plat `opencpn`): dùng thử 7 ngày theo ID máy `AXXX-XXXX-XXXX`
- `/redeem`: mã `HD-XXXX-XXXX-XX`; `/pay?id=…&app=opencpn`: thanh toán QR 365 ngày
- Giấy phép ký ECDSA P-256, kiểm tra offline bằng khóa công khai từ `/pub`

Biên dịch: `javac --release 11 -cp android.jar` → `d8 --min-api 24` → `classes4.dex`; trong AndroidManifest chuyển intent-filter MAIN/LAUNCHER và SEND từ `org.opencpn.MyQtActivity` sang `org.opencpn.vi.LicenseActivity`.

## Kho hải đồ

`ChartStoreActivity.java` (biểu tượng riêng "Kho hải đồ" trên màn hình chính): dán link Google Drive/Dropbox/link trực tiếp → tải bằng DownloadManager (chạy nền, tự nối lại khi rớt mạng) vào `Android/data/org.opencpn.opencpn/files/Charts/KhoHaiDo`. Tệp .zip được tự giải nén. Lần mở OpenCPN kế tiếp, `LicenseActivity` tự thêm thư mục này vào `[ChartDirectories]` trong `opencpn.conf`.
