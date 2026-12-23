import cairosvg,os
R='/home/claude/apk/dec/res/'
# 24x24, nét 1.8; (đường nét, tô đặc)
G={
'route':  (['M7,17.6 L10.2,9.4 M12.2,8.4 L16.4,13.4'],['M6,17.2 m-2.4,0 a2.4,2.4 0 1,0 4.8,0 a2.4,2.4 0 1,0 -4.8,0','M11,7.4 m-2.4,0 a2.4,2.4 0 1,0 4.8,0 a2.4,2.4 0 1,0 -4.8,0','M18,15.2 m-2.4,0 a2.4,2.4 0 1,0 4.8,0 a2.4,2.4 0 1,0 -4.8,0']),
'track':  (['M4,20 C4,14 13,17 13,11.5 C13,8.5 15,7.5 17,7.5'],['M21.5,7.5 L16,4 L16,11 z']),
'compass':(['M12,12 m-9,0 a9,9 0 1,0 18,0 a9,9 0 1,0 -18,0'],['M12,5.2 L14,10 L18.8,12 L14,14 L12,18.8 L10,14 L5.2,12 L10,10 z']),
'mob':    (['M3,19.5 C5,18 7,18 9,19.5 C11,21 13,21 15,19.5 C17,18 19,18 21,19.5','M12,16 L12,10 M12,10.6 L7.4,6.4 M12,10.6 L16.6,6.4'],['M12,5.2 m-2.3,0 a2.3,2.3 0 1,0 4.6,0 a2.3,2.3 0 1,0 -4.6,0']),
'cloud':  (['M7,17 C4.6,17 3,15.4 3,13.3 C3,11.3 4.5,9.8 6.4,9.6 C7.2,7 9.4,5.4 12,5.4 C15.2,5.4 17.6,7.6 18,10.5 C19.8,10.8 21,12.1 21,13.8 C21,15.6 19.6,17 17.7,17','M12,11.5 L12,20 M9,17.2 L12,20.2 L15,17.2'],[]),
'tide':   (['M3,16.5 C5,15 7,15 9,16.5 C11,18 13,18 15,16.5 C17,15 19,15 21,16.5','M3,20.5 C5,19 7,19 9,20.5 C11,22 13,22 15,20.5 C17,19 19,19 21,20.5','M12,12.5 L12,3.5 M8.8,6.5 L12,3.3 L15.2,6.5'],[]),
'current':(['M3,8 L18,8 M14.5,4.6 L18.3,8 L14.5,11.4','M3,17 C5,15.5 7,15.5 9,17 C11,18.5 13,18.5 15,17 C17,15.5 19,15.5 21,17'],[]),
'map':    (['M12,21 C8,16 5.6,13 5.6,9.6 C5.6,6 8.4,3.2 12,3.2 C15.6,3.2 18.4,6 18.4,9.6 C18.4,13 16,16 12,21 z'],['M12,9.6 m-2.3,0 a2.3,2.3 0 1,0 4.6,0 a2.3,2.3 0 1,0 -4.6,0']),
'text':   (['M5,7 L5,5 L19,5 L19,7 M12,5 L12,19 M9,19 L15,19'],[]),
'depth':  (['M3,5.5 C5,4 7,4 9,5.5 C11,7 13,7 15,5.5 C17,4 19,4 21,5.5','M12,9.5 L12,17 M8.8,14 L12,17.2 L15.2,14 M5,20.5 L19,20.5'],[]),
'light':  (['M9.5,20.5 L10.6,10 L13.4,10 L14.5,20.5 M7.5,20.5 L16.5,20.5 M8.4,6.6 L3.6,4.6 M8.4,8 L3.6,10 M15.6,6.6 L20.4,4.6 M15.6,8 L20.4,10'],['M9.6,5 L14.4,5 L14.4,9 L9.6,9 z']),
'full':   (['M4,9 L4,4 L9,4 M15,4 L20,4 L20,9 M20,15 L20,20 L15,20 M9,20 L4,20 L4,15'],[]),
'settings':(['M4,7 L13,7 M18.6,7 L20,7 M4,17 L5.4,17 M11,17 L20,17','M15.8,7 m-2.6,0 a2.6,2.6 0 1,0 5.2,0 a2.6,2.6 0 1,0 -5.2,0','M8.2,17 m-2.6,0 a2.6,2.6 0 1,0 5.2,0 a2.6,2.6 0 1,0 -5.2,0'],[]),
'folder': (['M3.5,18.5 L3.5,5.8 L9.6,5.8 L11.6,8.2 L20.5,8.2 L20.5,18.5 z'],[]),
'key':    (['M8,16 m-4.2,0 a4.2,4.2 0 1,0 8.4,0 a4.2,4.2 0 1,0 -8.4,0','M11,13 L19.6,4.4 M16.4,7.6 L19.4,10.6 M13.8,10.2 L16,12.4'],[]),
'exit':   (['M10,4 L4.5,4 L4.5,20 L10,20 M10,12 L20,12 M16.4,8.2 L20.2,12 L16.4,15.8'],[]),
}
T={
'boat': (['M12,2.8 C15.6,6.6 17,10.6 17,14.6 L15.8,21 L8.2,21 L7,14.6 C7,10.6 8.4,6.6 12,2.8 z'],['M12,13.2 m-2.2,0 a2.2,2.2 0 1,0 4.4,0 a2.2,2.2 0 1,0 -4.4,0']),
'list': (['M10,6 L20,6 M10,12 L20,12 M10,18 L20,18 M5.4,7.6 L5.4,10.4 M5.4,13.6 L5.4,16.4'],['M5.4,6 m-1.9,0 a1.9,1.9 0 1,0 3.8,0 a1.9,1.9 0 1,0 -3.8,0','M5.4,12 m-1.9,0 a1.9,1.9 0 1,0 3.8,0 a1.9,1.9 0 1,0 -3.8,0','M5.4,18 m-1.9,0 a1.9,1.9 0 1,0 3.8,0 a1.9,1.9 0 1,0 -3.8,0']),
}
C='#EAF2F7'
for n,(st,fi) in G.items():
    x='<?xml version="1.0" encoding="utf-8"?>\n<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24">\n'
    for p in st: x+=f'    <path android:pathData="{p}" android:strokeColor="#ffeaf2f7" android:strokeWidth="1.8" android:strokeLineCap="round" android:strokeLineJoin="round" />\n'
    for p in fi: x+=f'    <path android:pathData="{p}" android:fillColor="#ffeaf2f7" />\n'
    open(R+f'drawable/vi_ic_{n}.xml','w').write(x+'</vector>\n')
