package com.musegalaxy.wrapper;

import android.content.Context;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;
import android.util.Log;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.Random;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * Native interactive 3D galaxy home scene (OpenGL ES 2.0).
 *
 * A dark central planet in the running agent's own color (see
 * {@link AgentConfig}) with a bright rim and spark accent over a
 * twinkling star field. Only Omega, the center of the galaxy, also has
 * tilted orbit rings and five smaller orbs in the other agents' colors
 * (Alpha red, Beta blue, Teta green, Kuanta purple, Penta orange);
 * Alpha/Beta/Teta/Kuanta/Penta render a lone planet with no orbiting
 * planets and no orbit lines. Alpha v3.1 shades that lone planet much
 * more richly (Joe: "lebih kece dan interaktif, lebih ada shadenya"):
 * directional light with a soft terminator, procedural mottled
 * surface with subtle banding/polar lightening, dark night side with
 * a faint agent-color glow, fresnel atmosphere rim, specular
 * highlight, gentle surface rotation, tap/touch glow pulse, light
 * that shifts as you drag, and starfield parallax. Drag rotates with
 * inertia, pinch zooms,
 * the scene slowly auto-rotates when idle, tapping the central planet
 * reports back through {@link OnOrbTapListener}, and (Omega only)
 * tapping a small colored orb reports its index through
 * {@link OnAgentOrbTapListener} (the activity launches that agent's own
 * APK). Orb screen positions are projected every frame for hit-testing;
 * orbs hidden behind the central planet are not tappable.
 *
 * This is purely a native shell: no account data is rendered here.
 */
public class GalaxyView extends GLSurfaceView {

    public interface OnOrbTapListener {
        void onOrbTap();
    }

    /** Index order matches the orb config list passed to the constructor. */
    public interface OnAgentOrbTapListener {
        void onAgentOrbTap(int orbIndex);
    }

    /** Long-press on an agent orb (Omega v3.0 status card). */
    public interface OnAgentOrbLongPressListener {
        void onAgentOrbLongPress(int orbIndex);
    }

    private final GalaxyRenderer renderer;
    private final GestureDetector gestureDetector;
    private final ScaleGestureDetector scaleDetector;
    private final float density;
    private OnOrbTapListener orbTapListener;
    private OnAgentOrbTapListener agentOrbTapListener;
    private OnAgentOrbLongPressListener agentOrbLongPressListener;

    private float lastX;
    private float lastY;
    private boolean dragging;

