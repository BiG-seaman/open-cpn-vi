import re
D='/home/claude/apk/dec/'; R=D+'res/'
def ed(p,*prs):
    s=open(p,encoding='utf8').read()
    for a,b in prs:
        assert a in s,(p,a[:90]); s=s.replace(a,b)
    open(p,'w',encoding='utf8').write(s)
# --- chuỗi ---
new={'vi_elsewhere_nav':'Hướng hải đồ, lưới, ghép hải đồ, nhìn trước','vi_elsewhere_enc':'Mức hiển thị, số độ sâu, nhãn phao, đèn',
'vi_elsewhere_sum':'Chỉnh tại nút ☰ ở góc dưới bên phải hải đồ','vi_track_toggle':'Bật/tắt ghi vệt nước',
'vi_loc_title':'Chọn nơi lưu','vi_loc_sub':'Lưu tệp vào đâu?','vi_loc_priv':'Thư mục của OpenCPN','vi_loc_priv_sum':'Dễ lấy ra khi nối máy tính',
'vi_loc_doc':'Tài liệu trên máy','vi_loc_doc_sum':'Ứng dụng khác cũng mở được','vi_loc_remember':'Nhớ lựa chọn này',
'vi_dir_title':'Thư mục hải đồ đang dùng','vi_dir_add':'Thêm…','vi_dir_remove':'Bỏ thư mục','vi_pick':'Chọn mục này','vi_grib_loading':'Đang tải dữ liệu GRIB…',
'vi_dev_mem':'Bộ nhớ máy','vi_dev_sd':'Thẻ nhớ','vi_rh':'Hiện độ ẩm tương đối','vi_rh_unit':'Đơn vị độ ẩm tương đối','vi_save_as':'Lưu thành'}
chg={'ocpn_action_settings_basic':'Cài đặt nhanh','ocpn_prefs_conn_summary_internal':'Dùng vị trí của điện thoại. Cần bật Vị trí trên máy.',
'ocpn_prefs_header_summary_charts':'Kho hải đồ, thư mục hải đồ, hải đồ vector','ocpn_prefs_header_summary_connections':'GPS trong máy, thiết bị USB','ocpn_prefs_header_summary_display':'Kiểu thiết bị, cỡ ký hiệu, tuyến và điểm'}
for f in ('values','values-vi'):
    p=R+f+'/strings.xml'; s=open(p,encoding='utf8').read()
    for k,v in chg.items(): s,n=re.subn(r'(<string name="%s">)[^<]*'%k,lambda m:m[1]+v,s); assert n==1,(f,k,n)
    for k,v in new.items():
        if f'name="{k}"' not in s: s=s.replace('</resources>',f'    <string name="{k}">{v}</string>\n</resources>')
    open(p,'w',encoding='utf8').write(s)
