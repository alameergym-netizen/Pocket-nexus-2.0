package com.limelight.binding.input;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The stick's mouse: the same way in every frame of the stream, no creeping, no lost pixels. */
public class StickMotionTest {

    @Test
    public void aWholeNumberOfStepsFitsInAFrame() {
        for (int fps : new int[]{30, 60, 90, 120, 144}) {
            double frame = 1e9 / fps;
            double steps = frame / StickMouse.periodNanos(fps);
            assertEquals("steps in a frame at " + fps, Math.round(steps), steps, 0.001);
            assertTrue("fine steps at " + fps, StickMouse.periodNanos(fps) < 3_000_000L);
        }
        // A stream with no frame rate known is no division by zero
        assertTrue(StickMouse.periodNanos(0) > 0);
    }

    @Test
    public void everyFrameOfTheStreamMovesTheSame() {
        for (int fps : new int[]{60, 120}) {
            StickMotion m = new StickMotion();
            m.aim(720f, -300f, false);
            float step = StickMouse.periodNanos(fps) / 1e9f;
            int steps = Math.round(1f / fps / step);
            // It has reached its speed after a twentieth of a second
            for (float t = 0; t < 0.05f; t += step) {
                m.step(step);
                m.takeX();
                m.takeY();
            }
            float wantX = 720f / fps;
            float wantY = -300f / fps;
            for (int frame = 0; frame < fps; frame++) {
                int x = 0;
                int y = 0;
                for (int i = 0; i < steps; i++) {
                    m.step(step);
                    x += m.takeX();
                    y += m.takeY();
                }
                assertEquals("across, frame " + frame, wantX, x, 1.01f);
                assertEquals("down, frame " + frame, wantY, y, 1.01f);
            }
        }
    }

    @Test
    public void aLateStepLosesNoWay() {
        StickMotion m = new StickMotion();
        Random r = new Random(7);
        m.aim(900f, 0f, false);
        float time = 0f;
        long way = 0;
        while (time < 2f) {
            float step = 0.001f + r.nextFloat() * 0.012f;
            m.step(step);
            way += m.takeX();
            time += step;
        }
        assertEquals(900f * time, way, 900f * 0.02f);
    }

    @Test
    public void slowMovementIsNotLost() {
        StickMotion m = new StickMotion();
        m.aim(12f, 0f, false);
        int way = 0;
        for (int i = 0; i < 1000; i++) {
            m.step(0.002f);
            int x = m.takeX();
            assertTrue("never more than a pixel at a time", x <= 1);
            way += x;
        }
        assertEquals(24, way, 1);
    }

    @Test
    public void lettingGoStopsItAtOnceAndForGood() {
        StickMotion m = new StickMotion();
        m.aim(2000f, 2000f, false);
        for (int i = 0; i < 100; i++) {
            m.step(0.002f);
            m.takeX();
            m.takeY();
        }
        assertFalse(m.still());
        m.aim(0f, 0f, false);
        int more = 0;
        int steps = 0;
        while (!m.still()) {
            m.step(0.002f);
            more += m.takeX();
            assertTrue("it comes to rest", ++steps < 60);
        }
        assertTrue("a hair further, no more: " + more, more <= 20);
        m.step(0.002f);
        assertEquals(0, m.takeX());
        assertEquals(0, m.takeY());
    }

    @Test
    public void heldAllTheWayOverItPicksUpSpeed() {
        assertEquals(1f, StickMotion.run(0f), 0f);
        assertEquals(1f, StickMotion.run(StickMotion.RUN_AFTER_S), 1e-6f);
        float last = 1f;
        for (float t = 0f; t < 2f; t += 0.01f) {
            float run = StickMotion.run(t);
            assertTrue("it only grows", run >= last);
            assertTrue("with no jump", run - last < 0.05f);
            last = run;
        }
        assertEquals(StickMotion.RUN_MOST, last, 1e-6f);
        // Pushed only part of the way it never does
        assertEquals(1000f, wayIn(1f, false), 20f);
        assertTrue(wayIn(1f, true) > 1200f);
    }

    private static float wayIn(float seconds, boolean edge) {
        StickMotion m = new StickMotion();
        m.aim(1000f, 0f, edge);
        float way = 0f;
        for (float t = 0f; t < seconds; t += 0.002f) {
            m.step(0.002f);
            way += m.allX();
        }
        return way;
    }

    /** What the PC was sent. */
    private static final class Sent implements StickMouse.Pc {
        final List<int[]> moves = new ArrayList<>();
        final List<Integer> scrolls = new ArrayList<>();
        final List<Integer> sideways = new ArrayList<>();

        @Override
        public synchronized void move(short dx, short dy) {
            moves.add(new int[]{dx, dy});
            notifyAll();
        }

        @Override
        public synchronized void scroll(short up) {
            scrolls.add((int) up);
        }

        @Override
        public synchronized void scrollSideways(short right) {
            sideways.add((int) right);
        }
    }

    @Test
    public void theWheelIsSentLessOftenAndLosesNothing() {
        Sent sent = new Sent();
        StickMouse mouse = new StickMouse(sent, 60);
        mouse.aim(0f, 0f, false, 0f, 1440f);
        for (int i = 0; i < 500; i++) {
            mouse.step(0.002f);
        }
        assertTrue(sent.moves.isEmpty());
        assertTrue(sent.sideways.isEmpty());
        assertTrue("every 8 thousandths of a second at most: " + sent.scrolls.size(), sent.scrolls.size() <= 126);
        int all = 0;
        for (int s : sent.scrolls) {
            all += s;
        }
        assertEquals(1440, all, 40);
    }

    @Test
    public void itMovesByItselfAndStopsWhenTold() throws InterruptedException {
        Sent sent = new Sent();
        StickMouse mouse = new StickMouse(sent, 120);
        mouse.start();
        mouse.aim(3000f, 0f, false, 0f, 0f);
        long until = System.nanoTime() + 5_000_000_000L;
        synchronized (sent) {
            while (sent.moves.size() < 20 && System.nanoTime() < until) {
                sent.wait(200);
            }
            assertTrue("it moved: " + sent.moves.size(), sent.moves.size() >= 20);
        }
        mouse.stop();
        // One step may be on its way still
        Thread.sleep(60);
        int then;
        synchronized (sent) {
            then = sent.moves.size();
        }
        mouse.aim(3000f, 0f, false, 0f, 0f);
        Thread.sleep(60);
        synchronized (sent) {
            assertEquals(then, sent.moves.size());
        }
    }
}
