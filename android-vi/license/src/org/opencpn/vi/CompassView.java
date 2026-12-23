package org.opencpn.vi;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

import java.util.Locale;

/** Hoa la bàn vẽ đúng theo Hải đồ VN (khung 200 x 200 đơn vị). Chỉ vẽ, dữ liệu do NavOverlay đưa vào. */
class CompassView extends View {
    static final float U = 200f, PILL = 14f;          // đơn vị thiết kế; phần nhãn chế độ thò ra phía dưới

    // dữ liệu hiển thị (NaN = chưa có)
    double hdg = Double.NaN, cog = Double.NaN, sog = Double.NaN, rot = Double.NaN;
    boolean fromPhone, headUp, night;

    private float shownHdg, shownRot;                 // góc đang vẽ (chạy mượt về đích)
    private boolean first = true;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG), txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rc = new RectF();
    private static final Typeface HEAVY = Typeface.create("sans-serif", Typeface.BOLD), MED = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    CompassView(Context c) {
        super(c);
        line.setStyle(Paint.Style.STROKE);
        txt.setTextAlign(Paint.Align.CENTER);
        setContentDescription("Hoa la bàn");
    }

    static double norm(double d) { return ((d % 360) + 360) % 360; }
    static float delta(double to, double from) { return (float) (norm(to - from + 180) - 180); }

    static String fmt(double d) {
        if (Double.isNaN(d)) return "---.-°";
        double v = Math.round(norm(d) * 10) / 10.0;
        if (v >= 360) v = 0;
        return String.format(Locale.US, "%05.1f°", v);
    }
    static String fmtRot(double r) {
        return "ROT " + (r >= 0.3 ? "▸ +" : r <= -0.3 ? "◂ " : "") + String.format(Locale.US, Math.abs(r) < 10 ? "%.1f" : "%.0f", r) + "°";
    }

    /** Hướng đang dùng: mũi tàu (HDG), không có thì lấy hướng đi (COG). */
    double heading() { return !Double.isNaN(hdg) ? hdg : cog; }

    void changed() { invalidate(); }

    /** Bỏ qua phần chạy mượt (dùng khi vừa hiện lại). */
    void snap() { first = true; invalidate(); }

    @Override protected void onMeasure(int w, int h) {
        int s = MeasureSpec.getSize(w);
        setMeasuredDimension(s, Math.round(s * (U + PILL) / U));
    }

    @Override protected void onDraw(Canvas c) {
        double head = heading();
        boolean ok = !Double.isNaN(head);
        float tHdg = ok ? (float) norm(head) : shownHdg, tRot = headUp && ok ? tHdg : headUp ? shownRot : 0;
        if (first) { shownHdg = tHdg; shownRot = tRot; first = false; }
        float dH = delta(tHdg, shownHdg), dR = delta(tRot, shownRot);
        boolean more = false;
        if (Math.abs(dH) > 0.15f) { shownHdg = (float) norm(shownHdg + dH * 0.28f); more = true; } else shownHdg = tHdg;
        if (Math.abs(dR) > 0.15f) { shownRot = (float) norm(shownRot + dR * 0.24f); more = true; } else shownRot = tRot;

        float k = getWidth() / U;
        c.save();
        c.scale(k, k);
        // mặt la bàn
        circle(c, 96, 0xFF1E2B35, 0xFFEEF5FA, 2.5f);
        c.save();
        c.rotate(-shownRot, 100, 100);
        ticks(c);
        rc.set(86, 4, 114, 38);
        fill.setColor(0xFF243542); c.drawRoundRect(rc, 2, 2, fill);
        line.setColor(Color.WHITE); line.setStrokeWidth(1.8f); c.drawRoundRect(rc, 2, 2, line);
        String[] n = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        for (int i = 0; i < 8; i++) {
            c.save();
            c.rotate(45 * i, 100, 100);
            boolean major = i % 2 == 0;
            text(c, n[i], 100, i == 0 ? 27 : major ? 26 : 25, i == 0 ? 18 : major ? 15 : 12.5f, major ? Color.WHITE : 0xFFDCE8F0, HEAVY);
            c.restore();
        }
        c.restore();
        circle(c, 60, 0xFF17222B, 0xFFEEF5FA, 2.2f);
        // mũi tên hướng đi (COG) khi đã có mũi tàu riêng
        if (!Double.isNaN(hdg) && !Double.isNaN(cog) && sog > 0.5) {
            c.save(); c.rotate((float) (cog - shownRot), 100, 100);
            tri(c, 100, 35, 95.5f, 43, 104.5f, 43, 0xFF38BDF8, 0xFF082F49, 1);
            c.restore();
        }
        // cung quay trở (ROT)
        if (!Double.isNaN(rot)) {
            float span = (float) Math.max(-150, Math.min(150, rot * 2));
            if (Math.abs(span) >= 1.2f) {
                rc.set(34, 34, 166, 166);
                line.setStrokeWidth(5.5f); line.setStrokeCap(Paint.Cap.ROUND);
                line.setColor(span > 0 ? 0xFF3FB950 : 0xFFF85149);
                c.drawArc(rc, shownHdg - shownRot - 90, span, false, line);
                line.setStrokeCap(Paint.Cap.BUTT);
            }
        }
        // mũi tên mũi tàu
        c.save(); c.rotate(shownHdg - shownRot, 100, 100);
        tri(c, 100, 28, 92, 45, 108, 45, ok ? 0xFFF0B6B2 : 0x59F0B6B2, ok ? Color.WHITE : 0x59FFFFFF, 1.8f);
        c.restore();
        // vạch giữa
        line.setColor(0xFF7DD3FC); line.setStrokeWidth(2.4f); c.drawLine(42, 100, 158, 100, line);
        tri(c, 39, 100, 46, 96.5f, 46, 103.5f, 0xFF7DD3FC, 0, 0);
        tri(c, 161, 100, 154, 96.5f, 154, 103.5f, 0xFF7DD3FC, 0, 0);
        // chữ số
        boolean isHdg = !Double.isNaN(hdg) || !ok;
        text(c, isHdg ? (ok && fromPhone ? "HDG · MÁY" : "HDG") : "COG", 100, 63, 11.5f, 0xFFB8D4E6, HEAVY);
        text(c, fmt(head), 100, 88, 25, Color.WHITE, HEAVY);
        if (!Double.isNaN(rot)) text(c, fmtRot(rot), 100, 116, 11.5f, rot >= 0.3 ? 0xFF7EE787 : rot <= -0.3 ? 0xFFFF8A80 : 0xFFCFE3EF, HEAVY);
        speed(c);
        text(c, "SOG", 100, 152, 10.5f, 0xFFB8D4E6, HEAVY);
        // nhãn chế độ
        String m = headUp ? "MŨI TÀU" : "BẮC THỰC";
        txt.setTypeface(HEAVY); txt.setTextSize(12.5f);
        float w = txt.measureText(m) / 2 + 12;
        rc.set(100 - w, 190, 100 + w, 212);
        fill.setColor(0xF010202C); c.drawRoundRect(rc, 11, 11, fill);
        line.setColor(0x73FFFFFF); line.setStrokeWidth(1.2f); c.drawRoundRect(rc, 11, 11, line);
        text(c, m, 100, 205.5f, 12.5f, 0xFF9FD8FF, HEAVY);
        if (night) { fill.setColor(0x8C140800); c.drawCircle(100, 100, 97.5f, fill); c.drawRoundRect(rc, 11, 11, fill); }
        c.restore();
        if (more) postInvalidateOnAnimation();
    }

    private void speed(Canvas c) {
        String v = Double.isNaN(sog) ? "--.-" : String.format(Locale.US, "%.1f", sog), u = " kn";
        txt.setTypeface(HEAVY); txt.setTextSize(22); float a = txt.measureText(v);
        txt.setTypeface(MED); txt.setTextSize(12.5f); float b = txt.measureText(u);
        float x = 100 - (a + b) / 2;
        txt.setTextAlign(Paint.Align.LEFT);
        text(c, v, x, 138, 22, Color.WHITE, HEAVY);
        text(c, u, x + a, 138, 12.5f, 0xFFCFE3EF, MED);
        txt.setTextAlign(Paint.Align.CENTER);
    }

    private void ticks(Canvas c) {
        for (int d = 0; d < 360; d += 5) {
            if (d == 0 || d == 355 || d == 5) continue;
            boolean is45 = d % 45 == 0, is15 = d % 15 == 0;
            c.save(); c.rotate(d, 100, 100);
            line.setColor(is45 ? Color.WHITE : is15 ? 0xBFE6F2FA : 0x57D2E6F5);
            line.setStrokeWidth(is45 ? 1.8f : is15 ? 1.3f : 0.9f);
            c.drawLine(100, 4, 100, is45 ? 8 : is15 ? 10.5f : 7.5f, line);
            if (is15) {
                line.setColor(is45 ? Color.WHITE : 0xA6DCECF8); line.setStrokeWidth(is45 ? 1.8f : 1.2f);
                c.drawLine(100, is45 ? 34 : 35.5f, 100, 40, line);
            }
            c.restore();
        }
    }
    private void circle(Canvas c, float r, int bg, int st, float w) {
        fill.setColor(bg); c.drawCircle(100, 100, r, fill);
        line.setColor(st); line.setStrokeWidth(w); c.drawCircle(100, 100, r, line);
    }
    private void tri(Canvas c, float x1, float y1, float x2, float y2, float x3, float y3, int bg, int st, float w) {
        path.reset(); path.moveTo(x1, y1); path.lineTo(x2, y2); path.lineTo(x3, y3); path.close();
        fill.setColor(bg); c.drawPath(path, fill);
        if (w > 0) { line.setColor(st); line.setStrokeWidth(w); line.setStrokeJoin(Paint.Join.ROUND); c.drawPath(path, line); }
    }
    private void text(Canvas c, String s, float x, float y, float size, int color, Typeface f) {
        txt.setTypeface(f); txt.setTextSize(size); txt.setColor(color); c.drawText(s, x, y, txt);
    }
}
