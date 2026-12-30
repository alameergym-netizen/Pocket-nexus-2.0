package com.limelight.pocket.ui;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/** Lays its children out in lines, the way words are (chips). */
public final class FlowLayout extends ViewGroup {
    private final int gap;

    public FlowLayout(Context context, float gapDp) {
        super(context);
        gap = Math.round(gapDp * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        boolean free = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED;
        int room = free ? Integer.MAX_VALUE : MeasureSpec.getSize(widthSpec);
        int x = 0;
        int y = 0;
        int line = 0;
        int widest = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) {
                continue;
            }
            LayoutParams lp = child.getLayoutParams();
            child.measure(lp.width > 0 ? MeasureSpec.makeMeasureSpec(lp.width, MeasureSpec.EXACTLY)
                            : free ? MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
                            : MeasureSpec.makeMeasureSpec(room, MeasureSpec.AT_MOST),
                    lp.height > 0 ? MeasureSpec.makeMeasureSpec(lp.height, MeasureSpec.EXACTLY)
                            : MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            int w = child.getMeasuredWidth();
            if (x > 0 && x + w > room) {
                x = 0;
                y += line + gap;
                line = 0;
            }
            x += w;
            widest = Math.max(widest, x);
            x += gap;
            line = Math.max(line, child.getMeasuredHeight());
        }
        setMeasuredDimension(resolveSize(widest, widthSpec), resolveSize(y + line, heightSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int room = r - l;
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        int x = 0;
        int y = 0;
        int line = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) {
                continue;
            }
            int w = child.getMeasuredWidth();
            int h = child.getMeasuredHeight();
            if (x > 0 && x + w > room) {
                x = 0;
                y += line + gap;
                line = 0;
            }
            int left = rtl ? room - x - w : x;
            child.layout(left, y, left + w, y + h);
            x += w + gap;
            line = Math.max(line, h);
        }
    }
}