    public GalaxyView(Context context, AgentConfig self,
                      java.util.List<AgentConfig> orbs) {
        super(context);
        setEGLContextClientVersion(2);
        density = getResources().getDisplayMetrics().density;
        renderer = new GalaxyRenderer(self, orbs);
        setRenderer(renderer);
        setRenderMode(RENDERMODE_CONTINUOUSLY);

        gestureDetector = new GestureDetector(context,
                new GestureDetector.SimpleOnGestureListener() {
                    // Confirmed single tap (not onSingleTapUp) so a double
                    // tap still resets the camera instead of launching an
                    // agent app or opening the chat on the first tap.
                    @Override
                    public boolean onSingleTapConfirmed(MotionEvent e) {
                        // Small colored orbs first: one passing in front of
                        // the central planet wins over the planet tap.
                        int orb = renderer.hitTestOrb(e.getX(), e.getY(),
                                56f * density, 20f * density);
                        if (orb >= 0 && agentOrbTapListener != null) {
                            renderer.highlightOrb(orb);
                            performHapticFeedback(
                                    android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                            agentOrbTapListener.onAgentOrbTap(orb);
                            return true;
                        }
                        if (renderer.hitTestPlanet(e.getX(), e.getY(),
                                56f * density)
                                && orbTapListener != null) {
                            renderer.pulsePlanet();
                            performHapticFeedback(
                                    android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                            orbTapListener.onOrbTap();
                            return true;
                        }
                        return false;
                    }

                    @Override
                    public void onLongPress(MotionEvent e) {
                        int orb = renderer.hitTestOrb(e.getX(), e.getY(),
                                56f * density, 20f * density);
                        if (orb >= 0 && agentOrbLongPressListener != null) {
                            renderer.highlightOrb(orb);
                            performHapticFeedback(
                                    android.view.HapticFeedbackConstants.LONG_PRESS);
                            agentOrbLongPressListener
                                    .onAgentOrbLongPress(orb);
                        }
                    }

                    @Override
                    public boolean onDoubleTap(MotionEvent e) {
                        renderer.resetCamera();
                        performHapticFeedback(
                                android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                        return true;
                    }
                });

        scaleDetector = new ScaleGestureDetector(context,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(ScaleGestureDetector detector) {
                        renderer.zoomBy(detector.getScaleFactor());
                        return true;
                    }
                });
    }

    public void setOnOrbTapListener(OnOrbTapListener listener) {
        this.orbTapListener = listener;
    }

    public void setOnAgentOrbTapListener(OnAgentOrbTapListener listener) {
        this.agentOrbTapListener = listener;
    }

    public void setOnAgentOrbLongPressListener(
            OnAgentOrbLongPressListener listener) {
        this.agentOrbLongPressListener = listener;
    }

    /** Green installed dot per orb (Omega v3.0). */
    public void setOrbInstalled(boolean[] installed) {
        renderer.installedOrbs = installed == null
                ? new boolean[0] : installed.clone();
    }

    public void resetCamera() {
        renderer.resetCamera();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        scaleDetector.onTouchEvent(event);
        gestureDetector.onTouchEvent(event);

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastX = event.getX();
                lastY = event.getY();
                dragging = true;
                renderer.setTouching(true);
                // Immediate glow/scale feedback when the finger lands
                // on the planet, before the confirmed-tap opens chat.
                if (renderer.hitTestPlanet(event.getX(), event.getY(),
                        56f * density)) {
                    renderer.pulsePlanet();
                }
                break;
            case MotionEvent.ACTION_MOVE:
                if (dragging && !scaleDetector.isInProgress()
                        && event.getPointerCount() == 1) {
                    float dx = event.getX() - lastX;
                    float dy = event.getY() - lastY;
                    renderer.dragBy(dx, dy);
                    lastX = event.getX();
                    lastY = event.getY();
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                renderer.setTouching(false);
                break;
            default:
                break;
        }
        return true;
    }

    // ------------------------------------------------------------------
    // Renderer
    // ------------------------------------------------------------------

    private static class GalaxyRenderer implements GLSurfaceView.Renderer {
        private static final String TAG = "GalaxyView";

        // Orbit geometry per orb slot: radius, tilt (rad), speed, phase,
        // size. Which agent (and color) occupies each slot comes from the
        // orb config list: the other five agents in canonical order.
        private static final float[][] ORB_GEOMETRY = {
                // Omega v3.0 (Joe): only Alpha/Beta/Gamma orbit, FAST
                // (full revolution ~6.3s / ~7.3s / ~8.0s). Orbit time
                // nearly pauses while a finger is down so the quick
                // orbs stay tappable.
                {0.98f, 0.42f, 1.00f, 0.0f, 0.135f},
                {1.18f, -0.30f, 0.86f, 2.1f, 0.125f},
                {1.38f, 0.20f, 0.78f, 4.2f, 0.13f},
        };

        private final AgentConfig self;
        private final java.util.List<AgentConfig> orbConfigs;

        GalaxyRenderer(AgentConfig self, java.util.List<AgentConfig> orbs) {
            this.self = self;
            this.orbConfigs = orbs;
            // Center pulls back a little so sun + Omega + orbs fit.
            this.distance = self.isCenter() ? 7.1f : 6.4f;
        }

        private float planetRadius() {
            return self.isCenter() ? CENTER_PLANET_RADIUS : 1.25f;
        }

        boolean hitTestPlanet(float x, float y, float minTouchPx) {
            float[] ps = planetScreen;
            if (ps[2] <= 0f) {
                return false;
            }
            float r = Math.max(minTouchPx, ps[2] * 1.15f);
            float dx = x - ps[0];
            float dy = y - ps[1];
            return dx * dx + dy * dy <= r * r;
        }

        /** Omega center in scene/world space for this frame. */
        private float[] computeOmegaCenter(float[] scene) {
            if (!self.isCenter()) {
                return new float[]{0f, 0f, 0f};
            }
            float angle = orbitTime * SUN_ORBIT_SPEED + 0.9f;
            float[] orbit = new float[16];
            Matrix.setIdentityM(orbit, 0);
            Matrix.multiplyMM(orbit, 0, scene, 0, orbit, 0);
            Matrix.rotateM(orbit, 0, SUN_ORBIT_TILT_DEG, 1f, 0f, 0f);
            float[] local = {(float) Math.cos(angle) * SUN_ORBIT_RADIUS,
                    0f, (float) Math.sin(angle) * SUN_ORBIT_RADIUS, 1f};
            float[] world = new float[4];
            Matrix.multiplyMV(world, 0, orbit, 0, local, 0);
            return new float[]{world[0], world[1], world[2]};
        }

        private void updatePlanetScreenPosition() {
            float focal = height / (2f * (float) Math.tan(
                    Math.toRadians(46f / 2f)));
            float[] clip = new float[4];
            Matrix.multiplyMV(clip, 0, vpMatrix, 0,
                    new float[]{omegaCenter[0], omegaCenter[1],
                            omegaCenter[2], 1f}, 0);
            float[] out = new float[4];
            if (clip[3] > 0f && width > 0 && height > 0) {
                out[0] = (clip[0] / clip[3] + 1f) / 2f * width;
                out[1] = (1f - clip[1] / clip[3]) / 2f * height;
                float depth = distance - omegaCenter[2];
                out[2] = depth > 0.1f
                        ? planetRadius() * focal / depth : 0f;
                out[3] = omegaCenter[2];
            }
            planetScreen = out;
        }

        private volatile float yaw = 0.4f;
        private volatile float pitch = 0.28f;
        private volatile float yawVelocity = 0f;
        private volatile float pitchVelocity = 0f;
        private volatile float distance;
        private volatile boolean touching = false;

        private long startNanos;
        private long lastFrameNanos;
        private int width;
        private int height;

        private int sphereProgram;
        private int starProgram;
        private int lineProgram;
        private int glowProgram;

        private FloatBuffer sphereVertices; // position + normal interleaved
        private ShortBuffer sphereIndices;
        private int sphereIndexCount;

        private FloatBuffer starVertices; // position + phase
        private int starCount;

        private FloatBuffer ringVertices; // unit circle in XZ plane
        private FloatBuffer quadVertices; // -1..1 quad for glow/spark

        private final float[] projMatrix = new float[16];
        private final float[] viewMatrix = new float[16];
        private final float[] vpMatrix = new float[16];

        // Latest projected orb positions for tap hit-testing, written by
        // the GL thread each frame and read by the UI thread on tap.
        // Per orb: screenX, screenY, screenRadiusPx, worldZ, occluded(0/1).
        private volatile float[] orbScreen = new float[ORB_GEOMETRY.length * 5];

        // Tap feedback: orb index to pulse, and when the tap happened.
        private volatile boolean[] installedOrbs = new boolean[0];
        // Omega v3.2 sun system (center only): glowing sun at the
        // origin, Omega planet revolving around it, agent orbs
        // orbiting the moving Omega.
        private static final float SUN_RADIUS = 0.52f;
        private static final float SUN_ORBIT_RADIUS = 1.62f;
        private static final float SUN_ORBIT_TILT_DEG = 24f;
        private static final float SUN_ORBIT_SPEED = 0.35f; // ~18s/rev
        private static final float CENTER_PLANET_RADIUS = 0.78f;
        // Projected planet center for tap hit-testing:
        // screenX, screenY, screenRadiusPx, worldZ.
        private volatile float[] planetScreen = new float[4];
        private float[] omegaCenter = new float[]{0f, 0f, 0f};
        // Accumulated orbit time: advances fast normally, crawls
        // while touching so tap/long-press can land on a quick orb.
        private float orbitTime = 0f;
        private volatile int highlightedOrb = -1;
        private volatile long highlightStartNanos = 0L;

        // Planet touch feedback: glow/scale pulse start, plus a light
        // direction offset that follows dragging and eases back.
        private volatile long planetPulseStartNanos = 0L;
        private volatile float lightShiftX = 0f;
        private volatile float lightShiftY = 0f;

        void pulsePlanet() {
            planetPulseStartNanos = System.nanoTime();
        }

        /** 0..1 pulse envelope (sinusoid over 0.6s) for glow/scale. */
        private float planetPulse() {
            if (planetPulseStartNanos == 0L) {
                return 0f;
            }
            float age = (System.nanoTime() - planetPulseStartNanos)
                    / 1_000_000_000f;
            if (age >= 0.6f) {
                return 0f;
            }
            return (float) Math.sin(Math.PI * age / 0.6f);
        }

        void highlightOrb(int index) {
            highlightedOrb = index;
            highlightStartNanos = System.nanoTime();
        }

        /**
         * Returns the index of the orb hit by a tap at (x, y) in view
         * pixels, or -1. Effective touch radius is at least minTouchPx
         * (48dp) so the small moving orbs stay tappable. Occluded orbs
         * (behind the central planet) never match; when several orbs are
         * within range the front-most one wins.
         */
        int hitTestOrb(float x, float y, float minTouchPx, float paddingPx) {
            if (orbConfigs.isEmpty()) {
                return -1; // Lone-planet agent APKs have no orbs.
            }
            float[] screen = orbScreen;
            int best = -1;
            float bestWorldZ = -Float.MAX_VALUE;
            float bestDist = Float.MAX_VALUE;
            for (int i = 0; i < Math.min(ORB_GEOMETRY.length,
                    orbConfigs.size()); i++) {
                float sx = screen[i * 5];
                float sy = screen[i * 5 + 1];
                float radiusPx = screen[i * 5 + 2];
                float worldZ = screen[i * 5 + 3];
                boolean occluded = screen[i * 5 + 4] > 0.5f;
                if (occluded || radiusPx <= 0f) {
                    continue;
                }
                float touchRadius = Math.max(minTouchPx, radiusPx + paddingPx);
                float dx = x - sx;
                float dy = y - sy;
                float dist = (float) Math.sqrt(dx * dx + dy * dy);
                if (dist > touchRadius) {
                    continue;
                }
                if (worldZ > bestWorldZ + 0.001f
                        || (Math.abs(worldZ - bestWorldZ) <= 0.001f
                                && dist < bestDist)) {
                    best = i;
                    bestWorldZ = worldZ;
                    bestDist = dist;
                }
            }
            return best;
        }

        /**
         * Projects every orb center to screen space using the same orbit
         * and scene transforms as the drawing code, and records whether
         * the central planet hides it.
         */
        private void updateOrbScreenPositions(float time, float[] scene) {
            float[] out = new float[ORB_GEOMETRY.length * 5];
            float focal = height / (2f * (float) Math.tan(Math.toRadians(46f / 2f)));
            float planetRadiusPx = planetScreen[2];
            float cx = planetScreen[0];
            float cy = planetScreen[1];
            for (int i = 0; i < Math.min(ORB_GEOMETRY.length,
                    orbConfigs.size()); i++) {
                float[] orb = ORB_GEOMETRY[i];
                float radius = orb[0];
                float tiltDeg = (float) Math.toDegrees(orb[1]);
                float angle = time * orb[2] + orb[3];
                float size = orb[4];

                float[] orbit = new float[16];
                Matrix.setIdentityM(orbit, 0);
                Matrix.multiplyMM(orbit, 0, scene, 0, orbit, 0);
                Matrix.rotateM(orbit, 0, tiltDeg, 1f, 0f, 0f);

                float[] local = {
                        (float) Math.cos(angle) * radius, 0f,
                        (float) Math.sin(angle) * radius, 1f};
                float[] world = new float[4];
                Matrix.multiplyMV(world, 0, orbit, 0, local, 0);
                world[0] += omegaCenter[0];
                world[1] += omegaCenter[1];
                world[2] += omegaCenter[2];
                float[] clip = new float[4];
                Matrix.multiplyMV(clip, 0, vpMatrix, 0, world, 0);

                float sx = -10000f;
                float sy = -10000f;
                float radiusPx = 0f;
                float occluded = 1f;
                if (clip[3] > 0f && width > 0 && height > 0) {
                    sx = (clip[0] / clip[3] + 1f) / 2f * width;
                    sy = (1f - clip[1] / clip[3]) / 2f * height;
                    float depth = distance - world[2];
                    if (depth > 0.1f) {
                        radiusPx = size * focal / depth;
                    }
                    float dx = sx - cx;
                    float dy = sy - cy;
                    float centerDist = (float) Math.sqrt(dx * dx + dy * dy);
                    // Behind the planet and inside its disc: hidden.
                    // Peeking out past the rim stays tappable.
                    occluded = (world[2] < omegaCenter[2]
                            && centerDist < planetRadiusPx * 0.92f) ? 1f : 0f;
                }
                out[i * 5] = sx;
                out[i * 5 + 1] = sy;
                out[i * 5 + 2] = radiusPx;
                out[i * 5 + 3] = world[2];
                out[i * 5 + 4] = occluded;
            }
            orbScreen = out;
        }

        void dragBy(float dx, float dy) {
            yawVelocity = dx * 0.005f;
            pitchVelocity = dy * 0.005f;
            yaw += yawVelocity;
            pitch = clamp(pitch + pitchVelocity, -1.1f, 1.1f);
            // The key light leans with the drag so the terminator and
            // specular highlight visibly respond to the finger.
            lightShiftX = clamp(lightShiftX + dx * 0.0016f, -0.55f, 0.55f);
            lightShiftY = clamp(lightShiftY - dy * 0.0012f, -0.4f, 0.4f);
        }

        void zoomBy(float scaleFactor) {
            if (scaleFactor > 0f) {
                distance = clamp(distance / scaleFactor, 4.2f, 9.5f);
            }
        }

        void setTouching(boolean value) {
            touching = value;
        }

        void resetCamera() {
            yaw = 0.4f;
            pitch = 0.28f;
            yawVelocity = 0f;
            pitchVelocity = 0f;
            distance = self.isCenter() ? 7.1f : 6.4f;
        }

        private static float clamp(float v, float min, float max) {
            return Math.max(min, Math.min(max, v));
        }

        @Override
        public void onSurfaceCreated(GL10 gl, EGLConfig config) {
            GLES20.glClearColor(0.012f, 0.016f, 0.035f, 1f);
            GLES20.glEnable(GLES20.GL_DEPTH_TEST);
            GLES20.glEnable(GLES20.GL_BLEND);
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);

            sphereProgram = buildProgram(SPHERE_VERTEX, SPHERE_FRAGMENT);
            starProgram = buildProgram(STAR_VERTEX, STAR_FRAGMENT);
            lineProgram = buildProgram(LINE_VERTEX, LINE_FRAGMENT);
            glowProgram = buildProgram(GLOW_VERTEX, GLOW_FRAGMENT);

            buildSphere(56, 36);
            buildStars(900);
            buildRing(128);
            quadVertices = floatBuffer(new float[]{
                    -1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f});

            startNanos = System.nanoTime();
            lastFrameNanos = startNanos;
        }

        @Override
        public void onSurfaceChanged(GL10 gl, int w, int h) {
            width = w;
            height = h;
            GLES20.glViewport(0, 0, w, h);
            float aspect = h == 0 ? 1f : (float) w / (float) h;
            float near = 0.1f;
            float top = near * (float) Math.tan(Math.toRadians(46f / 2f));
            float right = top * aspect;
            Matrix.frustumM(projMatrix, 0, -right, right, -top, top, near, 100f);
        }

        @Override
        public void onDrawFrame(GL10 gl) {
            long now = System.nanoTime();
            float time = (now - startNanos) / 1_000_000_000f;
            float dt = Math.min(0.05f, (now - lastFrameNanos) / 1_000_000_000f);
            lastFrameNanos = now;

            // Light offset eases back to the resting key light.
            lightShiftX *= 0.94f;
            lightShiftY *= 0.94f;
            if (!touching) {
                yaw += yawVelocity;
                pitch = clamp(pitch + pitchVelocity, -1.1f, 1.1f);
                yawVelocity *= 0.95f;
                pitchVelocity *= 0.95f;
                // Gentle idle rotation once inertia settles.
                if (Math.abs(yawVelocity) < 0.0015f) {
                    yaw += dt * 0.06f;
                }
            }

            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);

            Matrix.setLookAtM(viewMatrix, 0,
                    0f, 0f, distance, 0f, 0f, 0f, 0f, 1f, 0f);
            Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0);

            float[] scene = new float[16];
            Matrix.setIdentityM(scene, 0);
            Matrix.rotateM(scene, 0, (float) Math.toDegrees(yaw), 0f, 1f, 0f);
            Matrix.rotateM(scene, 0, (float) Math.toDegrees(pitch), 1f, 0f, 0f);

            float pulse = planetPulse();
            if (self.isCenter()) {
                // Finger down = orbit time crawls (tap accuracy),
                // release = full speed. Same clock drives Omega
                // around the sun and the orbs around Omega.
                orbitTime += dt * (touching ? 0.08f : 1f);
            }
            omegaCenter = computeOmegaCenter(scene);
            updatePlanetScreenPosition();
            drawStars(time);
            if (self.isCenter()) {
                drawSun(time, scene);
            }
            drawGlow(time, pulse);
            drawPlanet(time, scene, pulse);
            if (self.isCenter()) {
                updateOrbScreenPositions(orbitTime, scene);
                drawRingsAndOrbs(orbitTime, scene);
            }
            drawSpark(time);
        }

