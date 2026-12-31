package com.limelight.pocket.mouse;

import android.annotation.SuppressLint;
import android.content.Context;
import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.os.IBinder;
import android.os.Parcel;
import android.os.Process;
import android.os.RemoteException;
import android.os.SystemClock;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructPollfd;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

/**
 * The handheld maker's own service: Retroid ships one that starts a program for whichever app asks
 * (their button and performance tools need it). It is asked for one thing only, to start our
 * helper (MouseHelper), which then calls us back on a socket.
 */
final class MakerService {
    private static final String NAME = "PServerBinder";
    /** It cuts off what is longer. */
    static final int LONGEST = 255;
    /** A program of Android's takes a good half second to start. */
    private static final int START_MS = 4000;

    private MakerService() {
    }

    /** null: this handheld has none, or it is not for apps. */
    @SuppressLint({"PrivateApi", "DiscouragedPrivateApi"})
    private static IBinder find() {
        try {
            return (IBinder) Class.forName("android.os.ServiceManager").getMethod("checkService", String.class)
                    .invoke(null, NAME);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    static boolean here() {
        IBinder service = find();
        return service != null && service.isBinderAlive();
    }

    /** What starts the helper: apart from the service, so it doesn't end with whoever started it. */
    static String command(String apk, String socket, int uid) {
        return "CLASSPATH='" + apk + "' nohup setsid /system/bin/app_process /system/bin "
                + MouseHelper.class.getName() + " " + socket + " " + uid + " >/dev/null 2>&1 </dev/null &";
    }

    private static void run(String command) throws IOException {
        if (command.getBytes(StandardCharsets.UTF_8).length > LONGEST) {
            throw new IOException("the app's own path is too long");
        }
        IBinder service = find();
        if (service == null) {
            throw new IOException("the maker's service is gone");
        }
        Parcel ask = Parcel.obtain();
        Parcel answer = Parcel.obtain();
        try {
            // "0": it needn't wait for what the program prints
            ask.writeStringArray(new String[]{command, "0"});
            if (!service.transact(0, ask, answer, 0)) {
                throw new IOException("the maker's service refused");
            }
        } catch (RemoteException | RuntimeException e) {
            throw new IOException("the maker's service refused: " + e);
        } finally {
            ask.recycle();
            answer.recycle();
        }
    }

    /** Starts the helper and waits for its call (not on the main thread). */
    static RealMouse.Helper start(Context context) throws IOException {
        String name = "pn" + Long.toHexString(new SecureRandom().nextLong() >>> 24);
        LocalServerSocket door = new LocalServerSocket(name);
        try {
            run(command(context.getApplicationInfo().sourceDir, name, Process.myUid()));
            StructPollfd knock = new StructPollfd();
            knock.fd = door.getFileDescriptor();
            knock.events = (short) OsConstants.POLLIN;
            long until = SystemClock.elapsedRealtime() + START_MS;
            while (true) {
                int left = (int) (until - SystemClock.elapsedRealtime());
                if (left <= 0 || Os.poll(new StructPollfd[]{knock}, left) <= 0) {
                    throw new IOException("the helper didn't start");
                }
                LocalSocket caller = door.accept();
                int who = caller.getPeerCredentials().getUid();
                if (who == MouseHelper.SHELL || who == MouseHelper.ROOT) {
                    return new Wire(caller);
                }
                caller.close(); // (somebody else)
            }
        } catch (ErrnoException e) {
            throw new IOException(e);
        } finally {
            door.close();
        }
    }

    /** The helper at the other end of the socket. */
    private static final class Wire implements RealMouse.Helper {
        private final LocalSocket socket;
        private final OutputStream out;
        private final DataInputStream in;
        private final ByteBuffer words = ByteBuffer.allocate(5 * 4);

        Wire(LocalSocket socket) throws IOException {
            this.socket = socket;
            socket.setSoTimeout(START_MS);
            out = socket.getOutputStream();
            in = new DataInputStream(socket.getInputStream());
        }

        private synchronized void send(int code, int what, int a, int b, int c) throws IOException {
            words.clear();
            words.putInt(code).putInt(what).putInt(a).putInt(b).putInt(c);
            out.write(words.array());
        }

        @Override
        public String show() throws IOException {
            send(MouseHelper.SHOW, 0, 0, 0, 0);
            return in.readUTF();
        }

        @Override
        public void tell(int what, int a, int b, int c) throws IOException {
            send(MouseHelper.TELL, what, a, b, c);
        }

        @Override
        public void hide() throws IOException {
            send(MouseHelper.HIDE, 0, 0, 0, 0);
        }

        @Override
        public void end() {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
    }
}