def svg(g,bg):
    st,fi=g
    s=f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48"><rect x="1.5" y="1.5" width="45" height="45" rx="10" fill="{bg}"/><g transform="translate(9,9) scale(1.25)" fill="none" stroke="{C}" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">'
    s+=''.join(f'<path d="{p}"/>' for p in st)+f'</g><g transform="translate(9,9) scale(1.25)" fill="{C}">'+''.join(f'<path d="{p}"/>' for p in fi)+'</g></svg>'
    return s
OFF,BLUE,GREEN,RED='#1A3C55','#0A84D6','#1E8449','#B3392F'
B={'follow':(T['boat'],OFF),'follow_active':(T['boat'],BLUE),'follow_active_blue':(T['boat'],BLUE),'follow_active_green':(T['boat'],GREEN),
'route_manager':(T['list'],OFF),'trackoff':(G['track'],OFF),'trackon':(G['track'],RED),'route':(G['route'],OFF),'route_active':(G['route'],BLUE)}
for n,(g,bg) in B.items():
    for d,px in dict(ldpi=36,mdpi=48,hdpi=72,xhdpi=96,xxhdpi=144,xxxhdpi=192).items():
        cairosvg.svg2png(svg(g,bg).encode(),write_to=R+f'drawable-{d}/{n}.png',output_width=px,output_height=px)
    if os.path.exists(R+f'drawable/{n}.png'): cairosvg.svg2png(svg(g,bg).encode(),write_to=R+f'drawable/{n}.png',output_width=48,output_height=48)
# tờ xem thử
import io
from PIL import Image
o=Image.new('RGB',(9*100,300),(11,34,51)); 
for i,n in enumerate(B): o.paste(Image.open(R+f'drawable-xhdpi/{n}.png').convert('RGBA'),(i*100,2),Image.open(R+f'drawable-xhdpi/{n}.png').convert('RGBA'))
for i,(n,g) in enumerate(G.items()):
    im=Image.open(io.BytesIO(cairosvg.svg2png(svg(g,OFF).encode(),output_width=96,output_height=96))).convert('RGBA'); o.paste(im,(i%9*100,102+i//9*100),im)
o.save('/tmp/icons.png')