        private void drawStars(float time) {
            float[] model = new float[16];
            Matrix.setIdentityM(model, 0);
            // Parallax: the starfield drifts opposite the drag, slower
            // than the planet, so rotation feels layered and deep.
            Matrix.rotateM(model, 0, (float) Math.toDegrees(-yaw * 0.22f), 0f, 1f, 0f);
            Matrix.rotateM(model, 0, (float) Math.toDegrees(-pitch * 0.16f), 1f, 0f, 0f);

            float[] mvp = multiply(vpMatrix, model);
            GLES20.glUseProgram(starProgram);
            GLES20.glDepthMask(false);
            setUniformMatrix(starProgram, "uMVP", mvp);
            setUniformFloat(starProgram, "uTime", time);
            int pos = GLES20.glGetAttribLocation(starProgram, "aPos");
            int phase = GLES20.glGetAttribLocation(starProgram, "aPhase");
            starVertices.position(0);
            GLES20.glEnableVertexAttribArray(pos);
            GLES20.glVertexAttribPointer(pos, 3, GLES20.GL_FLOAT, false, 16, starVertices);
            starVertices.position(3);
            GLES20.glEnableVertexAttribArray(phase);
            GLES20.glVertexAttribPointer(phase, 1, GLES20.GL_FLOAT, false, 16, starVertices);
            GLES20.glDrawArrays(GLES20.GL_POINTS, 0, starCount);
            GLES20.glDisableVertexAttribArray(pos);
            GLES20.glDisableVertexAttribArray(phase);
            GLES20.glDepthMask(true);
        }

