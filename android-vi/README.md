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

## Bản 1.7 (24/12/2026)

- **Link thư mục tổng**: `DriveFolder` đọc trang danh sách công khai của Google Drive (đệ quy thư mục con), `ChartStoreActivity` tải tệp chưa có / tất cả / chọn tệp; mỗi link một thư mục riêng trong kho; trang lỗi của Drive không lọt vào kho.
- **Màn hình đen khi quay lại**: `libgorp.so` 5.14.2 không còn vẽ lại lúc onResume. Các màn hình phụ dùng kiểu `ViOver*` (`windowIsTranslucent`, nền đặc) nên hải đồ phía sau không bị hủy bề mặt; quay về từ ứng dụng khác thì `Bridge.repaint` ra lệnh vẽ lại.
- **ROT nhảy khi máy để yên**: `RotFilter` học độ trôi con quay lúc đứng yên, lọc chậm, vùng chết 4 °/phút.

AndroidManifest: `ViOverDark` cho ChartStoreActivity và LicenseInfoActivity; `ViOver` cho OCPNSettingsActivity, FileChooser, FileChooserActivity, hai màn hình tùy chọn GRIB, FileManagerActivity; `ViOverHolo` cho OCPNGRIBActivity.

```xml
<activity android:name="org.opencpn.vi.LicenseInfoActivity" android:exported="false" android:label="@string/app_name" android:theme="@style/ViOverDark" android:configChanges="orientation|screenSize|screenLayout|keyboardHidden|smallestScreenSize"/>
<style name="ViOver" parent="@style/MyThemeNew"><item name="android:windowIsTranslucent">true</item><item name="android:windowBackground">?android:colorBackground</item></style>
<style name="ViOverDark" parent="@android:style/Theme.Material.NoActionBar"><item name="android:windowIsTranslucent">true</item><item name="android:windowBackground">@color/vi_navy</item></style> <!-- vi_navy = #0B2233 -->
<style name="ViOverHolo" parent="@android:style/Theme.Holo"><item name="android:windowIsTranslucent">true</item><item name="android:windowBackground">@android:color/black</item></style>
```

### 1.7.1

- `RotFilter`: bản 1.7 có thể học nhầm vài giây đầu của cú quay (12–20 °/phút) thành độ trôi con quay nên ROT hiện sai tới 7 °/phút. Nay phát hiện quay (hướng đổi > 1,2° trong 15 giây hoặc trung bình ≥ 12 °/phút) thì trả lại độ trôi của 15 giây trước; đã học ổn định thì chỉ bám chậm (30 giây).

### 1.7.2 – hải đồ đã tải mà không hiện

- OpenCPN 5.14 tự ẩn `.mbtiles` khi kho còn loại hải đồ khác, trừ tệp nằm dưới thư mục có chữ `basemap` (`ChartDB::OpenChartUsingCache`, `glChartCanvas::RenderSingleMBTileOverlay`). Kho nay đặt `.mbtiles` vào `Charts/KhoHaiDo/basemap/`.
- `SearchDirAndAddCharts` bỏ tệp trùng tên dù khác thư mục: tên tệp được thêm tên thư mục phía trước.
- Đường dẫn trong kho không dấu.
- `TileBasemapZoomFactor=16` (mặc định 4) để phóng vào không bị trống khi chỉ có tệp tổng quát.
- Tệp tải bằng bản cũ được đổi chỗ ở lần mở đầu tiên (`ChartConf.arrange`), không phải tải lại.
