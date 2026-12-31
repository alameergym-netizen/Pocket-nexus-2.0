package com.limelight.pocket.mouse;

/** How the mouse acts on the screen: as a finger (TouchWay), or as a real mouse (RealWay). */
interface Way {
    int LEFT = 0;
    int RIGHT = 1;
    int MIDDLE = 2;
    /** The one for the thumb that goes forward (3 goes back). */
    int FORWARD = 4;

    /** The focus: our window has it to hear the sticks, the app underneath needs it now and then. */
    interface Focus {
        /** Runs this once the app underneath has it. */
        void lend(Runnable then);

        void takeBackIn(int ms);
    }

    /** The speed the pointer goes at from now on (pixels a second); runs: the stick is all the way over. */
    void aim(float x, float y, boolean runs);

    /**
     * Scrolls for as long as it is told to: how far a stick is pushed (-1..1; down and right are
     * more than 0, one way at a time) and how fast that is (1: as usual). A button only says which way.
     */
    void scroll(float x, float y, float times, boolean button);

    void button(int which, boolean down);

    boolean isDown(int which);

    /** Clicks this many times in a row. */
    void click(int which, int times);

    /** Presses a key of a keyboard (Uhid's); a finger has none. */
    void key(int modifiers, int key);

    /** How large the pointer is, where it is ours. */
    void size(float size);

    /** Lets go of everything: the sticks and buttons are somebody else's for a while. */
    void rest();

    void stop();
}