        private void drawGlow(float time, float touchPulse) {
            // Breathing halo, swelling brighter on touch.
            float breathe = 0.5f + 0.5f * (float) Math.sin(time * 1.4f);
            float scale = 3.55f + 0.18f * breathe + 0.45f * touchPulse;
            float alpha = 0.26f + 0.07f * breathe + 0.22f * touchPulse;
            float[] model = new float[16];
            Matrix.setIdentityM(model, 0);
            Matrix.translateM(model, 0, omegaCenter[0], omegaCenter[1],
                    omegaCenter[2] - 0.5f);
            if (self.isCenter()) {
                scale *= 0.55f;
            }
            Matrix.scaleM(model, 0, scale, scale, 1f);
            drawQuad(model, self.glowColor[0], self.glowColor[1],
                    self.glowColor[2], alpha, 0f);
        }

        private void drawSpark(float time) {
            float pulse = 0.55f + 0.10f * (float) Math.sin(time * 2.6f);
            float[] model = new float[16];
            Matrix.setIdentityM(model, 0);
            // Upper-right edge of the planet, billboarded.
            float off = planetRadius() * 0.74f;
            Matrix.translateM(model, 0, omegaCenter[0] + off,
                    omegaCenter[1] + off, omegaCenter[2] + 0.55f);
            if (self.isCenter()) {
                pulse *= 0.62f;
            }
            Matrix.scaleM(model, 0, pulse, pulse, 1f);
            GLES20.glDisable(GLES20.GL_DEPTH_TEST);
            drawQuad(model, 1f, 1f, 1f, 0.95f, 1f);
            GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        }

        private void drawQuad(float[] model, float r, float g, float b,
                              float alpha, float sparkMode) {
            float[] mvp = multiply(vpMatrix, model);
            GLES20.glUseProgram(glowProgram);
            GLES20.glDepthMask(false);
            setUniformMatrix(glowProgram, "uMVP", mvp);
            setUniform4(glowProgram, "uColor", r, g, b, alpha);
            setUniformFloat(glowProgram, "uSpark", sparkMode);
            int pos = GLES20.glGetAttribLocation(glowProgram, "aPos");
            quadVertices.position(0);
            GLES20.glEnableVertexAttribArray(pos);
            GLES20.glVertexAttribPointer(pos, 2, GLES20.GL_FLOAT, false, 8, quadVertices);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            GLES20.glDisableVertexAttribArray(pos);
            GLES20.glDepthMask(true);
        }

