package com.limelight.pocket.mouse;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.Build;

import androidx.annotation.RequiresApi;

import java.util.ArrayDeque;

/**
 * A finger on the screen that isn't there: put down, moved and lifted through Android's own way
 * of touching for someone. What it is told is done in order, one stretch after the other, each
 * begun where the last one ended (Android refuses a stretch that starts anywhere else, so places
 * are whole pixels).
 */
@RequiresApi(Build.VERSION_CODES.O)
final class VirtualFinger {

    /** Who hands a touch to Android; false when it won't take it. */
    interface Touch {
        boolean touch(GestureDescription gesture, AccessibilityService.GestureResultCallback done);
    }

    /** How long a stretch of movement takes: about as far apart as a real finger's reports. */
    private static final int STRETCH_MS = 8;

    private static final int DOWN = 0;
    private static final int MOVE = 1;
    private static final int UP = 2;

    private static final class Step {
        final int kind;
        int x;
        int y;
        final Runnable after;

        Step(int kind, int x, int y, Runnable after) {
            this.kind = kind;
            this.x = x;
            this.y = y;
            this.after = after;
        }
    }

    private final Touch touch;
    private final ArrayDeque<Step> todo = new ArrayDeque<>();
    /** The stretch it is on the screen with; null: it is lifted. */
    private GestureDescription.StrokeDescription last;
    private int atX;
    private int atY;
    private boolean busy;
    private boolean going;

    VirtualFinger(Touch touch) {
        this.touch = touch;
    }

    void down(float x, float y) {
        todo.add(new Step(DOWN, whole(x), whole(y), null));
        go();
    }

    /** Where it should be now: only the newest place counts while an earlier move is on its way. */
    void move(float x, float y) {
        Step newest = todo.peekLast();
        if (newest != null && newest.kind == MOVE) {
            newest.x = whole(x);
            newest.y = whole(y);
            return;
        }
        todo.add(new Step(MOVE, whole(x), whole(y), null));
        go();
    }

    /** Lifts it where it is; then runs after (which runs too when it was gone already). */
    void up(Runnable after) {
        todo.add(new Step(UP, 0, 0, after));
        go();
    }

    private static int whole(float v) {
        return Math.max(0, Math.round(v));
    }

    private void go() {
        if (going) {
            return; // (an answer that came while it was still being sent)
        }
        going = true;
        while (!busy && !todo.isEmpty()) {
            Step step = todo.poll();
            if (step.kind == DOWN) {
                atX = step.x;
                atY = step.y;
                send(new GestureDescription.StrokeDescription(path(atX, atY), 0, 1, true), null);
            }
            else if (last == null) {
                // Gone already: Android took it away (a real finger touched the screen)
                if (step.after != null) {
                    step.after.run();
                }
            }
            else if (step.kind == UP) {
                send(last.continueStroke(path(atX, atY), 0, 1, false), step.after);
            }
            else if (step.x != atX || step.y != atY) {
                Path way = path(atX, atY);
                way.lineTo(step.x, step.y);
                atX = step.x;
                atY = step.y;
                send(last.continueStroke(way, 0, STRETCH_MS, true), null);
            }
        }
        going = false;
    }

    private static Path path(int x, int y) {
        Path p = new Path();
        p.moveTo(x, y);
        return p;
    }

    private void send(GestureDescription.StrokeDescription stretch, Runnable after) {
        busy = true;
        last = stretch;
        GestureDescription gesture = new GestureDescription.Builder().addStroke(stretch).build();
        boolean taken = touch.touch(gesture, new AccessibilityService.GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription g) {
                done(stretch, after, true);
            }

            @Override
            public void onCancelled(GestureDescription g) {
                done(stretch, after, false);
            }
        });
        if (!taken) {
            done(stretch, after, false);
        }
    }

    private void done(GestureDescription.StrokeDescription stretch, Runnable after, boolean well) {
        if (last != stretch) {
            return;
        }
        busy = false;
        if (!well || !stretch.willContinue()) {
            last = null;
        }
        if (after != null) {
            after.run();
        }
        go();
    }
}
