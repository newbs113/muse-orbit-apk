package com.musegalaxy.wrapper;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.GLUtils;
import android.opengl.Matrix;
import android.view.GestureDetector;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Random;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * Omega v3.7 (Joe, 2026-12-18): Ruang Hampa becomes a 3D office.
 * Alpha, Beta and Gamma sit at their own desks in the front row,
 * typing at glowing monitors; Omega has a larger executive desk on
 * a raised platform behind them, supervising. Free camera: drag to
 * orbit, pinch to zoom (close-up to whole room), two-finger drag to
 * pan, double-tap to reset, with inertia.
 *
 * Procedural low-poly geometry only (boxes / cylinders / spheres
 * emitted into one dynamic buffer per frame, one lambert+emissive
 * shader); nameplates and the wall sign are canvas textures.
 * Omega APK only; agent Ruang Hampa is unchanged.
 */
final class OfficeSceneView extends GLSurfaceView {

    private final OfficeRenderer renderer;
    private final GestureDetector gestureDetector;
    private final ScaleGestureDetector scaleDetector;

    private float lastX;
    private float lastY;
    private float lastCentroidX;
    private float lastCentroidY;
    private boolean twoFinger;

    OfficeSceneView(Context context) {
        super(context);
        setEGLContextClientVersion(2);
        setPreserveEGLContextOnPause(true);
        renderer = new OfficeRenderer();
        setRenderer(renderer);
        setRenderMode(RENDERMODE_CONTINUOUSLY);
        setContentDescription("Ruang Hampa kantor 3D Omega");

        gestureDetector = new GestureDetector(context,
                new GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onDoubleTap(MotionEvent e) {
                        renderer.resetCamera();
                        performHapticFeedback(
                                HapticFeedbackConstants.VIRTUAL_KEY);
                        return true;
                    }
                });
        scaleDetector = new ScaleGestureDetector(context,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(ScaleGestureDetector d) {
                        renderer.zoomBy(d.getScaleFactor());
                        return true;
                    }
                });
    }

    void startRendering() {
        onResume();
        setRenderMode(RENDERMODE_CONTINUOUSLY);
    }

    void stopRendering() {
        setRenderMode(RENDERMODE_WHEN_DIRTY);
        onPause();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        scaleDetector.onTouchEvent(event);
        gestureDetector.onTouchEvent(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastX = event.getX();
                lastY = event.getY();
                twoFinger = false;
                renderer.touching = true;
                renderer.cancelReset();
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (event.getPointerCount() == 2) {
                    twoFinger = true;
                    lastCentroidX = centroidX(event);
                    lastCentroidY = centroidY(event);
                }
                break;
            case MotionEvent.ACTION_MOVE:
                if (event.getPointerCount() >= 2) {
                    float cx = centroidX(event);
                    float cy = centroidY(event);
                    if (twoFinger) {
                        renderer.panBy(cx - lastCentroidX,
                                cy - lastCentroidY, getHeight());
                    }
                    lastCentroidX = cx;
                    lastCentroidY = cy;
                    twoFinger = true;
                } else if (!twoFinger) {
                    float dx = event.getX() - lastX;
                    float dy = event.getY() - lastY;
                    renderer.orbitBy(dx, dy);
                    lastX = event.getX();
                    lastY = event.getY();
                }
                break;
            case MotionEvent.ACTION_POINTER_UP:
                // Back to one finger: re-anchor so the orbit does
                // not jump; keep twoFinger until all fingers lift.
                int idx = event.getActionIndex();
                int other = idx == 0 ? 1 : 0;
                if (event.getPointerCount() > other) {
                    lastX = event.getX(other);
                    lastY = event.getY(other);
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                twoFinger = false;
                renderer.touching = false;
                break;
            default:
                break;
        }
        return true;
    }

    private static float centroidX(MotionEvent e) {
        float sum = 0f;
        for (int i = 0; i < e.getPointerCount(); i++) {
            sum += e.getX(i);
        }
        return sum / e.getPointerCount();
    }

    private static float centroidY(MotionEvent e) {
        float sum = 0f;
        for (int i = 0; i < e.getPointerCount(); i++) {
            sum += e.getY(i);
        }
        return sum / e.getPointerCount();
    }

    // ==================================================================
    // Renderer
    // ==================================================================

    private static final class OfficeRenderer
            implements GLSurfaceView.Renderer {

        private static final String VERT =
                "uniform mat4 uMVP;\n"
                + "attribute vec3 aPos;\n"
                + "attribute vec3 aNormal;\n"
                + "attribute vec3 aColor;\n"
                + "attribute float aEmissive;\n"
                + "attribute vec2 aUV;\n"
                + "varying vec3 vColor;\n"
                + "varying vec3 vNormal;\n"
                + "varying float vEmissive;\n"
                + "varying vec2 vUV;\n"
                + "void main(){\n"
                + "  gl_Position = uMVP * vec4(aPos, 1.0);\n"
                + "  vColor = aColor;\n"
                + "  vNormal = aNormal;\n"
                + "  vEmissive = aEmissive;\n"
                + "  vUV = aUV;\n"
                + "}\n";
        private static final String FRAG =
                "precision mediump float;\n"
                + "uniform sampler2D uTex;\n"
                + "uniform float uTexMix;\n"
                + "varying vec3 vColor;\n"
                + "varying vec3 vNormal;\n"
                + "varying float vEmissive;\n"
                + "varying vec2 vUV;\n"
                + "void main(){\n"
                + "  vec3 n = normalize(vNormal);\n"
                + "  vec3 l1 = normalize(vec3(0.35, 0.85, 0.55));\n"
                + "  vec3 l2 = normalize(vec3(-0.6, 0.3, -0.4));\n"
                + "  float diff = max(dot(n, l1), 0.0) * 0.85\n"
                + "      + max(dot(n, l2), 0.0) * 0.25;\n"
                + "  vec3 lit = vColor * (0.38 + diff);\n"
                + "  vec3 col = mix(lit, vColor * 1.25, vEmissive);\n"
                + "  vec4 tex = texture2D(uTex, vUV);\n"
                + "  col = mix(col, tex.rgb, uTexMix);\n"
                + "  float alpha = mix(1.0, tex.a, uTexMix);\n"
                + "  gl_FragColor = vec4(col, alpha);\n"
                + "}\n";

        // Camera defaults: in front of the agents, looking past
        // them to Omega's raised desk and the back wall.
        private static final float DEF_YAW = 0f;
        private static final float DEF_PITCH = 0.30f;
        private static final float DEF_DIST = 15.5f;
        private static final float[] DEF_TARGET = {0f, 1.35f, -1.9f};

        volatile boolean touching;

        private float yaw = DEF_YAW;
        private float pitch = DEF_PITCH;
        private float dist = DEF_DIST;
        private final float[] target = DEF_TARGET.clone();
        private float velYaw;
        private float velPitch;
        private boolean resetting;

        private int program;
        private int aPos;
        private int aNormal;
        private int aColor;
        private int aEmissive;
        private int aUV;
        private int uMVP;
        private int uTexMix;
        private int aspectW = 1;
        private int aspectH = 1;
        private long lastFrameMs;

        private final Mesh mesh = new Mesh();
        private final float[] proj = new float[16];
        private final float[] view = new float[16];
        private final float[] mvp = new float[16];
        // Camera basis for billboards, refreshed each frame.
        private final float[] camRight = {1f, 0f, 0f};
        private final float[] camUp = {0f, 1f, 0f};

        private int texAlpha;
        private int texBeta;
        private int texGamma;
        private int texOmega;
        private int texSign;

        void orbitBy(float dxPx, float dyPx) {
            float dyaw = -dxPx * 0.0052f;
            float dpitch = dyPx * 0.0042f;
            yaw += dyaw;
            pitch = clamp(pitch + dpitch, -0.14f, 1.48f);
            velYaw = dyaw;
            velPitch = dpitch;
        }

        void zoomBy(float factor) {
            if (factor > 0f) {
                dist = clamp(dist / factor, 2.0f, 26f);
            }
        }

        void panBy(float dxPx, float dyPx, int viewHeightPx) {
            // Move the target along camera right/up so the scene
            // follows the fingers; scale with distance.
            float scale = dist * 1.6f / Math.max(1, viewHeightPx);
            for (int i = 0; i < 3; i++) {
                target[i] += (-dxPx * camRight[i]
                        + dyPx * camUp[i]) * scale;
            }
            target[0] = clamp(target[0], -7.5f, 7.5f);
            target[1] = clamp(target[1], 0.1f, 5.5f);
            target[2] = clamp(target[2], -6.5f, 4.5f);
        }

        void resetCamera() {
            resetting = true;
            velYaw = 0f;
            velPitch = 0f;
        }

        void cancelReset() {
            resetting = false;
        }

        @Override
        public void onSurfaceCreated(GL10 gl, EGLConfig config) {
            GLES20.glClearColor(0.012f, 0.014f, 0.035f, 1f);
            GLES20.glEnable(GLES20.GL_DEPTH_TEST);
            GLES20.glEnable(GLES20.GL_BLEND);
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA,
                    GLES20.GL_ONE_MINUS_SRC_ALPHA);
            program = buildProgram(VERT, FRAG);
            aPos = GLES20.glGetAttribLocation(program, "aPos");
            aNormal = GLES20.glGetAttribLocation(program, "aNormal");
            aColor = GLES20.glGetAttribLocation(program, "aColor");
            aEmissive = GLES20.glGetAttribLocation(program, "aEmissive");
            aUV = GLES20.glGetAttribLocation(program, "aUV");
            uMVP = GLES20.glGetUniformLocation(program, "uMVP");
            uTexMix = GLES20.glGetUniformLocation(program, "uTexMix");
            int uTex = GLES20.glGetUniformLocation(program, "uTex");
            GLES20.glUseProgram(program);
            GLES20.glUniform1i(uTex, 0);

            texAlpha = makeTextTexture("ALPHA", 0xFFFF5252, 512, 128);
            texBeta = makeTextTexture("BETA", 0xFF448AFF, 512, 128);
            texGamma = makeTextTexture("GAMMA", 0xFF00E5A0, 512, 128);
            texOmega = makeTextTexture("OMEGA", 0xFFFFD54F, 512, 128);
            texSign = makeTextTexture("MUSE GALAXY", 0xFFB3E5FC,
                    1024, 160);
            lastFrameMs = 0L;
        }

        @Override
        public void onSurfaceChanged(GL10 gl, int width, int height) {
            aspectW = Math.max(1, width);
            aspectH = Math.max(1, height);
            GLES20.glViewport(0, 0, width, height);
        }

        @Override
        public void onDrawFrame(GL10 gl) {
            long now = System.currentTimeMillis();
            float dt = lastFrameMs == 0L ? 0.016f
                    : Math.min(0.05f, (now - lastFrameMs) / 1000f);
            lastFrameMs = now;
            double t = now / 1000.0;

            if (resetting) {
                float k = Math.min(1f, dt * 5f);
                yaw += (DEF_YAW - yaw) * k;
                pitch += (DEF_PITCH - pitch) * k;
                dist += (DEF_DIST - dist) * k;
                for (int i = 0; i < 3; i++) {
                    target[i] += (DEF_TARGET[i] - target[i]) * k;
                }
                if (Math.abs(dist - DEF_DIST) < 0.02f
                        && Math.abs(yaw - DEF_YAW) < 0.005f) {
                    resetting = false;
                }
            } else if (!touching) {
                // Inertia: keep orbiting, decaying.
                yaw += velYaw;
                pitch = clamp(pitch + velPitch, -0.14f, 1.48f);
                float decay = (float) Math.pow(0.92, dt * 60.0);
                velYaw *= decay;
                velPitch *= decay;
            }

            float aspect = aspectW / (float) aspectH;
            Matrix.perspectiveM(proj, 0, 60f, aspect, 0.08f, 90f);
            float cp = (float) Math.cos(pitch);
            float eyeX = target[0]
                    + dist * (float) Math.sin(yaw) * cp;
            float eyeY = target[1] + dist * (float) Math.sin(pitch);
            float eyeZ = target[2]
                    + dist * (float) Math.cos(yaw) * cp;
            Matrix.setLookAtM(view, 0, eyeX, eyeY, eyeZ,
                    target[0], target[1], target[2], 0f, 1f, 0f);
            Matrix.multiplyMM(mvp, 0, proj, 0, view, 0);
            // Camera right/up are the rows of the view rotation.
            camRight[0] = view[0];
            camRight[1] = view[4];
            camRight[2] = view[8];
            camUp[0] = view[1];
            camUp[1] = view[5];
            camUp[2] = view[9];

            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT
                    | GLES20.GL_DEPTH_BUFFER_BIT);
            GLES20.glUseProgram(program);
            GLES20.glUniformMatrix4fv(uMVP, 1, false, mvp, 0);

            mesh.reset();
            buildScene(t);
            drawMesh(0f);

            // Textured billboards/sign on top of the opaque pass.
            GLES20.glDepthMask(false);
            drawBillboard(texSign, 0f, 5.62f, -6.32f, 5.6f, 0.88f,
                    false);
            drawBillboard(texAlpha, -3.05f, 2.86f, -0.55f,
                    1.25f, 0.31f, true);
            drawBillboard(texBeta, 0f, 2.86f, -0.55f,
                    1.25f, 0.31f, true);
            drawBillboard(texGamma, 3.05f, 2.86f, -0.55f,
                    1.25f, 0.31f, true);
            drawBillboard(texOmega, 0f, 3.62f, -4.35f,
                    1.6f, 0.4f, true);
            GLES20.glDepthMask(true);
        }

        private void drawMesh(float texMix) {
            FloatBuffer buf = mesh.buffer();
            int stride = Mesh.FLOATS_PER_VERTEX * 4;
            GLES20.glUniform1f(uTexMix, texMix);
            buf.position(0);
            GLES20.glEnableVertexAttribArray(aPos);
            GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT,
                    false, stride, buf);
            buf.position(3);
            GLES20.glEnableVertexAttribArray(aNormal);
            GLES20.glVertexAttribPointer(aNormal, 3, GLES20.GL_FLOAT,
                    false, stride, buf);
            buf.position(6);
            GLES20.glEnableVertexAttribArray(aColor);
            GLES20.glVertexAttribPointer(aColor, 3, GLES20.GL_FLOAT,
                    false, stride, buf);
            buf.position(9);
            GLES20.glEnableVertexAttribArray(aEmissive);
            GLES20.glVertexAttribPointer(aEmissive, 1, GLES20.GL_FLOAT,
                    false, stride, buf);
            buf.position(10);
            GLES20.glEnableVertexAttribArray(aUV);
            GLES20.glVertexAttribPointer(aUV, 2, GLES20.GL_FLOAT,
                    false, stride, buf);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0,
                    mesh.vertexCount());
        }

        private void drawBillboard(int texture, float cx, float cy,
                                   float cz, float w, float h,
                                   boolean billboard) {
            mesh.reset();
            float[] r = billboard ? camRight
                    : new float[]{1f, 0f, 0f};
            float[] u = billboard ? camUp : new float[]{0f, 1f, 0f};
            float hw = w / 2f;
            float hh = h / 2f;
            float[][] corners = new float[4][3];
            float[][] uvs = {{0f, 1f}, {1f, 1f}, {1f, 0f}, {0f, 0f}};
            int[][] signs = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
            for (int i = 0; i < 4; i++) {
                for (int a = 0; a < 3; a++) {
                    corners[i][a] = (a == 0 ? cx : a == 1 ? cy : cz)
                            + signs[i][0] * hw * r[a]
                            + signs[i][1] * hh * u[a];
                }
            }
            float[] white = {1f, 1f, 1f};
            float[] n = {0f, 0f, 1f};
            mesh.triUV(corners[0], corners[1], corners[2], n, white,
                    uvs[0], uvs[1], uvs[2]);
            mesh.triUV(corners[0], corners[2], corners[3], n, white,
                    uvs[0], uvs[2], uvs[3]);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture);
            drawMesh(1f);
        }

        private static int buildProgram(String vert, String frag) {
            int vs = compile(GLES20.GL_VERTEX_SHADER, vert);
            int fs = compile(GLES20.GL_FRAGMENT_SHADER, frag);
            int p = GLES20.glCreateProgram();
            GLES20.glAttachShader(p, vs);
            GLES20.glAttachShader(p, fs);
            GLES20.glLinkProgram(p);
            return p;
        }

        private static int compile(int type, String source) {
            int shader = GLES20.glCreateShader(type);
            GLES20.glShaderSource(shader, source);
            GLES20.glCompileShader(shader);
            return shader;
        }

        private static int makeTextTexture(String text, int color,
                                           int w, int h) {
            Bitmap bmp = Bitmap.createBitmap(w, h,
                    Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setColor(Color.argb(205, 8, 10, 24));
            canvas.drawRoundRect(new RectF(4, 4, w - 4, h - 4),
                    h * 0.32f, h * 0.32f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5f);
            paint.setColor(color);
            canvas.drawRoundRect(new RectF(6, 6, w - 6, h - 6),
                    h * 0.32f, h * 0.32f, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setTypeface(Typeface.create("sans-serif-medium",
                    Typeface.BOLD));
            paint.setLetterSpacing(0.18f);
            paint.setTextAlign(Paint.Align.CENTER);
            float size = h * 0.46f;
            paint.setTextSize(size);
            while (paint.measureText(text) > w * 0.86f && size > 10f) {
                size -= 4f;
                paint.setTextSize(size);
            }
            paint.setShadowLayer(14f, 0f, 0f, color);
            canvas.drawText(text, w / 2f,
                    h / 2f - (paint.descent() + paint.ascent()) / 2f,
                    paint);
            int[] tex = new int[1];
            GLES20.glGenTextures(1, tex, 0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex[0]);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,
                    GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,
                    GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,
                    GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,
                    GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0);
            bmp.recycle();
            return tex[0];
        }

        private static float clamp(float v, float lo, float hi) {
            return Math.max(lo, Math.min(hi, v));
        }

        // ----------------------------------------------------------
        // Scene construction (all procedural, rebuilt each frame so
        // typing / screens / particles animate)
        // ----------------------------------------------------------

        private static float[] c(int rgb) {
            return new float[]{((rgb >> 16) & 0xFF) / 255f,
                    ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f};
        }

        private static float[] scale(float[] col, float k) {
            return new float[]{col[0] * k, col[1] * k, col[2] * k};
        }

        private void buildScene(double t) {
            // Palette
            float[] floor = c(0x1B1E30);
            float[] floorLine = c(0x262B47);
            float[] wall = c(0x141830);
            float[] wallPanel = c(0x1D2242);
            float[] deskTop = c(0x3A2E3F);
            float[] deskBody = c(0x232038);
            float[] darkMetal = c(0x11131F);
            float[] chairCol = c(0x1E2238);

            // Floor + plank lines
            mesh.box(0f, -0.06f, -0.5f, 9f, 0.06f, 6.5f, floor, 0f);
            for (int i = -4; i <= 4; i++) {
                mesh.box(i * 2f, 0.005f, -0.5f, 0.03f, 0.006f, 6.5f,
                        floorLine, 0f);
            }
            // Rug under the agent row
            mesh.box(0f, 0.015f, 0.55f, 5.6f, 0.015f, 1.9f,
                    c(0x2A1E3E), 0f);
            mesh.box(0f, 0.02f, 0.55f, 5.25f, 0.008f, 1.6f,
                    c(0x35264E), 0f);

            // Back + side walls
            mesh.box(0f, 3f, -6.6f, 9f, 3.1f, 0.15f, wall, 0f);
            mesh.box(-8.6f, 3f, -0.5f, 0.15f, 3.1f, 6.5f, wall, 0f);
            mesh.box(8.6f, 3f, -0.5f, 0.15f, 3.1f, 6.5f, wall, 0f);
            // Wall panels + LED strip
            for (int i = -3; i <= 3; i++) {
                if (i == 0) {
                    continue;
                }
                mesh.box(i * 2.3f, 1.15f, -6.43f, 0.95f, 1.05f, 0.03f,
                        wallPanel, 0f);
            }
            float ledPulse = 0.75f + 0.25f
                    * (float) Math.sin(t * 1.7);
            mesh.box(0f, 6.02f, -6.42f, 8.4f, 0.035f, 0.03f,
                    scale(c(0x4FC3F7), ledPulse), 1f);
            mesh.box(-8.42f, 6.02f, -0.5f, 0.03f, 0.035f, 6.2f,
                    scale(c(0x7E57C2), ledPulse), 1f);
            mesh.box(8.42f, 6.02f, -0.5f, 0.03f, 0.035f, 6.2f,
                    scale(c(0x26A69A), ledPulse), 1f);

            buildWindow(t);

            // Omega's raised platform + steps
            mesh.box(0f, 0.18f, -4.15f, 3.5f, 0.18f, 1.75f,
                    c(0x252040), 0f);
            mesh.box(0f, 0.375f, -4.15f, 3.5f, 0.02f, 1.75f,
                    c(0x3D3260), 0f);
            mesh.box(0f, 0.09f, -2.18f, 1.5f, 0.09f, 0.24f,
                    c(0x2C2547), 0f);
            // Gold edge light on the platform front
            mesh.box(0f, 0.34f, -2.39f, 3.5f, 0.025f, 0.02f,
                    scale(c(0xFFD54F), 0.8f + 0.2f
                            * (float) Math.sin(t * 2.2)), 1f);

            // Shelves with books on both side walls
            buildShelf(-8.05f, -3.4f, (float) Math.PI / 2f, 11);
            buildShelf(8.05f, -3.4f, -(float) Math.PI / 2f, 23);
            // Plants in the corners
            buildPlant(-7.4f, -5.5f, 1.25f);
            buildPlant(7.4f, -5.5f, 1.1f);
            buildPlant(-7.6f, 2.6f, 0.95f);
            buildPlant(7.6f, 2.6f, 1.05f);
            // Floor lamps flanking the platform
            buildFloorLamp(-4.6f, -3.2f, c(0xFFB74D), t);
            buildFloorLamp(4.6f, -3.2f, c(0xFFB74D), t + 2.0);
            // Hanging lamps over the agent row
            for (int i = -1; i <= 1; i++) {
                float x = i * 3.05f;
                mesh.cylinder(x, 5.6f, -0.45f, 0.02f, 0.85f,
                        darkMetal, 0f, 0f, 6);
                mesh.cone(x, 5.05f, -0.45f, 0.42f, 0.34f,
                        c(0x2A2E4A), true);
                mesh.sphere(x, 4.88f, -0.45f, 0.13f, 0.13f, 0.13f,
                        scale(c(0xFFE0B2),
                                0.9f + 0.1f * (float) Math.sin(
                                        t * 3.0 + i)), 1f);
            }
            // Wall clock
            mesh.cylinder(-6.9f, 4.6f, -6.4f, 0.42f, 0.05f,
                    c(0xE8EAF6), 0f, (float) Math.PI / 2f, 20);
            double clockA = t * 0.5;
            mesh.box(-6.9f + 0.16f * (float) Math.sin(clockA),
                    4.6f + 0.16f * (float) Math.cos(clockA), -6.36f,
                    0.025f, 0.17f, 0.012f, c(0x263238),
                    0f, 0f, (float) -clockA, 0f);
            // Whiteboard with chart bars (right wall)
            mesh.box(8.4f, 3.1f, 0.8f, 0.04f, 1.05f, 1.7f,
                    c(0xECEFF1), 0f);
            int[] barCols = {0xEF5350, 0x42A5F5, 0x26A69A, 0xFFCA28};
            for (int i = 0; i < 4; i++) {
                float bh = 0.35f + 0.16f * i
                        + 0.05f * (float) Math.sin(t * 1.3 + i * 1.7);
                mesh.box(8.36f, 2.35f + bh / 2f, 0.05f + i * 0.5f,
                        0.015f, bh / 2f, 0.14f, c(barCols[i]), 1f);
            }

            // Ambient dust particles drifting
            Random rnd = new Random(777L);
            for (int i = 0; i < 70; i++) {
                float px = (rnd.nextFloat() - 0.5f) * 15f;
                float py = 0.4f + rnd.nextFloat() * 5f;
                float pz = -6f + rnd.nextFloat() * 10f;
                float drift = (float) Math.sin(t * 0.35 + i * 1.31)
                        * 0.25f;
                float tw = 0.35f + 0.65f * (0.5f + 0.5f
                        * (float) Math.sin(t * 1.4 + i * 2.17));
                mesh.box(px + drift, py
                                + 0.15f * (float) Math.cos(t * 0.3 + i),
                        pz, 0.022f, 0.022f, 0.022f,
                        scale(c(0xB3E5FC), tw), 1f);
            }

            // ---- Front row: Alpha / Beta / Gamma ----
            buildWorkstation(-3.05f, c(0xE53935), 0, t);
            buildWorkstation(0f, c(0x1E88E5), 1, t);
            buildWorkstation(3.05f, c(0x00A86B), 2, t);

            // ---- Omega executive desk behind, elevated ----
            buildOmegaDesk(t, deskTop, deskBody, chairCol);
        }

        private void buildWindow(double t) {
            // Starfield window on the back wall, behind Omega.
            mesh.box(0f, 3.85f, -6.44f, 5.4f, 1.55f, 0.04f,
                    c(0x060B26), 0.55f);
            Random rnd = new Random(4242L);
            for (int i = 0; i < 90; i++) {
                float sx = (rnd.nextFloat() - 0.5f) * 10.4f;
                float sy = 2.45f + rnd.nextFloat() * 2.8f;
                float tw = 0.4f + 0.6f * (0.5f + 0.5f
                        * (float) Math.sin(t * 2.0 + i * 1.93));
                float r = 0.018f + rnd.nextFloat() * 0.02f;
                mesh.box(sx, sy, -6.4f, r, r, 0.01f,
                        scale(c(0xE3F2FD), tw), 1f);
            }
            // Moon
            mesh.sphere(4.15f, 4.75f, -6.4f, 0.34f, 0.34f, 0.03f,
                    c(0xFFF8E1), 1f);
            mesh.sphere(4.02f, 4.86f, -6.38f, 0.07f, 0.07f, 0.02f,
                    c(0xE8DFC8), 1f);
            // Distant planet with ring
            mesh.sphere(-4.3f, 3.1f, -6.4f, 0.42f, 0.42f, 0.03f,
                    c(0x5E35B1), 0.8f);
            mesh.box(-4.3f, 3.1f, -6.39f, 0.78f, 0.035f, 0.015f,
                    c(0xB39DDB), 0f, 0f, -0.32f, 0.8f);
            // Window frame + mullions
            float[] frame = c(0x2A2E4A);
            mesh.box(0f, 5.44f, -6.4f, 5.55f, 0.07f, 0.06f, frame, 0f);
            mesh.box(0f, 2.26f, -6.4f, 5.55f, 0.07f, 0.06f, frame, 0f);
            mesh.box(-5.52f, 3.85f, -6.4f, 0.07f, 1.62f, 0.06f,
                    frame, 0f);
            mesh.box(5.52f, 3.85f, -6.4f, 0.07f, 1.62f, 0.06f,
                    frame, 0f);
            for (int i = -2; i <= 2; i++) {
                if (i != 0) {
                    mesh.box(i * 2.2f, 3.85f, -6.41f, 0.035f, 1.55f,
                            0.04f, frame, 0f);
                }
            }
            mesh.box(0f, 3.85f, -6.41f, 5.4f, 0.035f, 0.04f, frame, 0f);
        }

        private void buildShelf(float x, float z, float yaw, int seed) {
            float[] wood = c(0x33261F);
            // Uprights + 4 shelves, books with varied colors/heights.
            for (int s = 0; s < 4; s++) {
                float y = 0.55f + s * 0.95f;
                localBox(x, y, z, yaw, 0f, 0f, 0f, 1.15f, 0.045f,
                        0.34f, wood, 0f);
                Random rnd = new Random(seed * 100L + s);
                float bx = -1.02f;
                while (bx < 0.95f) {
                    float bw = 0.09f + rnd.nextFloat() * 0.09f;
                    float bh = 0.5f + rnd.nextFloat() * 0.3f;
                    int[] palette = {0xC62828, 0x1565C0, 0x2E7D32,
                            0xF9A825, 0x6A1B9A, 0x00838F, 0xAD1457,
                            0xEF6C00};
                    float[] col = c(palette[rnd.nextInt(
                            palette.length)]);
                    if (rnd.nextFloat() < 0.12f) {
                        bx += 0.22f; // gap
                        continue;
                    }
                    localBox(x, y + 0.045f + bh / 2f, z, yaw,
                            bx + bw / 2f, 0f, 0f, bw / 2f, bh / 2f,
                            0.24f, col, 0f);
                    bx += bw + 0.015f;
                }
            }
            localBox(x, 2.05f, z, yaw, -1.18f, 0f, 0f, 0.05f, 2.05f,
                    0.36f, wood, 0f);
            localBox(x, 2.05f, z, yaw, 1.18f, 0f, 0f, 0.05f, 2.05f,
                    0.36f, wood, 0f);
            localBox(x, 4.12f, z, yaw, 0f, 0f, 0f, 1.22f, 0.05f,
                    0.36f, wood, 0f);
        }

        /** Box placed in a yaw-rotated local frame at (ox,oz). */
        private void localBox(float ox, float y, float oz, float yaw,
                              float lx, float ly, float lz,
                              float hx, float hy, float hz,
                              float[] col, float emissive) {
            float cos = (float) Math.cos(yaw);
            float sin = (float) Math.sin(yaw);
            float wx = ox + lx * cos + lz * sin;
            float wz = oz - lx * sin + lz * cos;
            mesh.box(wx, y + ly, wz, hx, hy, hz, col, yaw, 0f, 0f,
                    emissive);
        }

        private void buildPlant(float x, float z, float s) {
            mesh.cylinder(x, 0.3f * s, z, 0.34f * s, 0.3f * s,
                    c(0x6D4C41), 0f, 0f, 10);
            mesh.cylinder(x, 0.85f * s, z, 0.05f * s, 0.3f * s,
                    c(0x4E342E), 0f, 0f, 6);
            float[] leaf = c(0x2E7D32);
            float[] leaf2 = c(0x43A047);
            mesh.sphere(x, 1.45f * s, z, 0.52f * s, 0.62f * s,
                    0.52f * s, leaf, 0f);
            mesh.sphere(x - 0.38f * s, 1.15f * s, z + 0.15f * s,
                    0.34f * s, 0.4f * s, 0.34f * s, leaf2, 0f);
            mesh.sphere(x + 0.38f * s, 1.2f * s, z - 0.12f * s,
                    0.36f * s, 0.44f * s, 0.36f * s, leaf2, 0f);
            mesh.sphere(x + 0.1f * s, 1.95f * s, z,
                    0.3f * s, 0.36f * s, 0.3f * s, leaf, 0f);
        }

        private void buildFloorLamp(float x, float z, float[] glow,
                                    double t) {
            mesh.cylinder(x, 0.04f, z, 0.3f, 0.04f, c(0x11131F),
                    0f, 0f, 12);
            mesh.cylinder(x, 1.05f, z, 0.035f, 1.0f, c(0x263238),
                    0f, 0f, 8);
            mesh.cone(x, 2.2f, z, 0.42f, 0.45f, c(0x37474F), true);
            float pulse = 0.88f + 0.12f * (float) Math.sin(t * 2.6);
            mesh.sphere(x, 2.02f, z, 0.17f, 0.17f, 0.17f,
                    scale(glow, pulse), 1f);
        }

        // ----------------------------------------------------------
        // Workstations
        // ----------------------------------------------------------

        private void buildWorkstation(float x, float[] accent,
                                      int who, double t) {
            float deskZ = -0.45f;
            // Desk: top, side panels, accent edge strip
            mesh.box(x, 1.04f, deskZ, 1.25f, 0.05f, 0.55f,
                    c(0x3A2E3F), 0f);
            mesh.box(x - 1.16f, 0.5f, deskZ, 0.05f, 0.5f, 0.5f,
                    c(0x232038), 0f);
            mesh.box(x + 1.16f, 0.5f, deskZ, 0.05f, 0.5f, 0.5f,
                    c(0x232038), 0f);
            mesh.box(x, 1.005f, deskZ + 0.56f, 1.25f, 0.02f, 0.015f,
                    scale(accent, 0.95f), 1f);
            // PC tower with glowing fan ring under the desk
            mesh.box(x + 0.92f, 0.42f, deskZ - 0.18f, 0.19f, 0.42f,
                    0.42f, c(0x141624), 0f);
            mesh.cylinder(x + 0.92f, 0.52f, deskZ + 0.25f, 0.13f,
                    0.015f, scale(accent,
                            0.7f + 0.3f * (float) Math.sin(t * 4 + who)),
                    0f, (float) Math.PI / 2f, 16);

            // Monitor (screen faces +z, toward agent and camera)
            buildMonitor(x - 0.18f, 1.62f, deskZ - 0.32f, 0.06f,
                    1.15f, 0.68f, accent, who * 7 + 1, t, true);
            // Second smaller side monitor, angled
            buildMonitor(x + 0.78f, 1.55f, deskZ - 0.22f, -0.5f,
                    0.72f, 0.5f, accent, who * 7 + 3, t, true);
            // Keyboard + mouse
            mesh.box(x - 0.15f, 1.105f, deskZ + 0.28f, 0.52f, 0.025f,
                    0.19f, c(0x1A1C2C), 0f);
            for (int r = 0; r < 3; r++) {
                for (int k = 0; k < 9; k++) {
                    float lit = ((k + r * 3 + (int) (t * 6) + who)
                            % 7 == 0) ? 1f : 0f;
                    mesh.box(x - 0.58f + k * 0.108f, 1.135f,
                            deskZ + 0.17f + r * 0.11f, 0.042f, 0.012f,
                            0.042f, lit > 0 ? scale(accent, 0.9f)
                                    : c(0x2E3350), lit);
                }
            }
            mesh.sphere(x + 0.52f, 1.12f, deskZ + 0.28f, 0.07f,
                    0.035f, 0.1f, c(0x23263E), 0f);
            // Mug in accent color + desk lamp
            mesh.cylinder(x - 0.95f, 1.17f, deskZ + 0.22f, 0.075f,
                    0.08f, accent, 0f, 0f, 12);
            mesh.cylinder(x - 1.05f, 1.32f, deskZ - 0.3f, 0.025f,
                    0.24f, c(0x263238), 0f, 0f, 8);
            mesh.cone(x - 0.98f, 1.6f, deskZ - 0.22f, 0.14f, 0.15f,
                    c(0x37474F), true);
            mesh.sphere(x - 0.98f, 1.53f, deskZ - 0.22f, 0.06f,
                    0.06f, 0.06f, c(0xFFE0B2), 1f);
            // Papers + phone
            mesh.boxYaw(x + 0.35f, 1.1f, deskZ + 0.42f, 0.2f, 0.008f,
                    0.28f, c(0xECEFF1), 0.3f);
            mesh.boxYaw(x - 0.72f, 1.105f, deskZ + 0.45f, 0.09f, 0.012f,
                    0.18f, c(0x0D1020), -0.2f);
            mesh.box(x - 0.72f, 1.12f, deskZ + 0.45f, 0.075f, 0.004f,
                    0.16f, scale(accent, 0.55f), -0.2f, 0f, 0f, 1f);

            buildChair(x, 0.42f, 0f, accent, 0f);
            buildFigure(x, 0.42f, 0f, 0f, 1f, who, accent, t);
            // Green status dot above the nameplate
            float pulse = 0.75f + 0.25f
                    * (float) Math.sin(t * 3.2 + who * 2.1);
            mesh.sphere(x + 0.72f, 2.86f, -0.55f, 0.055f, 0.055f,
                    0.055f, scale(c(0x00E676), pulse), 1f);
        }

        private void buildOmegaDesk(double t, float[] deskTop,
                                    float[] deskBody, float[] chairCol) {
            float baseY = 0.39f;
            float deskZ = -3.85f;
            // Executive desk: wider, gold trim
            mesh.box(0f, baseY + 1.02f, deskZ, 1.95f, 0.06f, 0.62f,
                    deskTop, 0f);
            mesh.box(-1.82f, baseY + 0.5f, deskZ, 0.07f, 0.5f, 0.55f,
                    deskBody, 0f);
            mesh.box(1.82f, baseY + 0.5f, deskZ, 0.07f, 0.5f, 0.55f,
                    deskBody, 0f);
            mesh.box(0f, baseY + 0.55f, deskZ - 0.52f, 1.8f, 0.42f,
                    0.05f, c(0x1B1830), 0f);
            mesh.box(0f, baseY + 0.985f, deskZ + 0.63f, 1.95f, 0.02f,
                    0.015f, c(0xFFD54F), 1f);
            // Omega emblem disc on the desk front
            mesh.cylinder(0f, baseY + 0.55f, deskZ + 0.56f, 0.3f,
                    0.03f, c(0x14101F), 0f, (float) Math.PI / 2f, 24);
            mesh.cylinder(0f, baseY + 0.55f, deskZ + 0.58f, 0.22f,
                    0.015f, scale(c(0xFFD54F),
                            0.75f + 0.25f * (float) Math.sin(t * 2.0)),
                    0f, (float) Math.PI / 2f, 24);
            // Triple monitor array (screens face Omega, -z)
            buildMonitor(0f, baseY + 1.68f, deskZ - 0.28f,
                    (float) Math.PI, 1.3f, 0.76f, c(0xFFD54F), 31, t,
                    false);
            buildMonitor(-1.32f, baseY + 1.62f, deskZ - 0.1f,
                    (float) Math.PI - 0.55f, 0.95f, 0.62f,
                    c(0xFFD54F), 37, t, false);
            buildMonitor(1.32f, baseY + 1.62f, deskZ - 0.1f,
                    (float) Math.PI + 0.55f, 0.95f, 0.62f,
                    c(0xFFD54F), 41, t, false);
            // Keyboard, mug, papers, desk lamp pair
            mesh.box(0f, baseY + 1.105f, deskZ + 0.3f, 0.62f, 0.025f,
                    0.2f, c(0x1A1C2C), 0f);
            mesh.cylinder(1.55f, baseY + 1.17f, deskZ + 0.3f, 0.08f,
                    0.085f, c(0xFFD54F), 0f, 0f, 12);
            mesh.boxYaw(-1.4f, baseY + 1.1f, deskZ + 0.35f, 0.24f,
                    0.01f, 0.32f, c(0xECEFF1), -0.25f);
            mesh.boxYaw(-1.32f, baseY + 1.115f, deskZ + 0.33f, 0.24f,
                    0.008f, 0.32f, c(0xCFD8DC), 0.15f);
            for (int s = -1; s <= 1; s += 2) {
                mesh.cylinder(s * 1.78f, baseY + 1.35f, deskZ - 0.35f,
                        0.028f, 0.28f, c(0x263238), 0f, 0f, 8);
                mesh.cone(s * 1.7f, baseY + 1.68f, deskZ - 0.28f,
                        0.16f, 0.17f, c(0x37474F), true);
                mesh.sphere(s * 1.7f, baseY + 1.6f, deskZ - 0.28f,
                        0.07f, 0.07f, 0.07f, c(0xFFE0B2), 1f);
            }
            // Nameplate stand on the desk
            mesh.box(0f, baseY + 1.16f, deskZ + 0.52f, 0.5f, 0.07f,
                    0.03f, c(0x14101F), 0f);

            buildChair(0f, deskZ - 0.95f, (float) Math.PI,
                    c(0xFFD54F), baseY);
            buildFigure(0f, deskZ - 0.95f, (float) Math.PI, baseY,
                    1.16f, 3, c(0xFFD54F), t);
            float pulse = 0.75f + 0.25f
                    * (float) Math.sin(t * 3.2 + 5.0);
            mesh.sphere(0.92f, 3.62f, -4.35f, 0.06f, 0.06f, 0.06f,
                    scale(c(0x00E676), pulse), 1f);
        }

        /**
         * Monitor with glowing screen and scrolling code bars.
         * yaw rotates the whole monitor; screen faces local +z
         * rotated by yaw. When facingAway, the back panel (seen by
         * the default camera) gets an accent glow logo.
         */
        private void buildMonitor(float x, float y, float z, float yaw,
                                  float w, float h, float[] accent,
                                  int seed, double t,
                                  boolean screenToCamera) {
            float cos = (float) Math.cos(yaw);
            float sin = (float) Math.sin(yaw);
            // Stand
            mesh.boxYaw(x, y - h / 2f - 0.22f, z, 0.05f, 0.24f, 0.05f,
                    c(0x11131F), yaw);
            mesh.boxYaw(x, y - h / 2f - 0.45f, z, 0.3f, 0.025f, 0.2f,
                    c(0x11131F), yaw);
            // Frame
            mesh.box(x, y, z, w / 2f, h / 2f, 0.035f, c(0x0B0D18),
                    yaw);
            // Screen surface (local +z side)
            float flicker = 0.92f + 0.08f
                    * (float) Math.sin(t * 23.0 + seed * 3.7);
            float sx = x + sin * 0.042f;
            float sz = z + cos * 0.042f;
            mesh.box(sx, y, sz, w / 2f - 0.035f, h / 2f - 0.035f,
                    0.008f, scale(c(0x0A1626), flicker), yaw, 0f, 0f,
                    0.85f);
            // Code bars: rows scrolling upward, widths pseudo-random
            int rows = 7;
            float rowH = (h - 0.12f) / rows;
            double scroll = (t * 0.55 + seed) % 1.0;
            Random rnd = new Random(seed * 131L);
            float[] widths = new float[rows + 1];
            float[] indents = new float[rows + 1];
            int[] kinds = new int[rows + 1];
            for (int i = 0; i <= rows; i++) {
                widths[i] = 0.25f + rnd.nextFloat() * 0.62f;
                indents[i] = rnd.nextFloat() * 0.18f;
                kinds[i] = rnd.nextInt(4);
            }
            int[] codeCols = {0x82AAFF, 0xC3E88D, 0xFFCB6B, 0xF78C6C};
            for (int i = 0; i <= rows; i++) {
                float ly = h / 2f - 0.09f
                        - (i + (float) scroll) * rowH;
                if (ly < -h / 2f + 0.06f) {
                    continue;
                }
                float bw = widths[i] * (w - 0.16f);
                float lx = -w / 2f + 0.08f + indents[i] * w
                        + bw / 2f;
                float bx = x + lx * cos + sin * 0.052f;
                float bz = z - lx * sin + cos * 0.052f;
                float[] col = kinds[i] == 0
                        ? scale(accent, 1.1f) : c(codeCols[kinds[i]]);
                mesh.box(bx, y + ly, bz, bw / 2f, rowH * 0.26f,
                        0.006f, scale(col, flicker), yaw, 0f, 0f, 1f);
            }
            // Title bar dot
            float dx = x + (-w / 2f + 0.09f) * cos + sin * 0.052f;
            float dz = z - (-w / 2f + 0.09f) * sin + cos * 0.052f;
            mesh.sphere(dx, y + h / 2f - 0.055f, dz, 0.022f, 0.022f,
                    0.01f, scale(accent, 1.2f), 1f);
            if (!screenToCamera) {
                // Glowing logo on the back panel
                float bx = x - sin * 0.045f;
                float bz = z - cos * 0.045f;
                mesh.cylinder(bx, y, bz, 0.11f, 0.012f,
                        scale(accent, 0.85f), yaw,
                        (float) Math.PI / 2f, 18);
            }
        }

        private void buildChair(float x, float z, float yaw,
                                float[] accent, float baseY) {
            float cos = (float) Math.cos(yaw);
            float sin = (float) Math.sin(yaw);
            // Seat, backrest (behind sitter: local +z), pole, base.
            mesh.boxYaw(x, baseY + 0.88f, z, 0.34f, 0.06f, 0.33f,
                    c(0x1E2238), yaw);
            float bx = x + sin * 0.36f;
            float bz = z + cos * 0.36f;
            mesh.box(bx, baseY + 1.42f, bz, 0.33f, 0.52f, 0.06f,
                    c(0x232845), yaw, -0.1f, 0f, 0f);
            mesh.box(bx, baseY + 1.78f, bz, 0.2f, 0.12f, 0.07f,
                    scale(accent, 0.55f), yaw, -0.1f, 0f, 0f);
            mesh.cylinder(x, baseY + 0.45f, z, 0.045f, 0.42f,
                    c(0x37474F), 0f, 0f, 10);
            mesh.cylinder(x, baseY + 0.05f, z, 0.36f, 0.035f,
                    c(0x11131F), 0f, 0f, 14);
            for (int s = -1; s <= 1; s += 2) {
                float ax = x + s * 0.42f * cos;
                float az = z - s * 0.42f * sin;
                mesh.boxYaw(ax, baseY + 1.12f, az, 0.045f, 0.03f, 0.3f,
                        c(0x1E2238), yaw);
                mesh.boxYaw(ax, baseY + 0.99f, az, 0.03f, 0.11f, 0.03f,
                        c(0x37474F), yaw);
            }
        }

        // ----------------------------------------------------------
        // Chibi figures. Local frame: sitter faces -z, seat at
        // y=0.91, head center ~y=2.02. who: 0 Alpha, 1 Beta,
        // 2 Gamma, 3 Omega.
        // ----------------------------------------------------------

        private void buildFigure(float x, float z, float yaw,
                                 float baseY, float s, int who,
                                 float[] accent, double t) {
            Figure f = new Figure(x, z, yaw, baseY, s);
            float[] skin = who == 3 ? c(0xE8E4DA) : c(0xF2D5C4);
            float[] hair = who == 0 ? c(0xF5F2EA)
                    : who == 3 ? c(0xEDEAE2) : c(0xD7DBE2);
            float[] outfit = c(0x15151F);
            float[] outfit2 = c(0x23232F);
            double phase = who * 2.39;

            // Idle life: breathing bob, head nod, occasional stretch
            // (agents) / look-around (Omega).
            float breathe = 0.012f * (float) Math.sin(t * 1.8 + phase);
            float nod = 0.02f * (float) Math.sin(t * 2.3 + phase * 1.7);
            float stretch = 0f;
            if (who < 3) {
                double cycle = (t + who * 4.7) % 15.0;
                if (cycle > 12.6 && cycle < 14.4) {
                    stretch = (float) Math.sin(
                            (cycle - 12.6) / 1.8 * Math.PI);
                }
            }
            float lookYaw = who == 3
                    ? 0.55f * (float) Math.sin(t * 0.42) : 0f;

            // Legs (seated): thigh forward, shin down, shoe.
            for (int side = -1; side <= 1; side += 2) {
                float[] hip = {side * 0.17f, 0.95f, -0.05f};
                float[] knee = {side * 0.21f, 0.9f, -0.52f};
                float[] ankle = {side * 0.21f, 0.16f, -0.46f};
                float[] thighCol = who == 1 || who == 0
                        ? skin : outfit;
                f.limb(hip, knee, 0.115f, thighCol, 0f);
                // Thigh-high boots (Alpha/Beta), uniform pants else.
                f.limb(knee, ankle, 0.095f, outfit, 0f);
                f.box(side * 0.21f, 0.07f, -0.56f, 0.09f, 0.06f,
                        0.17f, outfit, 0f);
            }
            // Hips + torso
            f.box(0f, 1.02f + breathe, 0.02f, 0.27f, 0.15f, 0.21f,
                    outfit2, 0f);
            if (who == 1) {
                // Beta dress skirt flare
                f.cone(0f, 1.12f + breathe, 0f, 0.42f, 0.34f,
                        outfit, false);
            }
            float lean = who == 3 ? 0.03f : 0.1f + stretch * -0.12f;
            f.box(0f, 1.44f + breathe, -lean * 0.4f, 0.29f, 0.33f,
                    0.19f, who == 3 ? skin : outfit, 0f, lean);
            if (who == 3) {
                // Tribal torso pattern: black bands + chest strap.
                for (int i = 0; i < 3; i++) {
                    f.box(0f, 1.62f - i * 0.17f + breathe,
                            -0.2f - lean * 0.4f, 0.2f - i * 0.03f,
                            0.035f, 0.012f, outfit, 0f, lean);
                }
                f.box(0f, 1.5f + breathe, -0.205f - lean * 0.4f,
                        0.045f, 0.3f, 0.012f, outfit, 0f, lean);
                for (int side = -1; side <= 1; side += 2) {
                    f.box(side * 0.17f, 1.56f + breathe,
                            -0.2f - lean * 0.4f, 0.03f, 0.16f, 0.012f,
                            outfit, 0f, lean);
                }
            } else {
                // Accent chest light / collar trim
                f.box(0f, 1.68f + breathe, -0.2f - lean * 0.4f,
                        0.16f, 0.03f, 0.012f, scale(accent, 0.9f), 1f,
                        lean);
            }

            // Arms typing: shoulder -> elbow -> hand on keyboard.
            for (int side = -1; side <= 1; side += 2) {
                float typeBob = 0.035f * (float) Math.sin(
                        t * 11.0 + phase + (side > 0 ? Math.PI : 0));
                float typeFwd = 0.03f * (float) Math.cos(
                        t * 9.0 + phase + side);
                float[] shoulder = {side * 0.34f,
                        1.66f + breathe, -lean * 0.4f};
                float[] elbow = {side * 0.46f, 1.3f + breathe,
                        -0.16f};
                float[] hand = {side * 0.26f,
                        1.14f + typeBob, -0.62f + typeFwd};
                if (stretch > 0f) {
                    // Arms up overhead during the stretch.
                    elbow = new float[]{side * 0.44f,
                            1.95f + breathe, -0.05f};
                    hand = new float[]{side * 0.3f,
                            2.55f + breathe, -0.02f};
                    float k = stretch;
                    elbow[1] = 1.3f + (elbow[1] - 1.3f) * k;
                    hand[0] = side * (0.26f + 0.04f * k);
                    hand[1] = 1.14f + (2.55f - 1.14f) * k;
                    hand[2] = -0.62f + 0.6f * k;
                }
                if (who == 3) {
                    // Omega supervises: hands rest on the desk,
                    // slower, occasional tap.
                    hand = new float[]{side * 0.34f,
                            1.13f + 0.012f * (float) Math.sin(
                                    t * 3.0 + side), -0.58f};
                    elbow = new float[]{side * 0.48f, 1.32f, -0.14f};
                }
                float[] armCol = who == 3 ? skin : outfit;
                f.limb(shoulder, elbow, 0.09f, armCol, 0f);
                f.limb(elbow, hand, 0.075f, armCol, 0f);
                if (who == 3) {
                    // Tribal arm bands
                    float[] mid = {(shoulder[0] + elbow[0]) / 2f,
                            (shoulder[1] + elbow[1]) / 2f,
                            (shoulder[2] + elbow[2]) / 2f};
                    f.sphere(mid[0], mid[1], mid[2], 0.105f, 0.09f,
                            0.105f, outfit, 0f);
                }
                f.sphere(hand[0], hand[1], hand[2], 0.075f, 0.06f,
                        0.09f, skin, 0f);
            }

            // Head group (nod + look-around rotation about head
            // center).
            float headY = 2.04f + breathe + nod + stretch * 0.06f;
            f.headYaw = lookYaw;
            f.headCenterY = headY;
            f.headSphere(0f, headY, -lean * 0.55f, 0.33f, 0.35f,
                    0.32f, skin, 0f);
            // Eyes / blindfold on the face (local -z)
            if (who == 1 || who == 2) {
                f.headBox(0f, headY + 0.04f, -lean * 0.55f, 0.345f,
                        0.085f, 0.335f, outfit, 0f);
                // Blindfold knot tails at the back
                f.headBox(0.16f, headY - 0.16f, 0.3f, 0.05f, 0.2f,
                        0.03f, outfit, 0.25f);
            } else {
                float[] eyeCol = who == 3 ? c(0xFF1744) : c(0x263238);
                float eyeGlow = who == 3 ? 1f : 0f;
                f.headSphere(-0.12f, headY + 0.03f,
                        -0.3f - lean * 0.55f, 0.04f, 0.055f, 0.03f,
                        eyeCol, eyeGlow);
                f.headSphere(0.12f, headY + 0.03f,
                        -0.3f - lean * 0.55f, 0.04f, 0.055f, 0.03f,
                        eyeCol, eyeGlow);
                if (who == 3) {
                    // Stern brows
                    f.headBox(-0.12f, headY + 0.13f,
                            -0.31f - lean * 0.55f, 0.07f, 0.018f,
                            0.02f, outfit, -0.35f);
                    f.headBox(0.12f, headY + 0.13f,
                            -0.31f - lean * 0.55f, 0.07f, 0.018f,
                            0.02f, outfit, 0.35f);
                }
            }
            // Mouth: tiny line
            f.headBox(0f, headY - 0.15f, -0.315f - lean * 0.55f,
                    0.05f, 0.012f, 0.015f, c(0x8D6E63), 0f);
            // Blush for the trio
            if (who < 3) {
                f.headSphere(-0.2f, headY - 0.07f,
                        -0.26f - lean * 0.55f, 0.06f, 0.035f, 0.03f,
                        c(0xF8BBD0), 0.35f);
                f.headSphere(0.2f, headY - 0.07f,
                        -0.26f - lean * 0.55f, 0.06f, 0.035f, 0.03f,
                        c(0xF8BBD0), 0.35f);
            }

            // Hair per character
            if (who == 0) {
                // Alpha: long white hair down the back + sides.
                f.headSphere(0f, headY + 0.1f, 0.06f, 0.36f, 0.38f,
                        0.35f, hair, 0f);
                f.box(0f, 1.55f + breathe, 0.3f, 0.3f, 0.62f, 0.1f,
                        hair, 0f, -0.06f);
                for (int side = -1; side <= 1; side += 2) {
                    f.headBox(side * 0.33f, headY - 0.42f, -0.05f,
                            0.07f, 0.48f, 0.12f, hair, 0f);
                }
                f.headBox(0f, headY + 0.3f, -0.18f, 0.3f, 0.14f,
                        0.16f, hair, 0f);
            } else if (who == 1) {
                // Beta: silver bob to the chin.
                f.headSphere(0f, headY + 0.09f, 0.05f, 0.37f, 0.4f,
                        0.36f, hair, 0f);
                f.box(0f, 1.78f + breathe, 0.3f, 0.32f, 0.34f, 0.1f,
                        hair, 0f, -0.05f);
                for (int side = -1; side <= 1; side += 2) {
                    f.headBox(side * 0.34f, headY - 0.28f, -0.02f,
                            0.08f, 0.34f, 0.14f, hair, 0f);
                }
                f.headBox(0f, headY + 0.32f, -0.16f, 0.31f, 0.13f,
                        0.17f, hair, 0f);
                // Hairband
                f.headBox(0f, headY + 0.34f, 0.02f, 0.35f, 0.05f,
                        0.34f, outfit, 0f);
            } else if (who == 2) {
                // Gamma: messy silver spikes.
                f.headSphere(0f, headY + 0.12f, 0.05f, 0.36f, 0.36f,
                        0.35f, hair, 0f);
                float[][] spikes = {
                        {-0.22f, 0.42f, 0.05f, 0.5f},
                        {0f, 0.5f, -0.05f, 0.1f},
                        {0.24f, 0.44f, 0.08f, -0.45f},
                        {-0.3f, 0.28f, -0.12f, 0.85f},
                        {0.32f, 0.3f, -0.1f, -0.8f},
                        {0.05f, 0.46f, 0.22f, -0.15f}};
                for (float[] sp : spikes) {
                    f.headCone(sp[0], headY + sp[1], sp[2], 0.13f,
                            0.3f, hair, sp[3]);
                }
                f.headBox(0f, headY + 0.28f, -0.2f, 0.3f, 0.16f,
                        0.14f, hair, 0f);
                f.box(0f, 1.82f + breathe, 0.3f, 0.3f, 0.3f, 0.09f,
                        hair, 0f, -0.05f);
            } else {
                // Omega: very long white hair, front strands.
                f.headSphere(0f, headY + 0.1f, 0.06f, 0.36f, 0.4f,
                        0.35f, hair, 0f);
                f.box(0f, 1.45f + breathe, 0.32f, 0.31f, 0.72f,
                        0.1f, hair, 0f, -0.05f);
                for (int side = -1; side <= 1; side += 2) {
                    f.headBox(side * 0.3f, headY - 0.55f, -0.14f,
                            0.075f, 0.62f, 0.1f, hair, 0f);
                }
                f.headBox(0f, headY + 0.33f, -0.15f, 0.3f, 0.13f,
                        0.17f, hair, 0f);
            }
            // Accent hair clip / earring dot
            f.headSphere(0.34f, headY + 0.12f, -0.08f, 0.035f,
                    0.035f, 0.035f, scale(accent, 1.15f), 1f);
        }

        /** Local-to-world helper for one seated figure. */
        private final class Figure {
            private final float ox;
            private final float oz;
            private final float yaw;
            private final float baseY;
            private final float s;
            private final float cos;
            private final float sin;
            float headYaw;
            float headCenterY = 2.04f;

            Figure(float x, float z, float yaw, float baseY, float s) {
                this.ox = x;
                this.oz = z;
                this.yaw = yaw;
                this.baseY = baseY;
                this.s = s;
                this.cos = (float) Math.cos(yaw);
                this.sin = (float) Math.sin(yaw);
            }

            private float[] world(float lx, float ly, float lz) {
                return new float[]{
                        ox + (lx * cos + lz * sin) * s,
                        baseY + ly * s,
                        oz + (-lx * sin + lz * cos) * s};
            }

            void box(float lx, float ly, float lz, float hx, float hy,
                     float hz, float[] col, float emissive) {
                box(lx, ly, lz, hx, hy, hz, col, emissive, 0f);
            }

            void box(float lx, float ly, float lz, float hx, float hy,
                     float hz, float[] col, float emissive,
                     float pitch) {
                float[] w = world(lx, ly, lz);
                mesh.box(w[0], w[1], w[2], hx * s, hy * s, hz * s,
                        col, yaw, pitch, 0f, emissive);
            }

            void cone(float lx, float ly, float lz, float r, float h,
                      float[] col, boolean flip) {
                float[] w = world(lx, ly, lz);
                mesh.cone(w[0], w[1], w[2], r * s, h * s, col, flip);
            }

            void sphere(float lx, float ly, float lz, float rx,
                        float ry, float rz, float[] col,
                        float emissive) {
                float[] w = world(lx, ly, lz);
                mesh.sphere(w[0], w[1], w[2], rx * s, ry * s, rz * s,
                        col, emissive, yaw);
            }

            void limb(float[] a, float[] b, float r, float[] col,
                      float emissive) {
                float[] wa = world(a[0], a[1], a[2]);
                float[] wb = world(b[0], b[1], b[2]);
                mesh.limb(wa, wb, r * s, col, emissive);
                mesh.sphere(wa[0], wa[1], wa[2], r * s, r * s, r * s,
                        col, emissive);
            }

            // Head-group parts rotate by headYaw about the head
            // center (look-around), then by the figure yaw.
            private float[] headLocal(float lx, float ly, float lz) {
                float c = (float) Math.cos(headYaw);
                float sn = (float) Math.sin(headYaw);
                float rx = lx * c + lz * sn;
                float rz = -lx * sn + lz * c;
                return new float[]{rx, ly, rz};
            }

            void headBox(float lx, float ly, float lz, float hx,
                         float hy, float hz, float[] col, float roll) {
                float[] p = headLocal(lx, ly, lz);
                float[] w = world(p[0], p[1], p[2]);
                mesh.box(w[0], w[1], w[2], hx * s, hy * s, hz * s,
                        col, yaw + headYaw, 0f, roll, 0f);
            }

            void headSphere(float lx, float ly, float lz, float rx,
                            float ry, float rz, float[] col,
                            float emissive) {
                float[] p = headLocal(lx, ly, lz);
                float[] w = world(p[0], p[1], p[2]);
                mesh.sphere(w[0], w[1], w[2], rx * s, ry * s, rz * s,
                        col, emissive, yaw + headYaw);
            }

            void headCone(float lx, float ly, float lz, float r,
                          float h, float[] col, float roll) {
                float[] p = headLocal(lx, ly, lz);
                float[] w = world(p[0], p[1], p[2]);
                mesh.cone(w[0], w[1], w[2], r * s, h * s, col,
                        false, yaw + headYaw, roll);
            }
        }

        // ----------------------------------------------------------
        // Dynamic triangle mesh: pos3 normal3 color3 emissive1 uv2
        // ----------------------------------------------------------

        private static final class Mesh {
            static final int FLOATS_PER_VERTEX = 12;
            private float[] data = new float[1 << 20];
            private int count; // floats used
            private final FloatBuffer buffer = ByteBuffer
                    .allocateDirect((1 << 20) * 4)
                    .order(ByteOrder.nativeOrder()).asFloatBuffer();

            void reset() {
                count = 0;
            }

            int vertexCount() {
                return count / FLOATS_PER_VERTEX;
            }

            FloatBuffer buffer() {
                buffer.clear();
                buffer.put(data, 0,
                        Math.min(count, buffer.capacity()));
                buffer.position(0);
                return buffer;
            }

            private void vertex(float x, float y, float z,
                                float nx, float ny, float nz,
                                float[] col, float emissive,
                                float u, float v) {
                if (count + FLOATS_PER_VERTEX > data.length) {
                    float[] bigger = new float[data.length * 2];
                    System.arraycopy(data, 0, bigger, 0, count);
                    data = bigger;
                }
                data[count++] = x;
                data[count++] = y;
                data[count++] = z;
                data[count++] = nx;
                data[count++] = ny;
                data[count++] = nz;
                data[count++] = col[0];
                data[count++] = col[1];
                data[count++] = col[2];
                data[count++] = emissive;
                data[count++] = u;
                data[count++] = v;
            }

            void tri(float[] a, float[] b, float[] cc, float[] n,
                     float[] col, float emissive) {
                vertex(a[0], a[1], a[2], n[0], n[1], n[2], col,
                        emissive, 0f, 0f);
                vertex(b[0], b[1], b[2], n[0], n[1], n[2], col,
                        emissive, 0f, 0f);
                vertex(cc[0], cc[1], cc[2], n[0], n[1], n[2], col,
                        emissive, 0f, 0f);
            }

            void triUV(float[] a, float[] b, float[] cc, float[] n,
                       float[] col, float[] ua, float[] ub,
                       float[] uc) {
                vertex(a[0], a[1], a[2], n[0], n[1], n[2], col, 1f,
                        ua[0], ua[1]);
                vertex(b[0], b[1], b[2], n[0], n[1], n[2], col, 1f,
                        ub[0], ub[1]);
                vertex(cc[0], cc[1], cc[2], n[0], n[1], n[2], col,
                        1f, uc[0], uc[1]);
            }

            /** Rotation matrix R = Ry(yaw) * Rx(pitch) * Rz(roll). */
            private static float[][] rot(float yaw, float pitch,
                                         float roll) {
                float cy = (float) Math.cos(yaw);
                float sy = (float) Math.sin(yaw);
                float cx = (float) Math.cos(pitch);
                float sx = (float) Math.sin(pitch);
                float cz = (float) Math.cos(roll);
                float sz = (float) Math.sin(roll);
                // Columns are the rotated local axes.
                float[] ax = {cy * cz + sy * sx * sz, cx * sz,
                        -sy * cz + cy * sx * sz};
                float[] ay = {-cy * sz + sy * sx * cz, cx * cz,
                        sy * sz + cy * sx * cz};
                float[] az = {sy * cx, -sx, cy * cx};
                return new float[][]{ax, ay, az};
            }

            private static float[] apply(float[][] r, float x, float y,
                                         float z, float cx, float cy,
                                         float cz) {
                return new float[]{
                        cx + r[0][0] * x + r[1][0] * y + r[2][0] * z,
                        cy + r[0][1] * x + r[1][1] * y + r[2][1] * z,
                        cz + r[0][2] * x + r[1][2] * y + r[2][2] * z};
            }

            void box(float cx, float cy, float cz, float hx, float hy,
                     float hz, float[] col, float emissive) {
                box(cx, cy, cz, hx, hy, hz, col, 0f, 0f, 0f, emissive);
            }

            void boxYaw(float cx, float cy, float cz, float hx,
                        float hy, float hz, float[] col, float yaw) {
                box(cx, cy, cz, hx, hy, hz, col, yaw, 0f, 0f, 0f);
            }

            void box(float cx, float cy, float cz, float hx, float hy,
                     float hz, float[] col, float yaw, float pitch,
                     float roll, float emissive) {
                float[][] r = rot(yaw, pitch, roll);
                float[][] corner = new float[8][];
                int idx = 0;
                for (int iz = -1; iz <= 1; iz += 2) {
                    for (int iy = -1; iy <= 1; iy += 2) {
                        for (int ix = -1; ix <= 1; ix += 2) {
                            corner[idx++] = apply(r, ix * hx, iy * hy,
                                    iz * hz, cx, cy, cz);
                        }
                    }
                }
                // corner index bits: x=1, y=2, z=4 (1 = positive)
                int[][] faces = {
                        {1, 3, 7, 5, 0, 1},   // +x
                        {0, 4, 6, 2, 0, -1},  // -x
                        {2, 6, 7, 3, 1, 1},   // +y
                        {0, 1, 5, 4, 1, -1},  // -y
                        {4, 5, 7, 6, 2, 1},   // +z
                        {0, 2, 3, 1, 2, -1}}; // -z
                for (int[] face : faces) {
                    float[] n = r[face[4]];
                    float[] normal = {n[0] * face[5], n[1] * face[5],
                            n[2] * face[5]};
                    tri(corner[face[0]], corner[face[1]],
                            corner[face[2]], normal, col, emissive);
                    tri(corner[face[0]], corner[face[2]],
                            corner[face[3]], normal, col, emissive);
                }
            }

            void sphere(float cx, float cy, float cz, float rx,
                        float ry, float rz, float[] col,
                        float emissive) {
                sphere(cx, cy, cz, rx, ry, rz, col, emissive, 0f);
            }

            void sphere(float cx, float cy, float cz, float rx,
                        float ry, float rz, float[] col,
                        float emissive, float yaw) {
                int lat = 8;
                int lon = 11;
                float[][] r = rot(yaw, 0f, 0f);
                for (int i = 0; i < lat; i++) {
                    double phi0 = Math.PI * i / lat;
                    double phi1 = Math.PI * (i + 1) / lat;
                    for (int j = 0; j < lon; j++) {
                        double th0 = 2 * Math.PI * j / lon;
                        double th1 = 2 * Math.PI * (j + 1) / lon;
                        float[] p00 = sph(phi0, th0, rx, ry, rz);
                        float[] p01 = sph(phi0, th1, rx, ry, rz);
                        float[] p10 = sph(phi1, th0, rx, ry, rz);
                        float[] p11 = sph(phi1, th1, rx, ry, rz);
                        float[] n = sph((phi0 + phi1) / 2,
                                (th0 + th1) / 2, 1f, 1f, 1f);
                        float[] normal = apply(r, n[0], n[1], n[2],
                                0f, 0f, 0f);
                        tri(apply(r, p00[0], p00[1], p00[2], cx, cy, cz),
                                apply(r, p10[0], p10[1], p10[2],
                                        cx, cy, cz),
                                apply(r, p11[0], p11[1], p11[2],
                                        cx, cy, cz),
                                normal, col, emissive);
                        tri(apply(r, p00[0], p00[1], p00[2], cx, cy, cz),
                                apply(r, p11[0], p11[1], p11[2],
                                        cx, cy, cz),
                                apply(r, p01[0], p01[1], p01[2],
                                        cx, cy, cz),
                                normal, col, emissive);
                    }
                }
            }

            private static float[] sph(double phi, double theta,
                                       float rx, float ry, float rz) {
                return new float[]{
                        (float) (rx * Math.sin(phi) * Math.cos(theta)),
                        (float) (ry * Math.cos(phi)),
                        (float) (rz * Math.sin(phi) * Math.sin(theta))};
            }

            /** Cylinder along local Y, half-height hh. */
            void cylinder(float cx, float cy, float cz, float radius,
                          float hh, float[] col, float yaw,
                          float pitch, int segments) {
                float[][] r = rot(yaw, pitch, 0f);
                for (int j = 0; j < segments; j++) {
                    double a0 = 2 * Math.PI * j / segments;
                    double a1 = 2 * Math.PI * (j + 1) / segments;
                    float[] b0 = {(float) (radius * Math.cos(a0)),
                            -hh, (float) (radius * Math.sin(a0))};
                    float[] b1 = {(float) (radius * Math.cos(a1)),
                            -hh, (float) (radius * Math.sin(a1))};
                    float[] t0 = {b0[0], hh, b0[2]};
                    float[] t1 = {b1[0], hh, b1[2]};
                    double am = (a0 + a1) / 2;
                    float[] n = apply(r, (float) Math.cos(am), 0f,
                            (float) Math.sin(am), 0f, 0f, 0f);
                    tri(apply(r, b0[0], b0[1], b0[2], cx, cy, cz),
                            apply(r, t0[0], t0[1], t0[2], cx, cy, cz),
                            apply(r, t1[0], t1[1], t1[2], cx, cy, cz),
                            n, col, 0f);
                    tri(apply(r, b0[0], b0[1], b0[2], cx, cy, cz),
                            apply(r, t1[0], t1[1], t1[2], cx, cy, cz),
                            apply(r, b1[0], b1[1], b1[2], cx, cy, cz),
                            n, col, 0f);
                    // Caps
                    float[] up = apply(r, 0f, 1f, 0f, 0f, 0f, 0f);
                    float[] down = {-up[0], -up[1], -up[2]};
                    float[] topC = apply(r, 0f, hh, 0f, cx, cy, cz);
                    float[] botC = apply(r, 0f, -hh, 0f, cx, cy, cz);
                    tri(topC, apply(r, t1[0], t1[1], t1[2], cx, cy, cz),
                            apply(r, t0[0], t0[1], t0[2], cx, cy, cz),
                            up, col, 0f);
                    tri(botC, apply(r, b0[0], b0[1], b0[2], cx, cy, cz),
                            apply(r, b1[0], b1[1], b1[2], cx, cy, cz),
                            down, col, 0f);
                }
            }

            void cone(float cx, float cy, float cz, float radius,
                      float height, float[] col, boolean flip) {
                cone(cx, cy, cz, radius, height, col, flip, 0f, 0f);
            }

            /** Cone: apex up (+y) unless flip (lampshade). */
            void cone(float cx, float cy, float cz, float radius,
                      float height, float[] col, boolean flip,
                      float yaw, float roll) {
                float[][] r = rot(yaw, 0f, roll);
                int segments = 12;
                float apexY = flip ? -height / 2f : height / 2f;
                float baseY = flip ? height / 2f : -height / 2f;
                float[] apex = apply(r, 0f, apexY, 0f, cx, cy, cz);
                for (int j = 0; j < segments; j++) {
                    double a0 = 2 * Math.PI * j / segments;
                    double a1 = 2 * Math.PI * (j + 1) / segments;
                    float[] b0 = apply(r,
                            (float) (radius * Math.cos(a0)), baseY,
                            (float) (radius * Math.sin(a0)), cx, cy, cz);
                    float[] b1 = apply(r,
                            (float) (radius * Math.cos(a1)), baseY,
                            (float) (radius * Math.sin(a1)), cx, cy, cz);
                    double am = (a0 + a1) / 2;
                    float[] n = apply(r, (float) Math.cos(am),
                            flip ? -0.5f : 0.5f,
                            (float) Math.sin(am), 0f, 0f, 0f);
                    if (flip) {
                        tri(apex, b1, b0, n, col, 0f);
                    } else {
                        tri(apex, b0, b1, n, col, 0f);
                    }
                }
            }

            /** Tapered box limb between two points. */
            void limb(float[] a, float[] b, float radius, float[] col,
                      float emissive) {
                float[] dir = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
                float len = (float) Math.sqrt(dir[0] * dir[0]
                        + dir[1] * dir[1] + dir[2] * dir[2]);
                if (len < 0.001f) {
                    return;
                }
                float[] ay = {dir[0] / len, dir[1] / len,
                        dir[2] / len};
                float[] helper = Math.abs(ay[1]) > 0.9f
                        ? new float[]{1f, 0f, 0f}
                        : new float[]{0f, 1f, 0f};
                float[] ax = cross(helper, ay);
                normalize(ax);
                float[] az = cross(ax, ay);
                float[][] r = {ax, ay, az};
                float[] mid = {(a[0] + b[0]) / 2f,
                        (a[1] + b[1]) / 2f, (a[2] + b[2]) / 2f};
                float hx = radius;
                float hy = len / 2f;
                float hz = radius;
                float[][] corner = new float[8][];
                int idx = 0;
                for (int iz = -1; iz <= 1; iz += 2) {
                    for (int iy = -1; iy <= 1; iy += 2) {
                        for (int ix = -1; ix <= 1; ix += 2) {
                            corner[idx++] = apply(r, ix * hx, iy * hy,
                                    iz * hz, mid[0], mid[1], mid[2]);
                        }
                    }
                }
                int[][] faces = {
                        {1, 3, 7, 5, 0, 1}, {0, 4, 6, 2, 0, -1},
                        {4, 5, 7, 6, 2, 1}, {0, 2, 3, 1, 2, -1}};
                for (int[] face : faces) {
                    float[] n = r[face[4]];
                    float[] normal = {n[0] * face[5], n[1] * face[5],
                            n[2] * face[5]};
                    tri(corner[face[0]], corner[face[1]],
                            corner[face[2]], normal, col, emissive);
                    tri(corner[face[0]], corner[face[2]],
                            corner[face[3]], normal, col, emissive);
                }
            }

            private static float[] cross(float[] a, float[] b) {
                return new float[]{a[1] * b[2] - a[2] * b[1],
                        a[2] * b[0] - a[0] * b[2],
                        a[0] * b[1] - a[1] * b[0]};
            }

            private static void normalize(float[] v) {
                float len = (float) Math.sqrt(v[0] * v[0]
                        + v[1] * v[1] + v[2] * v[2]);
                if (len > 0f) {
                    v[0] /= len;
                    v[1] /= len;
                    v[2] /= len;
                }
            }
        }
    }
}