        private void drawSun(float time, float[] scene) {
            // Omega's orbit path around the sun.
            float[] path = new float[16];
            Matrix.setIdentityM(path, 0);
            Matrix.multiplyMM(path, 0, scene, 0, path, 0);
            Matrix.rotateM(path, 0, SUN_ORBIT_TILT_DEG, 1f, 0f, 0f);
            Matrix.scaleM(path, 0, SUN_ORBIT_RADIUS, SUN_ORBIT_RADIUS,
                    SUN_ORBIT_RADIUS);
            drawRing(path, 1f, 0.78f, 0.38f, 0.34f);
            // Warm halo, breathing gently.
            float breathe = 0.5f + 0.5f * (float) Math.sin(time * 1.1f);
            float[] halo = new float[16];
            Matrix.setIdentityM(halo, 0);
            Matrix.translateM(halo, 0, 0f, 0f, -0.4f);
            float hs = 2.5f + 0.22f * breathe;
            Matrix.scaleM(halo, 0, hs, hs, 1f);
            drawQuad(halo, 1f, 0.72f, 0.30f, 0.42f, 0f);
            // Emissive sun sphere with slow surface drift.
            float[] model = new float[16];
            Matrix.setIdentityM(model, 0);
            Matrix.multiplyMM(model, 0, scene, 0, model, 0);
            Matrix.rotateM(model, 0,
                    (float) Math.toDegrees(time * 0.05f), 0f, 1f, 0f);
            Matrix.scaleM(model, 0, SUN_RADIUS, SUN_RADIUS, SUN_RADIUS);
            drawSphere(model, 0.98f, 0.62f, 0.14f,
                    1f, 0.85f, 0.42f, 1f, time, 0f,
                    new float[]{0f, 0.3f, 1f}, 0.9f);
        }

        private void drawPlanet(float time, float[] scene, float touchPulse) {
            float[] model = new float[16];
            Matrix.setIdentityM(model, 0);
            Matrix.translateM(model, 0, omegaCenter[0], omegaCenter[1],
                    omegaCenter[2]);
            float[] composed = new float[16];
            Matrix.multiplyMM(composed, 0, model, 0, scene, 0);
            model = composed;
            // Slight axial tilt, then surface rotation (faster for
            // Omega chasing around the sun) so the procedural
            // continents/bands drift across the terminator.
            Matrix.rotateM(model, 0, 11f, 0f, 0f, 1f);
            float spin = self.isCenter() ? 0.38f : 0.07f;
            Matrix.rotateM(model, 0, (float) Math.toDegrees(time * spin), 0f, 1f, 0f);
            float scale = planetRadius() * (1f + 0.035f * touchPulse);
            Matrix.scaleM(model, 0, scale, scale, scale);
            // Center: key light comes from the sun's direction.
            float[] light = self.isCenter()
                    ? new float[]{-omegaCenter[0], -omegaCenter[1] + 0.25f,
                            -omegaCenter[2] + 0.35f}
                    : null;
            drawSphere(model, self.planetColor[0], self.planetColor[1],
                    self.planetColor[2], self.planetRimColor[0],
                    self.planetRimColor[1], self.planetRimColor[2],
                    1f, time, touchPulse, light, 0f);
        }

        private void drawRingsAndOrbs(float time, float[] scene) {
            // Main tilted ring around the central planet.
            float[] ringModel = new float[16];
            Matrix.setIdentityM(ringModel, 0);
            Matrix.translateM(ringModel, 0, omegaCenter[0],
                    omegaCenter[1], omegaCenter[2]);
            float[] ringComposed = new float[16];
            Matrix.multiplyMM(ringComposed, 0, ringModel, 0, scene, 0);
            ringModel = ringComposed;
            Matrix.rotateM(ringModel, 0, 68f, 1f, 0f, 0f);
            Matrix.rotateM(ringModel, 0, 18f, 0f, 0f, 1f);
            Matrix.scaleM(ringModel, 0, 0.88f, 0.88f, 0.88f);
            drawRing(ringModel, self.planetRimColor[0],
                    self.planetRimColor[1], self.planetRimColor[2], 0.55f);

            for (int i = 0; i < Math.min(ORB_GEOMETRY.length,
                    orbConfigs.size()); i++) {
                float[] orb = ORB_GEOMETRY[i];
                float radius = orb[0];
                float tiltDeg = (float) Math.toDegrees(orb[1]);
                float angle = time * orb[2] + orb[3];
                float size = orb[4];
                // Brief pulse on the orb that was just tapped.
                if (i == highlightedOrb) {
                    float sinceTap = (System.nanoTime() - highlightStartNanos)
                            / 1_000_000_000f;
                    if (sinceTap < 0.45f) {
                        size *= 1f + 0.45f * (1f - sinceTap / 0.45f);
                    } else {
                        highlightedOrb = -1;
                    }
                }
                AgentConfig orbConfig = orbConfigs.get(i);
                float r = orbConfig.orbColor[0];
                float g = orbConfig.orbColor[1];
                float b = orbConfig.orbColor[2];

                float[] orbit = new float[16];
                Matrix.setIdentityM(orbit, 0);
                Matrix.translateM(orbit, 0, omegaCenter[0],
                        omegaCenter[1], omegaCenter[2]);
                float[] orbitComposed = new float[16];
                Matrix.multiplyMM(orbitComposed, 0, orbit, 0, scene, 0);
                orbit = orbitComposed;
                Matrix.rotateM(orbit, 0, tiltDeg, 1f, 0f, 0f);

                float[] orbRing = orbit.clone();
                Matrix.scaleM(orbRing, 0, radius, radius, radius);
                drawRing(orbRing, orbConfig.ringColor[0],
                        orbConfig.ringColor[1], orbConfig.ringColor[2], 0.28f);

                float x = (float) Math.cos(angle) * radius;
                float z = (float) Math.sin(angle) * radius;
                float[] model = orbit.clone();
                Matrix.translateM(model, 0, x, 0f, z);
                Matrix.scaleM(model, 0, size, size, size);
                drawSphere(model, r, g, b, Math.min(1f, r + 0.45f),
                        Math.min(1f, g + 0.45f), Math.min(1f, b + 0.45f),
                        0f, time, 0f,
                        new float[]{-omegaCenter[0],
                                -omegaCenter[1] + 0.25f,
                                -omegaCenter[2] + 0.35f}, 0f);
                // Green dot = that agent's APK is installed.
                boolean[] installed = installedOrbs;
                if (i < installed.length && installed[i]) {
                    float[] dot = orbit.clone();
                    Matrix.translateM(dot, 0, x + size * 0.85f,
                            size * 0.85f, z);
                    Matrix.scaleM(dot, 0, 0.042f, 0.042f, 0.042f);
                    drawSphere(dot, 0.15f, 0.95f, 0.35f,
                            0.6f, 1f, 0.7f, 0f, time, 0f, null, 0f);
                }
            }
        }

