package com.limelight.look;

import android.graphics.Rect;

import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowViewGroup;

/**
 * A window whose edges nobody drags. Robolectric tells Android 13's windows so (resize mode 0)
 * whenever the system's bars change, as when a screen of ours hides them; the window then starts a
 * thread that draws behind it, and at the end of a test Robolectric waits for that thread, now and
 * then for ever. Every test has this one (robolectric.properties).
 */
@Implements(className = "com.android.internal.policy.DecorView", isInAndroidSdk = false)
public class StillWindow extends ShadowViewGroup {

    @Implementation
    protected void onWindowDragResizeStart(Rect bounds, boolean fullscreen, Rect systemInsets, Rect stableInsets, int mode) {
    }
}
