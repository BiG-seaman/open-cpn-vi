package org.opencpn.vi;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.GeomagneticField;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Surface;
import android.view.WindowManager;

/**
 * Hướng mũi tàu, tốc độ quay trở (cảm biến máy) và SOG/COG (GPS máy). Thuật toán lấy từ PhoneSensors của Hải đồ VN.
 * Chỉ chạy khi hoa la bàn đang hiện.
 */
class PhoneNav implements SensorEventListener, LocationListener {
    private final Context ctx;
    private final SensorManager sm;
    private final LocationManager lm;
    private boolean running, gpsOn;

    private final float[] R = new float[9], g = new float[3];
    private final RotFilter rf = new RotFilter();
    private double hSin, hCos, shake;
    private final double[] w0 = new double[3];
    private boolean hHave, gHave, upright;
    private long hT, gyroT, gyroNs, fixT;
    private float decl; private long declT;
    private double sog = Double.NaN, cog = Double.NaN;
    private Sensor grav;

    PhoneNav(Context c) {
        ctx = c;
        sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
    }

    private static long now() { return SystemClock.elapsedRealtime(); }
    private static boolean fresh(long t, long ms) { return t != 0 && now() - t < ms; }

    void start() {
        if (!running && sm != null) {
            running = true; hHave = gHave = false; gyroT = gyroNs = 0; rf.reset();
            Sensor rv = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
            if (rv == null) rv = sm.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR);
            grav = sm.getDefaultSensor(Sensor.TYPE_GRAVITY);
            if (grav == null) grav = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            for (Sensor s : new Sensor[]{rv, grav, sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)})
                if (s != null) sm.registerListener(this, s, s.getType() == Sensor.TYPE_GYROSCOPE ? SensorManager.SENSOR_DELAY_GAME : SensorManager.SENSOR_DELAY_UI);
        }
        startGps();
    }

    /** Gọi lại được nhiều lần: người dùng có thể cấp quyền vị trí sau khi app đã mở. */
    void startGps() {
        if (gpsOn || !running || lm == null) return;
        if (ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return;
        try { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, this); gpsOn = true; } catch (Exception ignored) {}
    }

    void stop() {
        if (running) { running = false; sm.unregisterListener(this); }
        if (gpsOn) { gpsOn = false; try { lm.removeUpdates(this); } catch (Exception ignored) {} }
    }

    /** Hướng thật (°) của cạnh trên màn hình, NaN nếu không có cảm biến. */
    double heading() { return hHave && fresh(hT, 2000) ? CompassView.norm(Math.toDegrees(Math.atan2(hSin, hCos)) + decl) : Double.NaN; }
    /** °/phút, dương = quay sang phải. */
    double rot() { return fresh(gyroT, 2000) ? rf.value() : Double.NaN; }
    double sog() { return fresh(fixT, 10000) ? sog : Double.NaN; }
    double cog() { return fresh(fixT, 10000) ? cog : Double.NaN; }

    @Override public void onLocationChanged(Location l) {
        fixT = now();
        sog = l.hasSpeed() ? l.getSpeed() * 1.9438445 : Double.NaN;
        cog = l.hasBearing() && sog > 0.5 ? l.getBearing() : Double.NaN;   // đứng yên thì hướng đi không có nghĩa
        if (declT == 0 || !fresh(declT, 600000)) {
            decl = new GeomagneticField((float) l.getLatitude(), (float) l.getLongitude(), (float) l.getAltitude(), System.currentTimeMillis()).getDeclination();
            declT = now();
        }
    }
    @Override public void onProviderEnabled(String p) {}
    @Override public void onProviderDisabled(String p) {}
    @Override public void onStatusChanged(String p, int s, Bundle b) {}

    @SuppressWarnings("deprecation")
    private int displayRotation() {
        try { return ((WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRotation(); }
        catch (Exception e) { return Surface.ROTATION_0; }
    }

    @Override public void onSensorChanged(SensorEvent e) {
        int t = e.sensor.getType();
        if (t == Sensor.TYPE_ROTATION_VECTOR || t == Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR) {
            try { SensorManager.getRotationMatrixFromVector(R, e.values); } catch (Exception ex) { return; }
            onMatrix(displayRotation());
        } else if (t == Sensor.TYPE_GRAVITY || t == Sensor.TYPE_ACCELEROMETER) {
            float k = t == Sensor.TYPE_GRAVITY ? 0.5f : 0.08f;
            if (!gHave) { System.arraycopy(e.values, 0, g, 0, 3); gHave = true; }
            else for (int i = 0; i < 3; i++) g[i] += (e.values[i] - g[i]) * k;
        } else if (t == Sensor.TYPE_GYROSCOPE && gHave) {
            double n = Math.sqrt(g[0] * g[0] + g[1] * g[1] + g[2] * g[2]);
            if (n < 3) return;
            double r = -Math.toDegrees((e.values[0] * g[0] + e.values[1] * g[1] + e.values[2] * g[2]) / n) * 60;
            double dt = gyroNs == 0 ? 0.02 : (e.timestamp - gyroNs) / 1e9, d = 0;
            for (int i = 0; i < 3; i++) { double w = Math.toDegrees(e.values[i]) * 60; if (gyroNs == 0) w0[i] = w; d += (w - w0[i]) * (w - w0[i]); w0[i] += (w - w0[i]) * 0.05; }
            shake = Math.sqrt(d / 3);
            gyroNs = e.timestamp; gyroT = now();
            rf.add(r, shake, heading(), dt);
        }
    }

    /** Máy nằm: lấy cạnh trên màn hình; máy dựng đứng: lấy hướng camera sau. */
    private void onMatrix(int displayRot) {
        float ux = 0, uy = 1;
        switch (displayRot) {
            case Surface.ROTATION_90: ux = -1; uy = 0; break;
            case Surface.ROTATION_180: uy = -1; break;
            case Surface.ROTATION_270: ux = 1; uy = 0; break;
            default:
        }
        double wx = R[0] * ux + R[1] * uy, wy = R[3] * ux + R[4] * uy, hz = Math.hypot(wx, wy);
        if (upright ? hz > 0.62 : hz < 0.45) upright = !upright;
        double az = upright ? Math.atan2(-R[2], -R[5]) : Math.atan2(wx, wy), s = Math.sin(az), c = Math.cos(az);
        if (!hHave) { hSin = s; hCos = c; hHave = true; }
        else { double k = Math.abs(s - hSin) + Math.abs(c - hCos) > 0.06 ? 0.3 : 0.07; hSin += (s - hSin) * k; hCos += (c - hCos) * k; }     // gần đứng yên thì lọc kỹ hơn
        hT = now();
    }
    @Override public void onAccuracyChanged(Sensor s, int a) {}
}