        private void drawRing(float[] model, float r, float g, float b, float alpha) {
            float[] mvp = multiply(vpMatrix, model);
            GLES20.glUseProgram(lineProgram);
            GLES20.glDepthMask(false);
            GLES20.glLineWidth(2f);
            setUniformMatrix(lineProgram, "uMVP", mvp);
            setUniform4(lineProgram, "uColor", r, g, b, alpha);
            int pos = GLES20.glGetAttribLocation(lineProgram, "aPos");
            ringVertices.position(0);
            GLES20.glEnableVertexAttribArray(pos);
            GLES20.glVertexAttribPointer(pos, 3, GLES20.GL_FLOAT, false, 12, ringVertices);
            GLES20.glDrawArrays(GLES20.GL_LINE_LOOP, 0, ringVertices.capacity() / 3);
            GLES20.glDisableVertexAttribArray(pos);
            GLES20.glDepthMask(true);
        }

        private void drawSphere(float[] model, float r, float g, float b,
                                float rimR, float rimG, float rimB,
                                float detail, float time, float touchPulse,
                                float[] lightDir, float emissive) {
            float[] mvp = multiply(vpMatrix, model);
            GLES20.glUseProgram(sphereProgram);
            setUniformMatrix(sphereProgram, "uMVP", mvp);
            setUniformMatrix(sphereProgram, "uModel", model);
            setUniform3(sphereProgram, "uColor", r, g, b);
            setUniform3(sphereProgram, "uRimColor", rimR, rimG, rimB);
            setUniform3(sphereProgram, "uCamPos", 0f, 0f, distance);
            // Key light leans with dragging (lightShift), resting
            // upper-left-front so the terminator rakes across the disc.
            if (lightDir != null) {
                setUniform3(sphereProgram, "uLightDir",
                        lightDir[0] + lightShiftX,
                        lightDir[1] + lightShiftY, lightDir[2]);
            } else {
                setUniform3(sphereProgram, "uLightDir",
                        -0.55f + lightShiftX, 0.72f + lightShiftY, 0.68f);
            }
            setUniformFloat(sphereProgram, "uEmissive", emissive);
            setUniformFloat(sphereProgram, "uDetail", detail);
            setUniformFloat(sphereProgram, "uTime", time);
            setUniformFloat(sphereProgram, "uPulse", touchPulse);

            int pos = GLES20.glGetAttribLocation(sphereProgram, "aPos");
            int normal = GLES20.glGetAttribLocation(sphereProgram, "aNormal");
            sphereVertices.position(0);
            GLES20.glEnableVertexAttribArray(pos);
            GLES20.glVertexAttribPointer(pos, 3, GLES20.GL_FLOAT, false, 24, sphereVertices);
            sphereVertices.position(3);
            GLES20.glEnableVertexAttribArray(normal);
            GLES20.glVertexAttribPointer(normal, 3, GLES20.GL_FLOAT, false, 24, sphereVertices);
            sphereIndices.position(0);
            GLES20.glDrawElements(GLES20.GL_TRIANGLES, sphereIndexCount,
                    GLES20.GL_UNSIGNED_SHORT, sphereIndices);
            GLES20.glDisableVertexAttribArray(pos);
            GLES20.glDisableVertexAttribArray(normal);
        }

        // --------------------------------------------------------------
        // Geometry builders
        // --------------------------------------------------------------

        private void buildSphere(int lonSegments, int latSegments) {
            int vertexCount = (lonSegments + 1) * (latSegments + 1);
            float[] vertices = new float[vertexCount * 6];
            int v = 0;
            for (int lat = 0; lat <= latSegments; lat++) {
                double theta = Math.PI * lat / latSegments;
                double sinTheta = Math.sin(theta);
                double cosTheta = Math.cos(theta);
                for (int lon = 0; lon <= lonSegments; lon++) {
                    double phi = 2 * Math.PI * lon / lonSegments;
                    float x = (float) (Math.cos(phi) * sinTheta);
                    float y = (float) cosTheta;
                    float z = (float) (Math.sin(phi) * sinTheta);
                    vertices[v++] = x;
                    vertices[v++] = y;
                    vertices[v++] = z;
                    vertices[v++] = x;
                    vertices[v++] = y;
                    vertices[v++] = z;
                }
            }
            short[] indices = new short[lonSegments * latSegments * 6];
            int i = 0;
            for (int lat = 0; lat < latSegments; lat++) {
                for (int lon = 0; lon < lonSegments; lon++) {
                    int a = lat * (lonSegments + 1) + lon;
                    int b = a + lonSegments + 1;
                    indices[i++] = (short) a;
                    indices[i++] = (short) b;
                    indices[i++] = (short) (a + 1);
                    indices[i++] = (short) (a + 1);
                    indices[i++] = (short) b;
                    indices[i++] = (short) (b + 1);
                }
            }
            sphereVertices = floatBuffer(vertices);
            ByteBuffer bb = ByteBuffer.allocateDirect(indices.length * 2);
            bb.order(ByteOrder.nativeOrder());
            sphereIndices = bb.asShortBuffer();
            sphereIndices.put(indices);
            sphereIndices.position(0);
            sphereIndexCount = indices.length;
        }

        private void buildStars(int count) {
            starCount = count;
            float[] vertices = new float[count * 4];
            Random random = new Random(42);
            for (int i = 0; i < count; i++) {
                // Random direction, pushed onto a distant shell.
                double u = random.nextDouble() * 2 - 1;
                double phi = random.nextDouble() * 2 * Math.PI;
                double s = Math.sqrt(1 - u * u);
                float radius = 18f + random.nextFloat() * 14f;
                vertices[i * 4] = (float) (s * Math.cos(phi)) * radius;
                vertices[i * 4 + 1] = (float) u * radius;
                vertices[i * 4 + 2] = (float) (s * Math.sin(phi)) * radius;
                vertices[i * 4 + 3] = random.nextFloat() * 6.283f;
            }
            starVertices = floatBuffer(vertices);
        }

