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

Biên dịch: `javac --release 11 -parameters -cp android.jar` → `d8 --min-api 29` → `classes4.dex`; trong AndroidManifest chuyển intent-filter MAIN/LAUNCHER và SEND từ `org.opencpn.MyQtActivity` sang `org.opencpn.vi.LicenseActivity`.


## Tối ưu đồ họa

Lần mở đầu tiên sau khi đã có `opencpn.conf`, `LicenseActivity` đặt một lần: OpenGL=1, UseAcceleratedPanning=1, GPUTextureCompression(+Caching)=1, GPUTextureMemSize=256, ShowChartOutlines=0, PolygonSmoothing=0, SmoothPanZoom=0. Manifest bật `largeHeap`.

## Hoa la bàn và Kho hải đồ (giống Hải đồ VN)

- `ViInit` (ContentProvider) gắn lớp phủ `NavOverlay` lên `MyQtActivity`; lớp phủ tự ẩn khi đang mở Cài đặt.
- `CompassView` vẽ hoa la bàn; `PhoneNav` lấy hướng, tốc độ quay từ cảm biến và SOG/COG từ GPS của máy (không đọc dữ liệu NMEA/AIS của OpenCPN).
- `ChartStoreActivity` (tiến trình `:kho`): tải theo danh mục `kho.json` ở nhánh `hai-do-nen` hoặc từ link người dùng dán.
- `ChartConf`: khi OpenCPN chưa chạy, thêm thư mục kho vào `[ChartDirectories]` và xóa `chartlist.dat` để OpenCPN quét lại.

AndroidManifest cần thêm:

```xml
<activity android:name="org.opencpn.vi.ChartStoreActivity" android:exported="false" android:process=":kho" android:taskAffinity="org.opencpn.vi.kho" android:label="@string/vi_store_label" android:theme="@android:style/Theme.Material.NoActionBar" android:configChanges="keyboardHidden|orientation|screenLayout|screenSize|smallestScreenSize"/>
<provider android:name="org.opencpn.vi.ViInit" android:authorities="org.opencpn.opencpn.vi" android:exported="false"/>
```

`tests/ViTest.java`: kiểm thử Robolectric (cần lớp giả `MyQtActivity`, `AppController`, `QtLayout`).

## Bản 1.6: rà soát giao diện (12/2026)

- `AppMenu`: menu ⋮ dạng lưới 4 nhóm thay cho danh sách chữ; `Bridge` gom mọi lời gọi vào mã gốc OpenCPN.
- Cột nút trên hải đồ: La bàn, Kho (đổi chữ khi đang tải hoặc có hải đồ mới), MOB (giữ 1 giây).
- "Cài đặt nhanh" bỏ các mục không có tác dụng trong 5.14 (hướng, lưới, ghép hải đồ, nhìn trước, khung viền, đơn vị độ sâu, số độ sâu, nhãn phao, đèn): các giá trị này nay thuộc từng khung hải đồ. `prefs_navmode` và `prefs_displaycategory` phải còn trong XML vì mã gốc tìm chúng.
- Bản quyền: mốc chống lùi đồng hồ lấy theo giờ máy chủ; ô nhập mã đọc được; mở lại được từ menu.
- Tắt gửi thống kê / báo lỗi Firebase về dự án của tác giả gốc, bỏ quyền mã quảng cáo.
- `tools/`: `patch_res.py` (tài nguyên, manifest), `patch_smali.py` (21 câu thông báo cứng trong classes.dex), `icons.py` (bộ biểu tượng).
