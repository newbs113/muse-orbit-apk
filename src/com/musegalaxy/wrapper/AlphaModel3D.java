package com.musegalaxy.wrapper;

import android.content.Context;
import android.graphics.PixelFormat;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.List;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * Ruang Hampa 3D character: Alpha as a real 3D model.
 *
 * v4.1 refines the model for much closer likeness to Alpha's live
 * avatar (Joe: "diperhalus dan lebih dimiripkan lagi ... mulai dari
 * postur dan struktur tubuhnya"): ~5.3 heads tall, small oval head
 * with tapered chin, narrow shoulders, defined waist, long slim
 * legs, thin arms close to the body, flat center-part silver hair
 * sheets with strand grooves, fitted black high-collar sleeveless
 * top/shorts/gloves, slim thigh-high boots, smooth high-segment
 * surfaces. The same part parameters generate
 * model-alpha-3d-v3.glb via model-alpha/generate_model_v3.py
 * (side-by-side compare render iterated against the reference),
 * with named parts (head,
 * hairBack, hairLockL/R, eyeL/R, torso, armL/R, gloveL/R, shorts,
 * legL/R, bootL/R, ...) so stage 3 (rig/blendshapes/TTS lip-sync)
 * can build on them. The previous plush model (v3.7-v3.9,
 * model-alpha-3d.glb, v2 silver girl model-alpha-3d-v2.glb) are kept in the Data Bank. Here the identical
 * primitives are drawn with a small OpenGL ES 2.0 renderer
 * (lambert + specular + rim) over the Ruang Hampa starfield, which
 * shows through the transparent surface.
 *
 * Interactions: drag rotates (yaw/pitch with inertia, easing back to
 * front), pinch zooms slightly, tap = happy bounce + right-arm wave.
 * Idle: float, breathing, sway, head tilt, hair sway, blink.
 * If GL context creation or shader compile fails, {@link #failed()}
 * stays true and RuangHampaView keeps the 2D Avatar Live mode.
 */
final class AlphaModel3D extends GLSurfaceView {

    interface Listener {
        /** First 3D frame drawn: hide the 2D avatar underneath. */
        void onFirstFrame();

        /** GL unavailable: keep the 2D avatar fallback. */
        void onFailed();
    }

    private final ModelRenderer renderer;
    private volatile boolean failed;
    private boolean firstFrameSent;
    private final Listener listener;

    // Interaction state (UI thread writes, GL thread reads).
    private volatile float yawDeg;
    private volatile float pitchDeg;
    private volatile float zoom = 1f;
    // Free-area bounds as fractions of screen height (below the
    // header, above the name/status/buttons column), fed from
    // RuangHampaView layout so framing follows the real screen
    // instead of a fixed fraction (v3.8: v3.7 was far too close —
    // arms cut at the edges, feet behind the buttons, text over
    // the body). Defaults match a tall portrait phone.
    private volatile float frameTop = 0.12f;
    private volatile float frameBottom = 0.68f;
    private volatile long bounceAt = -10000L;
    private float velYaw;
    private float velPitch;
    private boolean dragging;
    private float lastX;
    private float lastY;
    private float downX;
    private float downY;
    private long downAt;
    private float pinchDist;

    AlphaModel3D(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        setEGLContextClientVersion(2);
        setEGLConfigChooser(8, 8, 8, 8, 16, 0);
        getHolder().setFormat(PixelFormat.TRANSLUCENT);
        setZOrderMediaOverlay(true);
        renderer = new ModelRenderer();
        setRenderer(renderer);
        setRenderMode(RENDERMODE_CONTINUOUSLY);
        setContentDescription("Alpha 3D di Ruang Hampa");
    }

    boolean failed() {
        return failed;
    }

    /** Free area between header and bottom column, as fractions of
     *  the view height; the character is fitted inside it. */
    void setFraming(float topFraction, float bottomFraction) {
        if (bottomFraction > topFraction + 0.1f) {
            frameTop = clamp(topFraction, 0f, 0.6f);
            frameBottom = clamp(bottomFraction, 0.4f, 1f);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float density = getResources().getDisplayMetrics().density;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragging = true;
                lastX = downX = event.getX();
                lastY = downY = event.getY();
                downAt = SystemClock.uptimeMillis();
                velYaw = velPitch = 0f;
                pinchDist = 0f;
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (event.getPointerCount() == 2) {
                    pinchDist = pointerDist(event);
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (event.getPointerCount() == 2 && pinchDist > 0) {
                    float dist = pointerDist(event);
                    // Around the pulled-back v3.8 default: pinch can
                    // come closer than the old framing, or step
                    // further back, then eases home to full-body.
                    zoom = clamp(zoom * dist / pinchDist, 0.75f, 1.65f);
                    pinchDist = dist;
                } else if (dragging) {
                    float dx = event.getX() - lastX;
                    float dy = event.getY() - lastY;
                    yawDeg += dx * 0.35f;
                    pitchDeg = clamp(pitchDeg + dy * 0.22f, -32f, 32f);
                    velYaw = dx * 0.35f;
                    velPitch = dy * 0.22f;
                    lastX = event.getX();
                    lastY = event.getY();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                long now = SystemClock.uptimeMillis();
                float moved = (float) Math.hypot(event.getX() - downX,
                        event.getY() - downY);
                if (event.getActionMasked() == MotionEvent.ACTION_UP
                        && now - downAt < 300 && moved < 14 * density) {
                    bounceAt = now;
                    performHapticFeedback(
                            HapticFeedbackConstants.VIRTUAL_KEY);
                }
                dragging = false;
                return true;
            }
            default:
                return super.onTouchEvent(event);
        }
    }

    private float pointerDist(MotionEvent event) {
        return (float) Math.hypot(event.getX(0) - event.getX(1),
                event.getY(0) - event.getY(1));
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    // ------------------------------------------------------------------
    // Geometry: mirrors model-alpha/generate_model_v3.py part parameters.
    // ------------------------------------------------------------------

    private static final class Part {
        final String name;
        final float[] color;
        final float roughness;
        final FloatBuffer pos;
        final FloatBuffer nor;
        final ShortBuffer idx;
        final int count;
        // Animation pivot (shoulder/neck/eye center), null = none.
        final float[] pivot;

        Part(String name, float[] color, float roughness, Mesh mesh,
             float[] pivot) {
            this.name = name;
            this.color = color;
            this.roughness = roughness;
            this.pivot = pivot;
            pos = floatBuffer(mesh.pos);
            nor = floatBuffer(mesh.nor);
            idx = shortBuffer(mesh.idx);
            count = mesh.idx.length;
        }
    }

    private static final class Mesh {
        final List<Float> p = new ArrayList<>();
        final List<Float> n = new ArrayList<>();
        final List<Short> i = new ArrayList<>();
        float[] pos;
        float[] nor;
        short[] idx;

        void vertex(double x, double y, double z,
                    double nx, double ny, double nz) {
            p.add((float) x); p.add((float) y); p.add((float) z);
            double len = Math.sqrt(nx * nx + ny * ny + nz * nz) + 1e-9;
            n.add((float) (nx / len)); n.add((float) (ny / len));
            n.add((float) (nz / len));
        }

        void quad(int a, int b, int c, int d) {
            i.add((short) a); i.add((short) b); i.add((short) c);
            i.add((short) b); i.add((short) d); i.add((short) c);
        }

        Mesh finish() {
            pos = new float[p.size()];
            for (int k = 0; k < p.size(); k++) pos[k] = p.get(k);
            nor = new float[n.size()];
            for (int k = 0; k < n.size(); k++) nor[k] = n.get(k);
            idx = new short[i.size()];
            for (int k = 0; k < i.size(); k++) idx[k] = i.get(k);
            return this;
        }

        Mesh merge(Mesh other) {
            int off = p.size() / 3;
            p.addAll(other.p);
            n.addAll(other.n);
            for (Short s : other.i) i.add((short) (s + off));
            return this;
        }
    }

    private static Mesh ellipsoid(double cx, double cy, double cz,
                                  double rx, double ry, double rz,
                                  int seg, int rings) {
        Mesh m = new Mesh();
        for (int i = 0; i <= rings; i++) {
            double phi = Math.PI * i / rings;
            for (int j = 0; j <= seg; j++) {
                double th = 2 * Math.PI * j / seg;
                double x = rx * Math.sin(phi) * Math.cos(th);
                double y = ry * Math.cos(phi);
                double z = rz * Math.sin(phi) * Math.sin(th);
                m.vertex(cx + x, cy + y, cz + z,
                        x / (rx * rx), y / (ry * ry), z / (rz * rz));
            }
        }
        for (int i = 0; i < rings; i++) {
            for (int j = 0; j < seg; j++) {
                int a = i * (seg + 1) + j;
                m.quad(a, a + seg + 1, a + 1, a + seg + 2);
            }
        }
        return m.finish();
    }

    private static Mesh lathe(double[][] ctrl, double zscale) {
        // Catmull-Rom smoothing, same as the GLB generator.
        List<double[]> profile = new ArrayList<>();
        for (int i = 0; i < ctrl.length - 1; i++) {
            double[] p0 = ctrl[Math.max(0, i - 1)];
            double[] p1 = ctrl[i];
            double[] p2 = ctrl[i + 1];
            double[] p3 = ctrl[Math.min(ctrl.length - 1, i + 2)];
            int steps = 5;
            for (int k = 0; k < steps; k++) {
                double t = (double) k / steps, t2 = t * t, t3 = t2 * t;
                double y = 0.5 * ((2 * p1[0]) + (-p0[0] + p2[0]) * t
                        + (2 * p0[0] - 5 * p1[0] + 4 * p2[0] - p3[0]) * t2
                        + (-p0[0] + 3 * p1[0] - 3 * p2[0] + p3[0]) * t3);
                double r = 0.5 * ((2 * p1[1]) + (-p0[1] + p2[1]) * t
                        + (2 * p0[1] - 5 * p1[1] + 4 * p2[1] - p3[1]) * t2
                        + (-p0[1] + 3 * p1[1] - 3 * p2[1] + p3[1]) * t3);
                profile.add(new double[]{y, Math.max(0, r)});
            }
        }
        profile.add(ctrl[ctrl.length - 1]);
        int seg = 48;
        Mesh m = new Mesh();
        for (int i = 0; i < profile.size(); i++) {
            double[] prev = profile.get(Math.max(0, i - 1));
            double[] next = profile.get(Math.min(profile.size() - 1, i + 1));
            double dy = next[0] - prev[0];
            double dr = next[1] - prev[1];
            double y = profile.get(i)[0];
            double r = profile.get(i)[1];
            for (int j = 0; j <= seg; j++) {
                double th = 2 * Math.PI * j / seg;
                m.vertex(r * Math.cos(th), y, r * zscale * Math.sin(th),
                        dy * Math.cos(th), -dr,
                        dy * Math.sin(th) / zscale);
            }
        }
        for (int i = 0; i < profile.size() - 1; i++) {
            for (int j = 0; j < seg; j++) {
                int a = i * (seg + 1) + j;
                m.quad(a, a + 1, a + seg + 1, a + seg + 2);
            }
        }
        return m.finish();
    }

    private static Mesh capsule(double[] p0, double[] p1,
                                double r0, double r1) {
        int seg = 28, rings = 10;
        double[] axis = {p1[0] - p0[0], p1[1] - p0[1], p1[2] - p0[2]};
        double len = Math.sqrt(axis[0] * axis[0] + axis[1] * axis[1]
                + axis[2] * axis[2]);
        for (int k = 0; k < 3; k++) axis[k] /= len;
        double[] helper = Math.abs(axis[2]) < 0.9
                ? new double[]{0, 0, 1} : new double[]{1, 0, 0};
        double[] u = cross(axis, helper);
        normalize(u);
        double[] v = cross(axis, u);
        Mesh m = new Mesh();
        List<double[]> steps = new ArrayList<>(); // center xyz, r, phi
        for (int i = 0; i <= rings; i++) {
            steps.add(new double[]{p0[0], p0[1], p0[2], r0,
                    Math.PI - (Math.PI / 2) * i / rings});
        }
        for (int i = 1; i <= rings; i++) {
            steps.add(new double[]{p1[0], p1[1], p1[2], r1,
                    (Math.PI / 2) * (1 - (double) i / rings)});
        }
        for (double[] step : steps) {
            double r = step[3], phi = step[4];
            double[] ringC = {step[0] + axis[0] * r * Math.cos(phi),
                    step[1] + axis[1] * r * Math.cos(phi),
                    step[2] + axis[2] * r * Math.cos(phi)};
            double ringR = r * Math.sin(phi);
            for (int j = 0; j <= seg; j++) {
                double th = 2 * Math.PI * j / seg;
                double[] dir = {Math.cos(th) * u[0] + Math.sin(th) * v[0],
                        Math.cos(th) * u[1] + Math.sin(th) * v[1],
                        Math.cos(th) * u[2] + Math.sin(th) * v[2]};
                m.vertex(ringC[0] + dir[0] * ringR,
                        ringC[1] + dir[1] * ringR,
                        ringC[2] + dir[2] * ringR,
                        dir[0] * Math.sin(phi) + axis[0] * Math.cos(phi),
                        dir[1] * Math.sin(phi) + axis[1] * Math.cos(phi),
                        dir[2] * Math.sin(phi) + axis[2] * Math.cos(phi));
            }
        }
        for (int i = 0; i < steps.size() - 1; i++) {
            for (int j = 0; j < seg; j++) {
                int a = i * (seg + 1) + j;
                m.quad(a, a + seg + 1, a + 1, a + seg + 2);
            }
        }
        return m.finish();
    }

    private static Mesh mouthArc(double cy, double cz,
                                 double radius, double tube) {
        int seg = 24, tseg = 10;
        double cx = 0;
        Mesh m = new Mesh();
        for (int i = 0; i <= seg; i++) {
            double a = Math.toRadians(215 + 110.0 * i / seg);
            double[] ringC = {cx + radius * Math.cos(a),
                    cy + radius * Math.sin(a), cz};
            for (int j = 0; j <= tseg; j++) {
                double b = 2 * Math.PI * j / tseg;
                double nx = Math.cos(a) * Math.cos(b);
                double ny = Math.sin(a) * Math.cos(b);
                double nz = Math.sin(b);
                m.vertex(ringC[0] + nx * tube, ringC[1] + ny * tube,
                        ringC[2] + nz * tube, nx, ny, nz);
            }
        }
        for (int i = 0; i < seg; i++) {
            for (int j = 0; j < tseg; j++) {
                int a = i * (tseg + 1) + j;
                m.quad(a, a + tseg + 1, a + 1, a + tseg + 2);
            }
        }
        return m.finish();
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1],
                a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static void normalize(double[] a) {
        double len = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2])
                + 1e-9;
        for (int k = 0; k < 3; k++) a[k] /= len;
    }

    private static FloatBuffer floatBuffer(float[] data) {
        FloatBuffer buf = ByteBuffer.allocateDirect(data.length * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        buf.put(data).position(0);
        return buf;
    }

    private static ShortBuffer shortBuffer(short[] data) {
        ShortBuffer buf = ByteBuffer.allocateDirect(data.length * 2)
                .order(ByteOrder.nativeOrder()).asShortBuffer();
        buf.put(data).position(0);
        return buf;
    }


    private static List<double[]> catmull(double[][] ctrl, int samples) {
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < ctrl.length - 1; i++) {
            double[] p0 = ctrl[Math.max(0, i - 1)];
            double[] p1 = ctrl[i];
            double[] p2 = ctrl[i + 1];
            double[] p3 = ctrl[Math.min(ctrl.length - 1, i + 2)];
            int n = Math.max(2, samples / (ctrl.length - 1));
            for (int k = 0; k < n; k++) {
                double t = (double) k / n, t2 = t * t, t3 = t2 * t;
                double[] row = new double[p1.length];
                for (int c = 0; c < p1.length; c++) {
                    row[c] = 0.5 * ((2 * p1[c]) + (-p0[c] + p2[c]) * t
                            + (2 * p0[c] - 5 * p1[c] + 4 * p2[c] - p3[c]) * t2
                            + (-p0[c] + 3 * p1[c] - 3 * p2[c] + p3[c]) * t3);
                }
                out.add(row);
            }
        }
        out.add(ctrl[ctrl.length - 1]);
        return out;
    }

    /** Elliptical loft along Y; rows (y, cx, cz, rx, rz). */
    private static Mesh loft(double[][] ctrl) {
        int seg = 48;
        List<double[]> rows = catmull(ctrl, 40);
        Mesh m = new Mesh();
        for (int i = 0; i < rows.size(); i++) {
            double[] r = rows.get(i);
            double[] prev = rows.get(Math.max(0, i - 1));
            double[] next = rows.get(Math.min(rows.size() - 1, i + 1));
            double dy = next[0] - prev[0];
            double drx = next[3] - prev[3], drz = next[4] - prev[4];
            double rx = Math.max(r[3], 0), rz = Math.max(r[4], 0);
            for (int j = 0; j <= seg; j++) {
                double th = 2 * Math.PI * j / seg;
                double co = Math.cos(th), si = Math.sin(th);
                double nx = dy * co / Math.max(rx, 1e-4);
                double ny = -(drx * co * co + drz * si * si);
                double nz = dy * si / Math.max(rz, 1e-4);
                if (rx < 1e-4 && rz < 1e-4) {
                    nx = 0; ny = i > 0 ? 1 : -1; nz = 0;
                }
                m.vertex(r[1] + rx * co, r[0], r[2] + rz * si, nx, ny, nz);
            }
        }
        for (int i = 0; i < rows.size() - 1; i++) {
            for (int j = 0; j < seg; j++) {
                int a = i * (seg + 1) + j;
                m.quad(a, a + 1, a + seg + 1, a + seg + 2);
            }
        }
        return m.finish();
    }

    /** Swept elliptical tube; rows (x, y, z, rx, rz), near-vertical. */
    private static Mesh tube(double[][] ctrl) {
        int seg = 32;
        List<double[]> rows = catmull(ctrl, 34);
        Mesh m = new Mesh();
        for (double[] r : rows) {
            double rx = Math.max(r[3], 0), rz = Math.max(r[4], 0);
            for (int j = 0; j <= seg; j++) {
                double th = 2 * Math.PI * j / seg;
                double co = Math.cos(th), si = Math.sin(th);
                double nx = co / Math.max(rx, 1e-4);
                double nz = si / Math.max(rz, 1e-4);
                double ny = 0;
                if (rx < 1e-4 && rz < 1e-4) { nx = 0; ny = -1; nz = 0; }
                m.vertex(r[0] + rx * co, r[1], r[2] + rz * si, nx, ny, nz);
            }
        }
        for (int i = 0; i < rows.size() - 1; i++) {
            for (int j = 0; j < seg; j++) {
                int a = i * (seg + 1) + j;
                m.quad(a, a + seg + 1, a + 1, a + seg + 2);
            }
        }
        return m.finish();
    }

    private static double[][] mirror(double[][] rows) {
        double[][] out = new double[rows.length][];
        for (int i = 0; i < rows.length; i++) {
            out[i] = new double[]{-rows[i][0], rows[i][1], rows[i][2],
                    rows[i][3], rows[i][4]};
        }
        return out;
    }

    private static Mesh strand(double x, double y0, double y1, double z,
                               double r) {
        return tube(new double[][]{{x, y1, z, 0, 0},
                {x, (y0 + y1) / 2, z + 0.004, r, r * 0.6},
                {x, y0, z, 0, 0}});
    }

    private static Mesh headMesh() {
        Mesh m = ellipsoid(0, 2.86, 0, 0.218, 0.318, 0.208, 56, 42);
        for (int i = 0; i < m.p.size(); i += 3) {
            double x = m.p.get(i), y = m.p.get(i + 1), z = m.p.get(i + 2);
            double t = (y - 2.86) / 0.318;
            if (t < 0) {
                double k = 1.0 + 0.88 * t * t * (t > -0.85 ? 1.0 : 0.55);
                x *= k;
                z *= 1.0 + 0.18 * t * t;
                y = 2.86 + (y - 2.86) * 0.94;
            }
            if (z > 0.10) z = 0.10 + (z - 0.10) * 0.88;
            m.p.set(i, (float) x);
            m.p.set(i + 1, (float) y);
            m.p.set(i + 2, (float) z);
        }
        return m.merge(ellipsoid(-0.238, 2.88, 0.015,
                        0.032, 0.055, 0.040, 24, 18))
                .merge(ellipsoid(0.238, 2.88, 0.015,
                        0.032, 0.055, 0.040, 24, 18))
                .finish();
    }

    private static Mesh hairCapMesh() {
        Mesh m = ellipsoid(0, 2.975, -0.085, 0.256, 0.295, 0.230, 56, 42);
        for (int i = 0; i < m.p.size(); i += 3) {
            double x = m.p.get(i), y = m.p.get(i + 1), z = m.p.get(i + 2);
            if (z > 0.04 && y < 3.08) {
                double arch = Math.max(0, 1.0 - Math.pow(x / 0.24, 2));
                y += 0.12 * arch * Math.min(1.0, (3.08 - y) / 0.18);
                m.p.set(i + 1, (float) y);
            }
        }
        return m.finish();
    }

    private static List<Part> buildParts() {
        // Mirrors model-alpha/generate_model_v3.py exactly.
        float[] skin = {0.985f, 0.875f, 0.79f, 1f};
        float[] hair = {0.82f, 0.85f, 0.90f, 1f};
        float[] hairShadow = {0.64f, 0.68f, 0.76f, 1f};
        float[] cloth = {0.070f, 0.070f, 0.085f, 1f};
        float[] boot = {0.055f, 0.055f, 0.070f, 1f};
        float[] eye = {0.10f, 0.07f, 0.08f, 1f};
        float[] white = {1f, 1f, 1f, 1f};
        float[] brow = {0.40f, 0.41f, 0.45f, 1f};
        float[] seamDark = {0.16f, 0.16f, 0.18f, 1f};
        float[] pink = {0.98f, 0.76f, 0.72f, 1f};
        float[] mouth = {0.45f, 0.27f, 0.25f, 1f};
        float[] metal = {0.48f, 0.46f, 0.42f, 1f};
        float[] neck = {0f, 2.56f, 0f};
        float[] shoulderL = {-0.242f, 2.38f, 0f};
        float[] shoulderR = {0.242f, 2.38f, 0f};
        double[][] arm = {{0.328, 1.62, 0.030, 0, 0},
                {0.330, 1.68, 0.028, 0.042, 0.040},
                {0.316, 1.96, 0.018, 0.052, 0.050},
                {0.282, 2.20, 0.008, 0.060, 0.057},
                {0.242, 2.38, 0, 0.066, 0.062},
                {0.215, 2.47, 0, 0, 0}};
        double[][] glove = {{0.330, 1.40, 0.038, 0, 0},
                {0.332, 1.47, 0.036, 0.050, 0.045},
                {0.331, 1.60, 0.032, 0.054, 0.049},
                {0.330, 1.70, 0.030, 0.048, 0.045},
                {0.330, 1.76, 0.030, 0, 0}};
        double[][] thumb = {{0.294, 1.41, 0.064, 0, 0},
                {0.298, 1.50, 0.068, 0.022, 0.020},
                {0.308, 1.59, 0.062, 0, 0}};
        double[][] leg = {{0.115, 1.00, 0.005, 0, 0},
                {0.115, 1.08, 0.005, 0.070, 0.065},
                {0.113, 1.30, 0.002, 0.086, 0.079},
                {0.111, 1.52, 0, 0.096, 0.087},
                {0.109, 1.68, 0, 0, 0}};
        double[][] bootRows = {{0.115, 0.10, 0.010, 0, 0},
                {0.115, 0.16, 0.010, 0.058, 0.058},
                {0.115, 0.42, 0.008, 0.066, 0.068},
                {0.115, 0.72, 0.006, 0.079, 0.081},
                {0.115, 0.98, 0.005, 0.083, 0.083},
                {0.115, 1.10, 0.005, 0.087, 0.087},
                {0.115, 1.16, 0.005, 0, 0}};
        double[][] lock = {{0.248, 1.92, 0.045, 0, 0},
                {0.246, 2.10, 0.050, 0.048, 0.034},
                {0.244, 2.45, 0.055, 0.060, 0.042},
                {0.240, 2.80, 0.045, 0.064, 0.046},
                {0.218, 3.05, 0.010, 0.055, 0.044},
                {0.170, 3.18, -0.020, 0, 0}};
        List<Part> parts = new ArrayList<>();
        parts.add(new Part("hairBack", hair, 0.42f,
                loft(new double[][]{{1.58, 0, -0.155, 0, 0},
                        {1.72, 0, -0.160, 0.235, 0.080},
                        {2.10, 0, -0.165, 0.275, 0.090},
                        {2.55, 0, -0.150, 0.282, 0.100},
                        {2.95, 0, -0.115, 0.265, 0.110},
                        {3.22, 0, -0.060, 0, 0}})
                        .merge(tube(new double[][]{
                                {-0.17, 1.52, -0.15, 0, 0},
                                {-0.185, 1.78, -0.16, 0.055, 0.035},
                                {-0.19, 2.05, -0.165, 0, 0}}))
                        .merge(tube(new double[][]{
                                {0.17, 1.52, -0.15, 0, 0},
                                {0.185, 1.78, -0.16, 0.055, 0.035},
                                {0.19, 2.05, -0.165, 0, 0}}))
                        .finish(), new float[]{0f, 3.0f, -0.12f}));
        parts.add(new Part("hairStrandsBack", hairShadow, 0.58f,
                strand(-0.13, 1.80, 3.05, -0.245, 0.006)
                        .merge(strand(-0.045, 1.72, 3.12, -0.252, 0.006))
                        .merge(strand(0.045, 1.72, 3.12, -0.252, 0.006))
                        .merge(strand(0.13, 1.80, 3.05, -0.245, 0.006))
                        .finish(), new float[]{0f, 3.0f, -0.12f}));
        parts.add(new Part("legL", skin, 0.72f, tube(mirror(leg)), null));
        parts.add(new Part("legR", skin, 0.72f, tube(leg), null));
        parts.add(new Part("bootL", boot, 0.30f,
                tube(mirror(bootRows))
                        .merge(ellipsoid(-0.115, 0.055, 0.095,
                                0.084, 0.052, 0.185, 36, 24))
                        .finish(), null));
        parts.add(new Part("bootR", boot, 0.30f,
                tube(bootRows)
                        .merge(ellipsoid(0.115, 0.055, 0.095,
                                0.084, 0.052, 0.185, 36, 24))
                        .finish(), null));
        parts.add(new Part("shorts", cloth, 0.78f,
                loft(new double[][]{{1.46, 0, 0, 0, 0},
                        {1.52, 0, 0, 0.225, 0.138},
                        {1.66, 0, 0, 0.248, 0.150},
                        {1.80, 0, 0, 0.230, 0.142},
                        {1.90, 0, 0, 0.200, 0.128},
                        {1.94, 0, 0, 0, 0}})
                        .merge(tube(new double[][]{
                                {-0.104, 1.44, 0, 0, 0},
                                {-0.111, 1.52, 0, 0.108, 0.097},
                                {-0.110, 1.66, 0, 0.114, 0.103},
                                {-0.102, 1.76, 0, 0, 0}}))
                        .merge(tube(new double[][]{
                                {0.104, 1.44, 0, 0, 0},
                                {0.111, 1.52, 0, 0.108, 0.097},
                                {0.110, 1.66, 0, 0.114, 0.103},
                                {0.102, 1.76, 0, 0, 0}}))
                        .finish(), null));
        parts.add(new Part("torso", cloth, 0.78f,
                loft(new double[][]{{1.72, 0, 0, 0, 0},
                        {1.80, 0, 0, 0.216, 0.132},
                        {1.96, 0, 0, 0.178, 0.114},
                        {2.08, 0, 0, 0.174, 0.112},
                        {2.22, 0, 0, 0.204, 0.128},
                        {2.36, 0, 0, 0.218, 0.130},
                        {2.46, 0, 0, 0.182, 0.114},
                        {2.54, 0, 0, 0.095, 0.075},
                        {2.57, 0, 0, 0, 0}}), null));
        parts.add(new Part("collar", cloth, 0.78f,
                loft(new double[][]{{2.40, 0, 0, 0, 0},
                        {2.44, 0, 0, 0.098, 0.082},
                        {2.52, 0, 0, 0.090, 0.076},
                        {2.59, 0, 0, 0.084, 0.072},
                        {2.62, 0, 0, 0, 0}}), null));
        parts.add(new Part("seam", seamDark, 0.8f,
                tube(new double[][]{{0, 1.86, 0.118, 0.004, 0.003},
                        {0, 2.15, 0.112, 0.004, 0.003},
                        {0, 2.48, 0.096, 0.004, 0.003}}), null));
        parts.add(new Part("studs", metal, 0.4f,
                ellipsoid(-0.150, 2.40, 0.092, 0.011, 0.011, 0.008, 20, 14)
                        .merge(ellipsoid(0.150, 2.40, 0.092,
                                0.011, 0.011, 0.008, 20, 14))
                        .merge(ellipsoid(-0.158, 2.28, 0.096,
                                0.010, 0.010, 0.007, 20, 14))
                        .merge(ellipsoid(0.158, 2.28, 0.096,
                                0.010, 0.010, 0.007, 20, 14))
                        .merge(ellipsoid(-0.165, 1.86, 0.104,
                                0.010, 0.010, 0.007, 20, 14))
                        .merge(ellipsoid(0.165, 1.86, 0.104,
                                0.010, 0.010, 0.007, 20, 14))
                        .finish(), null));
        parts.add(new Part("armL", skin, 0.72f, tube(mirror(arm)),
                shoulderL));
        parts.add(new Part("armR", skin, 0.72f, tube(arm), shoulderR));
        parts.add(new Part("gloveL", cloth, 0.78f,
                tube(mirror(glove)).merge(tube(mirror(thumb))).finish(),
                shoulderL));
        parts.add(new Part("gloveR", cloth, 0.78f,
                tube(glove).merge(tube(thumb)).finish(), shoulderR));
        parts.add(new Part("neck", skin, 0.72f,
                tube(new double[][]{{0, 2.46, 0, 0, 0},
                        {0, 2.54, 0, 0.056, 0.052},
                        {0, 2.68, 0.005, 0.052, 0.050},
                        {0, 2.74, 0.005, 0, 0}}), null));
        parts.add(new Part("head", skin, 0.72f, headMesh(), neck));
        parts.add(new Part("hairCap", hair, 0.42f, hairCapMesh(), neck));
        parts.add(new Part("hairLockL", hair, 0.42f, tube(mirror(lock)),
                new float[]{-0.248f, 3.0f, 0.05f}));
        parts.add(new Part("hairLockR", hair, 0.42f, tube(lock),
                new float[]{0.248f, 3.0f, 0.05f}));
        parts.add(new Part("hairStrandsFront", hairShadow, 0.58f,
                strand(-0.248, 2.05, 2.95, 0.098, 0.005)
                        .merge(strand(0.248, 2.05, 2.95, 0.098, 0.005))
                        .finish(), neck));
        parts.add(new Part("browL", brow, 0.8f,
                capsule(new double[]{-0.148, 2.958, 0.172},
                        new double[]{-0.032, 2.968, 0.200}, 0.017, 0.015),
                neck));
        parts.add(new Part("browR", brow, 0.8f,
                capsule(new double[]{0.032, 2.968, 0.200},
                        new double[]{0.148, 2.958, 0.172}, 0.015, 0.017),
                neck));
        parts.add(new Part("eyeL", eye, 0.18f,
                ellipsoid(-0.088, 2.872, 0.190, 0.024, 0.032, 0.017,
                        32, 24),
                new float[]{-0.088f, 2.872f, 0.190f}));
        parts.add(new Part("eyeR", eye, 0.18f,
                ellipsoid(0.088, 2.872, 0.190, 0.024, 0.032, 0.017,
                        32, 24),
                new float[]{0.088f, 2.872f, 0.190f}));
        parts.add(new Part("eyeHiL", white, 0.22f,
                ellipsoid(-0.098, 2.889, 0.208, 0.008, 0.011, 0.005,
                        18, 12), neck));
        parts.add(new Part("eyeHiR", white, 0.22f,
                ellipsoid(0.078, 2.889, 0.208, 0.008, 0.011, 0.005,
                        18, 12), neck));
        parts.add(new Part("nose", skin, 0.72f,
                ellipsoid(0, 2.815, 0.196, 0.013, 0.021, 0.016, 24, 18),
                neck));
        parts.add(new Part("mouth", mouth, 0.6f,
                mouthArc(2.738, 0.184, 0.021, 0.0048), neck));
        parts.add(new Part("blushL", pink, 0.9f,
                ellipsoid(-0.136, 2.785, 0.164, 0.034, 0.019, 0.011,
                        24, 18), neck));
        parts.add(new Part("blushR", pink, 0.9f,
                ellipsoid(0.136, 2.785, 0.164, 0.034, 0.019, 0.011,
                        24, 18), neck));
        return parts;
    }

    // ------------------------------------------------------------------
    // Renderer
    // ------------------------------------------------------------------

    private final class ModelRenderer implements GLSurfaceView.Renderer {
        private List<Part> parts;
        private int program;
        private int aPos, aNor, uMvp, uModel, uColor, uRough;
        private float aspect = 0.5f;
        private final float[] proj = new float[16];
        private final float[] view = new float[16];
        private final float[] model = new float[16];
        private final float[] tmp = new float[16];
        private final float[] mvp = new float[16];
        private final float[] partM = new float[16];

        private final String vertexShader =
                "attribute vec3 aPos;\n"
                + "attribute vec3 aNor;\n"
                + "uniform mat4 uMvp;\n"
                + "uniform mat4 uModel;\n"
                + "varying vec3 vNor;\n"
                + "varying vec3 vWorld;\n"
                + "void main() {\n"
                + "  vec4 w = uModel * vec4(aPos, 1.0);\n"
                + "  vWorld = w.xyz;\n"
                + "  vNor = mat3(uModel) * aNor;\n"
                + "  gl_Position = uMvp * vec4(aPos, 1.0);\n"
                + "}\n";
        private final String fragmentShader =
                "precision mediump float;\n"
                + "uniform vec4 uColor;\n"
                + "uniform float uRough;\n"
                + "varying vec3 vNor;\n"
                + "varying vec3 vWorld;\n"
                + "void main() {\n"
                + "  vec3 n = normalize(vNor);\n"
                + "  vec3 l = normalize(vec3(-0.45, 0.75, 0.85));\n"
                + "  vec3 v = normalize(vec3(0.0, 0.35, 4.4) - vWorld);\n"
                + "  float diff = max(dot(n, l), 0.0);\n"
                + "  float wrap = clamp((dot(n, l) + 0.55) / 1.55, 0.0, 1.0);\n"
                + "  vec3 h = normalize(l + v);\n"
                + "  float spec = pow(max(dot(n, h), 0.0),"
                + "      mix(90.0, 9.0, uRough)) * mix(0.55, 0.06, uRough);\n"
                + "  float rim = pow(1.0 - abs(dot(n, v)), 3.0) * 0.20;\n"
                + "  vec3 col = uColor.rgb * (0.40 + 0.68 * wrap)\n"
                + "      + spec + rim * vec3(1.0, 0.72, 0.68);\n"
                + "  gl_FragColor = vec4(col, uColor.a);\n"
                + "}\n";

        @Override
        public void onSurfaceCreated(GL10 gl, EGLConfig config) {
            try {
                program = buildProgram(vertexShader, fragmentShader);
                if (program == 0) {
                    throw new IllegalStateException("shader");
                }
                aPos = GLES20.glGetAttribLocation(program, "aPos");
                aNor = GLES20.glGetAttribLocation(program, "aNor");
                uMvp = GLES20.glGetUniformLocation(program, "uMvp");
                uModel = GLES20.glGetUniformLocation(program, "uModel");
                uColor = GLES20.glGetUniformLocation(program, "uColor");
                uRough = GLES20.glGetUniformLocation(program, "uRough");
                parts = buildParts();
                GLES20.glClearColor(0f, 0f, 0f, 0f);
                GLES20.glEnable(GLES20.GL_DEPTH_TEST);
                GLES20.glEnable(GLES20.GL_BLEND);
                GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA,
                        GLES20.GL_ONE_MINUS_SRC_ALPHA);
            } catch (Throwable t) {
                failed = true;
                post(() -> listener.onFailed());
            }
        }

        @Override
        public void onSurfaceChanged(GL10 gl, int width, int height) {
            GLES20.glViewport(0, 0, width, height);
            aspect = (float) width / Math.max(1, height);
        }

        @Override
        public void onDrawFrame(GL10 gl) {
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT
                    | GLES20.GL_DEPTH_BUFFER_BIT);
            if (failed || parts == null) {
                return;
            }
            long now = SystemClock.uptimeMillis();
            double t = now / 1000.0;

            // Inertia + ease back toward front after release.
            if (!dragging) {
                yawDeg += velYaw;
                pitchDeg = clamp(pitchDeg + velPitch, -32f, 32f);
                velYaw *= 0.92f;
                velPitch *= 0.92f;
                float wrapped = ((yawDeg + 180f) % 360f + 360f) % 360f - 180f;
                yawDeg -= wrapped * 0.012f;
                pitchDeg *= 0.988f;
                zoom += (1f - zoom) * 0.01f;
            }

            float bob = (float) Math.sin(t * 1.25) * 0.045f;
            float breathe = 1f + (float) Math.sin(t * 1.7) * 0.014f;
            float sway = (float) Math.sin(t * 0.7) * 1.8f;
            long bounceElapsed = now - bounceAt;
            float bounce = 0f, jump = 0f, wave = 0f;
            if (bounceElapsed >= 0 && bounceElapsed < 900) {
                double phase = Math.PI * bounceElapsed / 900.0;
                bounce = 0.07f * (float) Math.sin(phase);
                jump = 0.10f * (float) Math.sin(phase);
                wave = (float) Math.sin(bounceElapsed / 900.0
                        * Math.PI * 4) * 28f
                        * (float) Math.sin(phase);
            }
            double blinkCycle = t % 3.9;
            float eyeScale = blinkCycle < 0.15
                    ? 1f - 0.88f * (float) Math.sin(
                            Math.PI * blinkCycle / 0.15)
                    : 1f;
            float headTilt = (float) Math.sin(t * 0.55) * 3.2f;
            float armSway = (float) Math.sin(t * 1.25) * 3.5f;

            // Camera framing (v3.8, kept for the taller v4.1 girl):
            // fit the WHOLE model (0.80 wide incl. hair/arms x 3.27
            // tall, center y 1.635) inside the free area from layout:
            // at most 72% of screen width and 94% of the free
            // height, centered in that area — full body head-to-
            // boots, nothing overlays the character.
            float fovDeg = 38f;
            float camDist = 4.4f;
            float visibleH = 2f * camDist * (float) Math.tan(
                    Math.toRadians(fovDeg / 2f));
            float visibleW = visibleH * aspect;
            float modelW = 0.80f;
            float modelH = 3.27f;
            float freeH = Math.max(0.2f, frameBottom - frameTop);
            float baseScale = Math.min(
                    0.72f * visibleW / modelW,
                    0.94f * freeH * visibleH / modelH);
            baseScale = clamp(baseScale, 0.35f, 0.68f);
            // Screen-fraction center -> world Y (view center y=1.0
            // at z=0; NDC y = 1 - 2*fractionFromTop).
            float centerFrac = (frameTop + frameBottom) / 2f;
            float centerY = 1.0f + (1f - 2f * centerFrac)
                    * visibleH / 2f;
            float feetY = centerY - modelH / 2f * baseScale;

            Matrix.perspectiveM(proj, 0, fovDeg, aspect, 0.1f, 20f);
            Matrix.setLookAtM(view, 0, 0f, 1.15f, camDist,
                    0f, 1.0f, 0f, 0f, 1f, 0f);

            // Whole-character transform: centered in the free area
            // between header and name/status/buttons.
            Matrix.setIdentityM(model, 0);
            Matrix.translateM(model, 0, 0f, centerY + bob + jump, 0f);
            Matrix.rotateM(model, 0, yawDeg, 0f, 1f, 0f);
            Matrix.rotateM(model, 0, pitchDeg, 1f, 0f, 0f);
            Matrix.rotateM(model, 0, sway, 0f, 0f, 1f);
            float s = baseScale * zoom * (breathe + bounce);
            Matrix.scaleM(model, 0, s, s * (breathe + bounce), s);
            Matrix.translateM(model, 0, 0f, -1.635f, 0f);

            GLES20.glUseProgram(program);
            GLES20.glEnableVertexAttribArray(aPos);
            GLES20.glEnableVertexAttribArray(aNor);

            // Soft halo behind the character (v3.8: shrunk from the
            // giant red planet disc of v3.7, alpha halved) + shadow
            // ellipse just under the feet.
            drawDisc(0f, centerY + bob, -0.72f,
                    0.75f * baseScale, 1.72f * baseScale,
                    new float[]{0.85f, 0.22f, 0.24f, 0.08f});
            drawDisc(0f, feetY - 0.04f + bob * 0.4f, 0.02f,
                    0.42f * baseScale, 0.12f * baseScale,
                    new float[]{0f, 0f, 0f, 0.35f});

            for (Part part : parts) {
                Matrix.setIdentityM(partM, 0);
                if (part.pivot != null) {
                    float[] p = part.pivot;
                    Matrix.translateM(partM, 0, p[0], p[1], p[2]);
                    if (part.name.equals("armR")
                            || part.name.equals("gloveR")) {
                        Matrix.rotateM(partM, 0,
                                -armSway - Math.abs(wave) - wave * 0.4f,
                                0f, 0f, 1f);
                        Matrix.rotateM(partM, 0, -wave * 0.55f,
                                1f, 0f, 0f);
                    } else if (part.name.equals("armL")
                            || part.name.equals("gloveL")) {
                        Matrix.rotateM(partM, 0, armSway, 0f, 0f, 1f);
                    } else if (part.name.equals("eyeL")
                            || part.name.equals("eyeR")) {
                        Matrix.rotateM(partM, 0, headTilt, 0f, 0f, 1f);
                        Matrix.scaleM(partM, 0, 1f, eyeScale, 1f);
                    } else if (part.name.startsWith("hair")) {
                        // Long hair sways a beat behind the body.
                        float hairSway = (float) Math.sin(t * 1.25 - 0.7)
                                * 2.2f;
                        Matrix.rotateM(partM, 0,
                                headTilt * 0.7f + hairSway, 0f, 0f, 1f);
                    } else {
                        Matrix.rotateM(partM, 0, headTilt, 0f, 0f, 1f);
                    }
                    Matrix.translateM(partM, 0, -p[0], -p[1], -p[2]);
                }
                Matrix.multiplyMM(tmp, 0, model, 0, partM, 0);
                drawPart(part, tmp);
            }

            GLES20.glDisableVertexAttribArray(aPos);
            GLES20.glDisableVertexAttribArray(aNor);

            if (!firstFrameSent) {
                firstFrameSent = true;
                post(() -> listener.onFirstFrame());
            }
        }

        private void drawPart(Part part, float[] modelM) {
            drawPart(part, modelM, part.color);
        }

        private void drawPart(Part part, float[] modelM, float[] color) {
            Matrix.multiplyMM(tmp, 0, view, 0, modelM, 0);
            Matrix.multiplyMM(mvp, 0, proj, 0, tmp, 0);
            GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0);
            GLES20.glUniformMatrix4fv(uModel, 1, false, modelM, 0);
            GLES20.glUniform4fv(uColor, 1, color, 0);
            GLES20.glUniform1f(uRough, part.roughness);
            GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT,
                    false, 0, part.pos);
            GLES20.glVertexAttribPointer(aNor, 3, GLES20.GL_FLOAT,
                    false, 0, part.nor);
            GLES20.glDrawElements(GLES20.GL_TRIANGLES, part.count,
                    GLES20.GL_UNSIGNED_SHORT, part.idx);
        }

        private Part discPart;

        private void drawDisc(float x, float y, float z,
                              float rx, float ry, float[] color) {
            if (discPart == null) {
                discPart = new Part("disc", color, 1f,
                        ellipsoid(0, 0, 0, 1, 1, 0.02, 40, 8), null);
            }
            float[] m = new float[16];
            Matrix.setIdentityM(m, 0);
            Matrix.translateM(m, 0, x, y, z);
            Matrix.scaleM(m, 0, rx, ry, 1f);
            GLES20.glDepthMask(false);
            drawPart(discPart, m, color);
            GLES20.glDepthMask(true);
        }

        private int buildProgram(String vs, String fs) {
            int v = compile(GLES20.GL_VERTEX_SHADER, vs);
            int f = compile(GLES20.GL_FRAGMENT_SHADER, fs);
            if (v == 0 || f == 0) return 0;
            int p = GLES20.glCreateProgram();
            GLES20.glAttachShader(p, v);
            GLES20.glAttachShader(p, f);
            GLES20.glLinkProgram(p);
            int[] status = new int[1];
            GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, status, 0);
            return status[0] != 0 ? p : 0;
        }

        private int compile(int type, String source) {
            int shader = GLES20.glCreateShader(type);
            GLES20.glShaderSource(shader, source);
            GLES20.glCompileShader(shader);
            int[] status = new int[1];
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS,
                    status, 0);
            return status[0] != 0 ? shader : 0;
        }
    }
}
