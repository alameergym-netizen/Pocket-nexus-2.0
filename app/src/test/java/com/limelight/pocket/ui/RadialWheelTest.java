package com.limelight.pocket.ui;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Which slice the stick points at: 0 at the top, going round clockwise. */
public class RadialWheelTest {
    @Test
    public void theStickPicksTheSliceItPointsAt() {
        assertEquals(0, RadialMenuView.sliceAtAngle(0, 8));
        assertEquals(0, RadialMenuView.sliceAtAngle(350, 8));
        assertEquals(1, RadialMenuView.sliceAtAngle(44, 8));
        assertEquals(2, RadialMenuView.sliceAtAngle(90, 8));
        assertEquals(4, RadialMenuView.sliceAtAngle(180, 8));
        assertEquals(6, RadialMenuView.sliceAtAngle(270, 8));
        assertEquals(7, RadialMenuView.sliceAtAngle(-30, 8));
        assertEquals(-1, RadialMenuView.sliceAtAngle(10, 0));
    }
}
