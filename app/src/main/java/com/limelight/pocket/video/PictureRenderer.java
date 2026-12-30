package com.limelight.pocket.video;

import android.graphics.SurfaceTexture;
import android.opengl.EGL14;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.view.Surface;

import com.limelight.LimeLog;
import com.limelight.utils.Stereo3DRenderer;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.concurrent.atomic.AtomicInteger;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * Shows the stream with the picture settings: the decoder draws into a texture, and each frame
 * goes to the screen through {@link PictureShader} in a single pass, the moment it arrives. A
 * frame that comes before the last one was shown replaces it, so none wait in a line. If the GPU
 * won't take the shader the frames are shown as they are.
 */
public class PictureRenderer implements GLSurfaceView.Renderer, SurfaceTexture.OnFrameAvailableListener {

    private final GLSurfaceView view;
    private final Stereo3DRenderer.OnSurfaceReadyListener listener;
    private final int width;
    private final int height;
    private final Handler main = new Handler(Looper.getMainLooper());
    // Told of new frames on its own thread: the main one may be busy with the menu
    private final HandlerThread frames = new HandlerThread("pocket-picture", Process.THREAD_PRIORITY_DISPLAY);
    private final Handler framesHandler;
    private final AtomicInteger pending = new AtomicInteger();
    private final float[] texMatrix = new float[16];
    private final FloatBuffer quad;

    private volatile Picture picture;
    private SurfaceTexture surfaceTexture;
    private Surface videoSurface;
    private boolean announced;
    private int texture;
    private int pictureProgram;
    private int plainProgram;
    private boolean anyFrame;
    private int viewW = 1;
    private int viewH = 1;

    public PictureRenderer(GLSurfaceView view, Stereo3DRenderer.OnSurfaceReadyListener listener, int width, int height,
                           Picture picture) {
        this.view = view;
        this.listener = listener;
        this.width = Math.max(64, width);
        this.height = Math.max(64, height);
        this.picture = picture;
        frames.start();
        framesHandler = new Handler(frames.getLooper());
        quad = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        quad.put(new float[]{-1, -1, 1, -1, -1, 1, 1, 1}).position(0);
    }

    /** From any thread; the frame on the screen changes at once. */
    public void setPicture(Picture p) {
        picture = p;
        view.requestRender();
    }

    @Override
    public void onSurfaceCreated(GL10 unused, EGLConfig config) {
        anyFrame = false;
        int[] t = new int[1];
        GLES20.glGenTextures(1, t, 0);
        texture = t[0];
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texture);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);

        if (surfaceTexture != null) {
            surfaceTexture.release();
        }
        surfaceTexture = new SurfaceTexture(texture);
        surfaceTexture.setDefaultBufferSize(width, height);
        surfaceTexture.setOnFrameAvailableListener(this, framesHandler);
        final Surface previous = videoSurface;
        videoSurface = new Surface(surfaceTexture);
        if (previous != null) {
            previous.release();
        }
        pictureProgram = PictureShader.program();
        plainProgram = FrameGenRenderer.program(FrameGenRenderer.VS_OES, FrameGenRenderer.FS_OES);
        LimeLog.info("Picture: " + (pictureProgram != 0 ? picture : "shader not taken, shown as it is"));

        if (!announced) {
            announced = true;
            final Surface surface = videoSurface;
            main.post(() -> listener.onStereo3DSurfaceReady(surface));
        }
    }

    @Override
    public void onSurfaceChanged(GL10 unused, int w, int h) {
        viewW = Math.max(1, w);
        viewH = Math.max(1, h);
        // Never wait for the screen: the newest frame wins (Android doesn't tear)
        EGL14.eglSwapInterval(EGL14.eglGetCurrentDisplay(), 0);
    }

    @Override
    public void onFrameAvailable(SurfaceTexture st) {
        pending.incrementAndGet();
        view.requestRender();
    }

    @Override
    public void onDrawFrame(GL10 unused) {
        int n = pending.getAndSet(0);
        if (surfaceTexture != null) {
            try {
                for (int i = 0; i < n; i++) {
                    surfaceTexture.updateTexImage();
                    anyFrame = true;
                }
            } catch (RuntimeException e) {
                LimeLog.warning("Picture: " + e);
            }
        }
        GLES20.glViewport(0, 0, viewW, viewH);
        Picture p = picture;
        int program = pictureProgram != 0 && !p.isOff() ? pictureProgram : plainProgram;
        if (surfaceTexture == null || !anyFrame || program == 0) {
            GLES20.glClearColor(0, 0, 0, 1);
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
            return;
        }
        surfaceTexture.getTransformMatrix(texMatrix);
        GLES20.glUseProgram(program);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texture);
        GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "uTex"), 0);
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(program, "uTexMatrix"), 1, false, texMatrix, 0);
        if (program == pictureProgram) {
            PictureShader.apply(program, p, width, height);
        }
        quad.position(0);
        GLES20.glEnableVertexAttribArray(0);
        GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 0, quad);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
    }

    /** The stream is going away. */
    public void release() {
        view.queueEvent(() -> {
            if (surfaceTexture != null) {
                surfaceTexture.release();
                surfaceTexture = null;
            }
        });
        Surface s = videoSurface;
        videoSurface = null;
        if (s != null) {
            s.release();
        }
        frames.quitSafely();
    }
}