        private void buildRing(int segments) {
            float[] vertices = new float[segments * 3];
            for (int i = 0; i < segments; i++) {
                double angle = 2 * Math.PI * i / segments;
                vertices[i * 3] = (float) Math.cos(angle);
                vertices[i * 3 + 1] = 0f;
                vertices[i * 3 + 2] = (float) Math.sin(angle);
            }
            ringVertices = floatBuffer(vertices);
        }

        // --------------------------------------------------------------
        // GL helpers
        // --------------------------------------------------------------

        private static FloatBuffer floatBuffer(float[] data) {
            ByteBuffer bb = ByteBuffer.allocateDirect(data.length * 4);
            bb.order(ByteOrder.nativeOrder());
            FloatBuffer fb = bb.asFloatBuffer();
            fb.put(data);
            fb.position(0);
            return fb;
        }

        private static float[] multiply(float[] a, float[] b) {
            float[] out = new float[16];
            Matrix.multiplyMM(out, 0, a, 0, b, 0);
            return out;
        }

        private static void setUniformMatrix(int program, String name, float[] matrix) {
            int loc = GLES20.glGetUniformLocation(program, name);
            GLES20.glUniformMatrix4fv(loc, 1, false, matrix, 0);
        }

        private static void setUniformFloat(int program, String name, float value) {
            int loc = GLES20.glGetUniformLocation(program, name);
            GLES20.glUniform1f(loc, value);
        }

        private static void setUniform3(int program, String name,
                                        float x, float y, float z) {
            int loc = GLES20.glGetUniformLocation(program, name);
            GLES20.glUniform3f(loc, x, y, z);
        }

        private static void setUniform4(int program, String name,
                                        float x, float y, float z, float w) {
            int loc = GLES20.glGetUniformLocation(program, name);
            GLES20.glUniform4f(loc, x, y, z, w);
        }

