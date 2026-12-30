package com.limelight.pocket.ui;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.LinearLayout;

/**
 * A column of categories that share its height, and that never grows taller than they want to be:
 * all of them show on a small screen, and none is stretched on a big one.
 */
public final class RailLayout extends LinearLayout {
    private int most = Integer.MAX_VALUE;

    public RailLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
        setOrientation(VERTICAL);
    }

    public void setMost(int px) {
        if (most != px) {
            most = px;
            requestLayout();
        }
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        if (MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED && MeasureSpec.getSize(heightSpec) > most) {
            heightSpec = MeasureSpec.makeMeasureSpec(most, MeasureSpec.EXACTLY);
        }
        super.onMeasure(widthSpec, heightSpec);
    }
}
