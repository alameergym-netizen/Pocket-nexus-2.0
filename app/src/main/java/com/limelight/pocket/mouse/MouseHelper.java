package com.limelight.pocket.mouse;

import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.system.ErrnoException;
import android.system.Os;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * Android lets no app make a mouse, but it lets its own shell: this small program runs as that,
 * started for us by the handheld maker's service (main, below) or by Shizuku (which makes one of
 * these and hands it over). All it can do is what MouseHand can: move, click, turn the wheel and
 * press a few keys, for this app alone; it ends when the app does.
 */
public final class MouseHelper extends Binder {
    /** Plugs the mouse in; answers with what went wrong ("": nothing). */
    static final int SHOW = IBinder.FIRST_CALL_TRANSACTION;
    static final int HIDE = IBinder.FIRST_CALL_TRANSACTION + 1;
    /** Something for MouseHand: what, and three numbers. */
    static final int TELL = IBinder.FIRST_CALL_TRANSACTION + 2;
    /** (the code Shizuku ends a helper with) */
    private static final int END = 16777115;

    static final int ROOT = 0;
    static final int SHELL = 2000;

    private final MouseHand hand = new MouseHand();
    /** The app it works for: the first one to call (Shizuku hands it to nobody else). */
    private int owner = -1;

    /** (Shizuku makes it) */
    public MouseHelper() {
    }

    @Override
    protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
        if (code == END) {
            hand.hide();
            System.exit(0);
            return true;
        }
        if (code != SHOW && code != HIDE && code != TELL) {
            return super.onTransact(code, data, reply, flags);
        }
        synchronized (this) {
            int caller = Binder.getCallingUid();
            if (owner == -1) {
                owner = caller;
            }
            if (caller != owner) {
                return false;
            }
        }
        if (code == TELL) {
            hand.tell(data.readInt(), data.readInt(), data.readInt(), data.readInt());
        }
        else if (code == HIDE) {
            hand.hide();
        }
        else {
            String wrong = hand.show();
            if (reply != null) {
                reply.writeString(wrong);
            }
        }
        return true;
    }

    /** Started by the maker's service: the name of the app's socket, and who the app is (its user id). */
    public static void main(String[] args) {
        MouseHelper helper = new MouseHelper();
        helper.hand.open(); // (if that fails, it says why when it is asked for the mouse)
        giveUpRoot();
        try (LocalSocket app = new LocalSocket()) {
            app.connect(new LocalSocketAddress(args[0]));
            if (app.getPeerCredentials().getUid() == Integer.parseInt(args[1])) {
                helper.serve(new DataInputStream(new BufferedInputStream(app.getInputStream(), 512)),
                        new DataOutputStream(app.getOutputStream()));
            }
        } catch (IOException | RuntimeException ignored) {
            // The app is gone (or it never was the app)
        }
        helper.hand.hide();
        System.exit(0);
    }

    /** The maker's service starts programs as root. Only opening the ports needed that: it goes on as the shell. */
    private static void giveUpRoot() {
        if (Os.getuid() == ROOT) {
            try {
                Os.setgid(SHELL);
                Os.setuid(SHELL);
            } catch (ErrnoException ignored) {
            }
        }
    }

    /** Does what the app says until it says no more. */
    private void serve(DataInputStream in, DataOutputStream out) throws IOException {
        while (true) {
            int code = in.readInt();
            int what = in.readInt();
            int a = in.readInt();
            int b = in.readInt();
            int c = in.readInt();
            if (code == SHOW) {
                out.writeUTF(hand.show());
                out.flush();
            }
            else if (code == HIDE) {
                hand.hide();
            }
            else if (code == TELL) {
                hand.tell(what, a, b, c);
            }
        }
    }
}