        private static int buildProgram(String vertexSource, String fragmentSource) {
            int vertex = compileShader(GLES20.GL_VERTEX_SHADER, vertexSource);
            int fragment = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource);
            int program = GLES20.glCreateProgram();
            GLES20.glAttachShader(program, vertex);
            GLES20.glAttachShader(program, fragment);
            GLES20.glLinkProgram(program);
            int[] status = new int[1];
            GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0);
            if (status[0] == 0) {
                Log.e(TAG, "Program link failed: " + GLES20.glGetProgramInfoLog(program));
            }
            return program;
        }

        private static int compileShader(int type, String source) {
            int shader = GLES20.glCreateShader(type);
            GLES20.glShaderSource(shader, source);
            GLES20.glCompileShader(shader);
            int[] status = new int[1];
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0);
            if (status[0] == 0) {
                Log.e(TAG, "Shader compile failed: " + GLES20.glGetShaderInfoLog(shader));
            }
            return shader;
        }

        // --------------------------------------------------------------
        // Shaders
        // --------------------------------------------------------------

        private static final String SPHERE_VERTEX =
                "attribute vec3 aPos;\n"
                        + "attribute vec3 aNormal;\n"
                        + "uniform mat4 uMVP;\n"
                        + "uniform mat4 uModel;\n"
                        + "varying vec3 vNormal;\n"
                        + "varying vec3 vWorldPos;\n"
                        + "varying vec3 vLocalPos;\n"
                        + "void main() {\n"
                        + "  vec4 world = uModel * vec4(aPos, 1.0);\n"
                        + "  vWorldPos = world.xyz;\n"
                        + "  vLocalPos = aPos;\n"
                        + "  vNormal = normalize((uModel * vec4(aNormal, 0.0)).xyz);\n"
                        + "  gl_Position = uMVP * vec4(aPos, 1.0);\n"
                        + "}\n";

        // Rich planet shading (Alpha v3.1): wrap diffuse with a soft
        // terminator, procedural value-noise surface (continent-like
        // mottling + subtle latitudinal banding + polar lightening,
        // only when uDetail=1), dark night side with a faint
        // agent-color glow, warm terminator band, fresnel atmosphere
        // rim, and a Blinn specular highlight. The surface pattern
        // lives in object space, so it rotates with the planet.
        private static final String SPHERE_FRAGMENT =
                "precision mediump float;\n"
                        + "uniform vec3 uColor;\n"
                        + "uniform vec3 uRimColor;\n"
                        + "uniform vec3 uCamPos;\n"
                        + "uniform vec3 uLightDir;\n"
                        + "uniform float uDetail;\n"
                        + "uniform float uTime;\n"
                        + "uniform float uPulse;\n"
                        + "uniform float uEmissive;\n"
                        + "varying vec3 vNormal;\n"
                        + "varying vec3 vWorldPos;\n"
                        + "varying vec3 vLocalPos;\n"
                        + "float hash(vec3 p) {\n"
                        + "  p = fract(p * 0.3183099 + vec3(0.1, 0.17, 0.13));\n"
                        + "  p *= 17.0;\n"
                        + "  return fract(p.x * p.y * p.z * (p.x + p.y + p.z));\n"
                        + "}\n"
                        + "float noise(vec3 p) {\n"
                        + "  vec3 i = floor(p);\n"
                        + "  vec3 f = fract(p);\n"
                        + "  f = f * f * (3.0 - 2.0 * f);\n"
                        + "  return mix(\n"
                        + "    mix(mix(hash(i), hash(i + vec3(1,0,0)), f.x),\n"
                        + "        mix(hash(i + vec3(0,1,0)), hash(i + vec3(1,1,0)), f.x), f.y),\n"
                        + "    mix(mix(hash(i + vec3(0,0,1)), hash(i + vec3(1,0,1)), f.x),\n"
                        + "        mix(hash(i + vec3(0,1,1)), hash(i + vec3(1,1,1)), f.x), f.y),\n"
                        + "    f.z);\n"
                        + "}\n"
                        + "float fbm(vec3 p) {\n"
                        + "  float v = 0.0;\n"
                        + "  float a = 0.55;\n"
                        + "  for (int i = 0; i < 4; i++) {\n"
                        + "    v += a * noise(p);\n"
                        + "    p = p * 2.13 + vec3(5.2, 1.3, 2.8);\n"
                        + "    a *= 0.5;\n"
                        + "  }\n"
                        + "  return v;\n"
                        + "}\n"
                        + "void main() {\n"
                        + "  vec3 n = normalize(vNormal);\n"
                        + "  vec3 lightDir = normalize(uLightDir);\n"
                        + "  vec3 viewDir = normalize(uCamPos - vWorldPos);\n"
                        + "  float ndl = dot(n, lightDir);\n"
                        // Soft terminator + wrap so shading rolls off
                        // gradually instead of a hard day/night edge.
                        + "  float terminator = smoothstep(-0.28, 0.5, ndl);\n"
                        + "  float wrap = clamp((ndl + 0.45) / 1.45, 0.0, 1.0);\n"
                        + "  float diffuse = terminator * (0.35 + 0.65 * wrap);\n"
                        // Procedural surface in object space.
                        + "  vec3 lp = normalize(vLocalPos);\n"
                        + "  float continents = fbm(lp * 3.1 + vec3(0.0, uTime * 0.004, 0.0));\n"
                        + "  float detailNoise = fbm(lp * 9.0);\n"
                        + "  float land = smoothstep(0.42, 0.72, continents);\n"
                        + "  float bands = 0.5 + 0.5 * sin(lp.y * 16.0 + continents * 5.0);\n"
                        + "  float polar = smoothstep(0.72, 0.96, abs(lp.y));\n"
                        + "  vec3 deep = uColor * 1.5;\n"
                        + "  vec3 vivid = clamp(uRimColor * 0.92, 0.0, 1.0);\n"
                        + "  vec3 surface = mix(deep, vivid, land * 0.85);\n"
                        + "  surface *= 0.82 + 0.36 * detailNoise;\n"
                        + "  surface *= 1.0 - 0.10 * bands * uDetail;\n"
                        + "  surface = mix(surface, mix(vivid, vec3(1.0), 0.55), polar * 0.45 * uDetail);\n"
                        + "  surface = mix(uColor, surface, uDetail);\n"
                        // Night side: near-black with faint agent glow.
                        + "  vec3 night = uColor * 0.35 + uRimColor * 0.045;\n"
                        + "  vec3 color = mix(night, surface * (0.30 + 1.05 * diffuse), terminator);\n"
                        // Warm band hugging the terminator.
                        + "  float termBand = exp(-ndl * ndl * 9.0);\n"
                        + "  color += uRimColor * termBand * 0.20 * uDetail;\n"
                        // Specular sun glint.
                        + "  vec3 halfVec = normalize(lightDir + viewDir);\n"
                        + "  float specular = pow(max(dot(n, halfVec), 0.0), 64.0);\n"
                        + "  color += specular * terminator * (0.35 + 0.45 * uDetail) * vec3(1.0, 0.97, 0.94);\n"
                        // Fresnel atmosphere rim, stronger on the lit
                        // side and swelling with the touch pulse.
                        + "  float fresnel = pow(1.0 - max(dot(n, viewDir), 0.0), 3.0);\n"
                        + "  float atmo = fresnel * (0.30 + 0.85 * terminator);\n"
                        + "  color += uRimColor * atmo * (0.75 + 0.55 * uPulse);\n"
                        + "  color += uRimColor * uPulse * 0.10;\n"
                        + "  color += (uColor * 0.75 + uRimColor * 0.55) * uEmissive;\n"
                        + "  gl_FragColor = vec4(color, 1.0);\n"
                        + "}\n";

        private static final String STAR_VERTEX =
                "attribute vec3 aPos;\n"
                        + "attribute float aPhase;\n"
                        + "uniform mat4 uMVP;\n"
                        + "uniform float uTime;\n"
                        + "varying float vAlpha;\n"
                        + "void main() {\n"
                        + "  gl_Position = uMVP * vec4(aPos, 1.0);\n"
                        + "  float twinkle = 0.55 + 0.45 * sin(uTime * 1.7 + aPhase * 7.0);\n"
                        + "  vAlpha = twinkle;\n"
                        + "  gl_PointSize = 2.0 + 2.6 * fract(aPhase * 0.618) * twinkle;\n"
                        + "}\n";

        private static final String STAR_FRAGMENT =
                "precision mediump float;\n"
                        + "varying float vAlpha;\n"
                        + "void main() {\n"
                        + "  vec2 c = gl_PointCoord - vec2(0.5);\n"
                        + "  float d = length(c) * 2.0;\n"
                        + "  float a = smoothstep(1.0, 0.15, d) * vAlpha;\n"
                        + "  gl_FragColor = vec4(vec3(0.92, 0.95, 1.0), a);\n"
                        + "}\n";

        private static final String LINE_VERTEX =
                "attribute vec3 aPos;\n"
                        + "uniform mat4 uMVP;\n"
                        + "void main() { gl_Position = uMVP * vec4(aPos, 1.0); }\n";

        private static final String LINE_FRAGMENT =
                "precision mediump float;\n"
                        + "uniform vec4 uColor;\n"
                        + "void main() { gl_FragColor = uColor; }\n";

        private static final String GLOW_VERTEX =
                "attribute vec2 aPos;\n"
                        + "uniform mat4 uMVP;\n"
                        + "varying vec2 vPos;\n"
                        + "void main() {\n"
                        + "  vPos = aPos;\n"
                        + "  gl_Position = uMVP * vec4(aPos, 0.0, 1.0);\n"
                        + "}\n";

        private static final String GLOW_FRAGMENT =
                "precision mediump float;\n"
                        + "uniform vec4 uColor;\n"
                        + "uniform float uSpark;\n"
                        + "varying vec2 vPos;\n"
                        + "void main() {\n"
                        + "  float d = length(vPos);\n"
                        + "  float glow = pow(max(1.0 - d, 0.0), 2.2);\n"
                        + "  float diamond = pow(max(1.0 - (abs(vPos.x) + abs(vPos.y)), 0.0), 2.0);\n"
                        + "  float streak = pow(max(1.0 - abs(vPos.x), 0.0), 14.0)\n"
                        + "      * pow(max(1.0 - abs(vPos.y), 0.0), 2.0)\n"
                        + "      + pow(max(1.0 - abs(vPos.y), 0.0), 14.0)\n"
                        + "      * pow(max(1.0 - abs(vPos.x), 0.0), 2.0);\n"
                        + "  float shape = mix(glow, clamp(diamond + streak, 0.0, 1.0), uSpark);\n"
                        + "  gl_FragColor = vec4(uColor.rgb, uColor.a * shape);\n"
                        + "}\n";
    }
}
