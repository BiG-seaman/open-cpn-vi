import re,sys
B='/home/claude/smali/d2/smali/org/opencpn/'
# (tệp, chuỗi gốc, chuỗi Việt, lời gọi phải theo ngay sau) – chỉ sửa chỗ chắc chắn là chữ hiện ra màn hình
P=[('AppController.smali','Press back again to close OpenCPN','Bấm Quay lại lần nữa để thoát OpenCPN','Toast;->makeText'),
('GPSServer.smali','GPS is settings','GPS đang tắt','setTitle'),('GPSServer.smali','GPS is not enabled. Do you want to go to settings menu?','Vị trí (GPS) trên máy đang tắt. Mở cài đặt để bật?','setMessage'),
('GPSServer.smali','Settings','Mở cài đặt','setPositiveButton'),('GPSServer.smali','Cancel','Hủy','setNegativeButton'),
('GPSServer.smali','GPS notification channel','Định vị GPS','NotificationChannel;-><init>'),
('HostEnvironment$16.smali','Yes','Có','setPositiveButton'),('HostEnvironment$16.smali','No','Không','setNegativeButton'),
('MyQtActivity$3.smali','Yes','Có','setPositiveButton'),('MyQtActivity$3.smali','No','Không','setNegativeButton'),
('HostEnvironment.smali','Cancel','Hủy','setPositiveButton'),
('StorageLocationDialog.smali','Where should the file be imported from?','Lấy tệp từ đâu?','setText'),('StorageLocationDialog.smali','Choose files shared by Android apps','Chọn tệp do ứng dụng khác chia sẻ','setText'),
('StorageLocationDialog.smali','Where should the file be saved?','Lưu tệp vào đâu?','setText'),('StorageLocationDialog.smali','Accessible to other Android apps','Ứng dụng khác cũng mở được','setText'),
('StorageLocationDialog.smali','Cancel','Hủy','setNegativeButton'),('StorageLocationDialog.smali','Continue','Tiếp tục','setPositiveButton'),
('OCPNGRIBDownloadPrefActivity.smali','Downloading GRIB','Đang tải GRIB','setTitle'),('OCPNGRIBDownloadPrefActivity.smali','Cancel','Hủy','setNegativeButton'),('OCPNGRIBDownloadPrefActivity.smali','Cancelling...','Đang hủy…','setText'),
('DownloadFileSingleActivity$DownloadSingleFileAsync.smali','Accessing Server','Đang kết nối máy chủ','setMessage')]
u=lambda s:''.join(c if ord(c)<128 else '\\u%04x'%ord(c) for c in s)
for f,a,b,call in P:
    L=open(B+f,encoding='utf8').read().split('\n'); n=0
    for i,l in enumerate(L):
        if re.match(r'\s*const-string(/jumbo)? [vp]\d+, "%s"$'%re.escape(a),l):
            nxt=' '.join([x for x in L[i+1:i+14] if 'invoke' in x][:2])
            if call in nxt: L[i]=l.replace('"%s"'%a,'"%s"'%u(b)); n+=1
    if n!=(3 if a=='Cancelling...' else 1): sys.exit(f'{f}: "{a}" khớp {n} chỗ')
    open(B+f,'w',encoding='utf8').write('\n'.join(L))
print(len(P),'chuỗi')
