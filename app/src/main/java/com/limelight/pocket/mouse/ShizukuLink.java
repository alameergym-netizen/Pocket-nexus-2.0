package com.limelight.pocket.mouse;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.RemoteException;

import androidx.annotation.RequiresApi;

import com.limelight.BuildConfig;

import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import rikka.shizuku.Shizuku;

/**
 * Shizuku, a free app that starts programs as Android's shell for the apps its owner allows: the
 * way to a real mouse where the handheld's maker has none of its own.
 */
@RequiresApi(Build.VERSION_CODES.O)
final class ShizukuLink {
    static final int NOT_HERE = 0;
    static final int NOT_RUNNING = 1;
    static final int NOT_ALLOWED = 2;
    static final int READY = 3;

    private static final String APP = "moe.shizuku.privileged.api";
    static final String PAGE = "https://shizuku.rikka.app/download/";
    private static final int START_MS = 8000;

    private ShizukuLink() {
    }

    static int state(Context context) {
        try {
            if (Shizuku.pingBinder() && !Shizuku.isPreV11()) {
                return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED ? READY : NOT_ALLOWED;
            }
        } catch (RuntimeException ignored) {
            // (it ended just now)
        }
        return open(context) != null ? NOT_RUNNING : NOT_HERE;
    }

    /** Its own screen, where it is started; null: it isn't installed. */
    static Intent open(Context context) {
        return context.getPackageManager().getLaunchIntentForPackage(APP);
    }

    /** Asks its owner whether this app may use it; then is told what they said. */
    static void ask(Runnable then) {
        try {
            Shizuku.addRequestPermissionResultListener(new Shizuku.OnRequestPermissionResultListener() {
                @Override
                public void onRequestPermissionResult(int code, int result) {
                    Shizuku.removeRequestPermissionResultListener(this);
                    then.run();
                }
            }, new Handler(Looper.getMainLooper()));
            Shizuku.requestPermission(1);
        } catch (RuntimeException ignored) {
            then.run();
        }
    }

    /** Starts the helper and waits for it (not on the main thread). */
    static RealMouse.Helper start(Context context) throws IOException {
        Held held = new Held(new Shizuku.UserServiceArgs(new ComponentName(context, MouseHelper.class))
                .daemon(false).processNameSuffix("mouse").tag("mouse").version(BuildConfig.VERSION_CODE));
        try {
            Shizuku.bindUserService(held.args, held);
            if (held.here.await(START_MS, TimeUnit.MILLISECONDS) && held.helper != null) {
                return held;
            }
        } catch (InterruptedException | RuntimeException e) {
            held.end();
            throw new IOException("Shizuku refused: " + e);
        }
        held.end();
        throw new IOException("Shizuku didn't start the helper");
    }

    /** The helper as Shizuku hands it over. */
    private static final class Held implements RealMouse.Helper, ServiceConnection {
        final Shizuku.UserServiceArgs args;
        final CountDownLatch here = new CountDownLatch(1);
        volatile IBinder helper;

        Held(Shizuku.UserServiceArgs args) {
            this.args = args;
        }

        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            helper = service;
            here.countDown();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            helper = null;
        }

        private String send(int code, int flags, int... words) throws IOException {
            IBinder to = helper;
            if (to == null) {
                throw new IOException("the helper is gone");
            }
            Parcel ask = Parcel.obtain();
            Parcel answer = flags == 0 ? Parcel.obtain() : null;
            try {
                for (int word : words) {
                    ask.writeInt(word);
                }
                if (!to.transact(code, ask, answer, flags)) {
                    throw new IOException("the helper refused");
                }
                return answer != null ? answer.readString() : null;
            } catch (RemoteException | RuntimeException e) {
                throw new IOException(e);
            } finally {
                ask.recycle();
                if (answer != null) {
                    answer.recycle();
                }
            }
        }

        @Override
        public String show() throws IOException {
            return send(MouseHelper.SHOW, 0);
        }

        @Override
        public void tell(int what, int a, int b, int c) throws IOException {
            send(MouseHelper.TELL, IBinder.FLAG_ONEWAY, what, a, b, c);
        }

        @Override
        public void hide() throws IOException {
            send(MouseHelper.HIDE, 0); // (waited for, or the next show could overtake it)
        }

        @Override
        public void end() {
            try {
                Shizuku.unbindUserService(args, this, true);
            } catch (RuntimeException ignored) {
                // (Shizuku itself ended, and the helper with it)
            }
        }
    }
}