ed(R+'values/arrays.xml',('</resources>','    <string-array name="vi_elsewhere2">\n        <item>@string/vi_elsewhere_sum</item>\n        <item>@string/vi_elsewhere_sum</item>\n    </string-array>\n    <string-array name="vi_elsewhere4">\n'+'        <item>@string/vi_elsewhere_sum</item>\n'*4+'    </string-array>\n</resources>'))
# --- Cài đặt nhanh: chỉ giữ mục có tác dụng; prefs_navmode phải còn vì mã gốc tìm nó ---
open(R+'xml/preferences_display_basic.xml','w',encoding='utf8').write('''<?xml version="1.0" encoding="utf-8"?>
<PreferenceScreen xmlns:android="http://schemas.android.com/apk/res/android">
    <PreferenceCategory android:title="@string/vi_cat_device">
        <ListPreference android:key="prefs_UIScaleFactor" android:title="@string/vi_device_profile" android:summary="%s" android:dialogTitle="@string/vi_device_profile" android:entries="@array/vi_device_names" android:entryValues="@array/vi_device_values" android:defaultValue="50" />
        <org.opencpn.SeekBarPreference android:max="100" android:title="@string/ocpn_prefs_display_chartscalefactor" android:key="prefs_chartScaleFactor" android:summary="@string/ocpn_prefs_display_summary_chartscalefactor" android:defaultValue="50" />
        <CheckBoxPreference android:title="@string/ocpn_prefs_display_nosleep" android:key="prefb_noSleep" android:summary="@string/ocpn_prefs_display_summary_nosleep" android:defaultValue="true" />
    </PreferenceCategory>
    <PreferenceCategory android:title="@string/vi_cat_edit">
        <CheckBoxPreference android:title="@string/ocpn_prefs_display_lockwaypoints" android:key="prefb_lockwp" android:summary="@string/ocpn_prefs_display_summary_lockwpt" android:defaultValue="false" />
        <CheckBoxPreference android:title="@string/ocpn_prefs_display_confirmdelete" android:key="prefb_confirmdelete" android:summary="@string/ocpn_prefs_display_summary_confirmdelete" android:defaultValue="true" />
        <CheckBoxPreference android:title="@string/ocpn_prefs_display_expertmode" android:key="prefb_expertmode" android:summary="@string/ocpn_prefs_display_summary_expertmode" android:defaultValue="false" />
    </PreferenceCategory>
    <PreferenceCategory android:title="@string/vi_cat_chart">
        <ListPreference android:entries="@array/vi_elsewhere2" android:title="@string/vi_elsewhere_nav" android:key="prefs_navmode" android:summary="@string/vi_elsewhere_sum" android:defaultValue="North Up" android:entryValues="@array/navmodeListValues" android:enabled="false" />
    </PreferenceCategory>
</PreferenceScreen>
''')
p=R+'xml/charts_vector_settings.xml'; s=open(p,encoding='utf8').read()
for k in ('prefb_showsound','prefb_showATONLabels','prefb_showlightldesc'): s,n=re.subn(r'\n\s*<CheckBoxPreference [^>]*"%s"[^>]*/>'%k,'',s); assert n==1
m=re.search(r'\n\s*<ListPreference [^>]*"prefs_displaycategory"[^>]*/>',s); s=s.replace(m[0],'')
s=s.replace('\n</PreferenceScreen>',m[0].replace('displayCategoryListArray','vi_elsewhere4').replace('@string/ocpn_prefs_charts_vectordisplaycat','@string/vi_elsewhere_enc').replace(' />',' android:enabled="false" />')+'\n</PreferenceScreen>')
open(p,'w',encoding='utf8').write(s)
# --- chữ tiếng Anh còn sót ---
ed(R+'menu/popup_menu.xml',('android:title="Toggle Tracking"','android:title="@string/vi_track_toggle"'))
ed(R+'layout/dialog_storage_location.xml',('"Choose Location"','"@string/vi_loc_title"'),('"Where should the file be saved?"','"@string/vi_loc_sub"'),('"OpenCPN Storage"','"@string/vi_loc_priv"'),('"Easy access from a connected PC"','"@string/vi_loc_priv_sum"'),('"Device Documents"','"@string/vi_loc_doc"'),('"Accessible to other Android apps"','"@string/vi_loc_doc_sum"'),('"Remember my choice"','"@string/vi_loc_remember"'))
ed(R+'layout/chart_files_dialog_layout1.xml',('"Current Chart Directories"','"@string/vi_dir_title"'),('"Add..."','"@string/vi_dir_add"'),('"Remove"','"@string/vi_dir_remove"'),('android:layout_marginLeft="37.0dip"','android:layout_marginLeft="8.0dip"'),('android:layout_marginStart="37.0dip"','android:layout_marginStart="8.0dip"'),('android:layout_marginRight="63.0dip"','android:layout_marginRight="8.0dip"'),('android:layout_marginEnd="63.0dip"','android:layout_marginEnd="8.0dip"'))
ed(R+'layout/file_chooser_layout.xml',('"Select Item"','"@string/vi_pick"'))
ed(R+'layout/gfs_dialog_progress.xml',('"Downloading GRIB data..."','"@string/vi_grib_loading"'))
ed(R+'layout/daidalos_file_chooser.xml',('android:text="Device"','android:text="@string/vi_dev_mem"'),('android:text="SDCard"','android:text="@string/vi_dev_sd"'),('android:text="afdLabelFile"','android:text=""'))
ed(R+'xml/grib_download_settings.xml',('android:title="Time Step"','android:title="@string/ocpn_grib_download_timestep"'))
ed(R+'xml/grib_relhum_display_settings.xml',('"Show Relative Humidity"','"@string/vi_rh"'),('"Relative Humidity Units"','"@string/vi_rh_unit"'))
# --- thanh công cụ ---
ed(R+'layout/toolbar_overlay.xml',('#ff202020','#ff0b2233'),('contentDescription="Follow"','contentDescription="@string/ocpn_action_follow"'),('contentDescription="Route Manager"','contentDescription="@string/ocpn_action_routemanager"'),('contentDescription="Track"','contentDescription="@string/vi_track_toggle"'),('contentDescription="Route"','contentDescription="@string/ocpn_action_createroute"'),('contentDescription="More"','contentDescription="Menu"'))
# --- manifest ---
p=D+'AndroidManifest.xml'; s=open(p,encoding='utf8').read()
for q in ('com.google.android.gms.permission.AD_ID','android.permission.ACCESS_ADSERVICES_ATTRIBUTION','android.permission.ACCESS_ADSERVICES_AD_ID','com.google.android.finsky.permission.BIND_GET_INSTALL_REFERRER_SERVICE'):
    s,n=re.subn(r'\n\s*<uses-permission android:name="%s"/>'%re.escape(q),'',s); assert n==1,q
tel=''.join(f'        <meta-data android:name="{k}" android:value="{v}"/>\n' for k,v in (('firebase_analytics_collection_deactivated','true'),('firebase_crashlytics_collection_enabled','false'),('firebase_data_collection_default_enabled','false'),('google_analytics_adid_collection_enabled','false')))
a='        <meta-data android:name="com.google.android.geo.API_KEY"'; assert s.count(a)==1; s=s.replace(a,tel+a)
s=s.replace('android:label="Save as"','android:label="@string/vi_save_as"')
s,n=re.subn(r'(android:name="org.opencpn.vi.LicenseActivity"[^>]*configChanges="orientation\|screenSize\|screenLayout\|keyboardHidden)"',r'\1|smallestScreenSize"',s); assert n==1
open(p,'w',encoding='utf8').write(s)
ed(D+'apktool.yml',('versionCode: 250','versionCode: 251'),('versionName: 5.14.2\n','versionName: 5.14.2-vi1.6\n'))
print('ok')
