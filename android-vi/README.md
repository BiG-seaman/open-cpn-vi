# Bản Android tiếng Việt (vá tài nguyên APK)

Các tệp ở đây được chèn vào APK OpenCPN 5.14.2 chính thức bằng apktool:

- `res/values-vi/strings.xml`: menu Android, GRIB, quản lý tệp, cài hải đồ (tiếng Việt; cũng được ghi đè vào `values/` để luôn hiện tiếng Việt)
- `res/xml/preferences_display_basic.xml`: màn hình "Cài đặt OpenCPN" thiết kế lại cho điện thoại, có mục **Kiểu thiết bị** (Điện thoại gọn / chữ lớn / Máy tính bảng / Máy tính bảng lớn)
- `assets/files/locale/vi_VN/LC_MESSAGES/*.mo`: biên dịch từ `po/opencpn_vi_VN.po` và `plugins/*/po/vi_VN.po`

Đóng gói: `apktool d -s` → chép tệp → `apktool b` → `zipalign -p 4` → `apksigner sign`.
