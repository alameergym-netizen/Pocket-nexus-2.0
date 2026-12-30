package com.limelight.pocket.ui;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.widget.LinearLayout;

import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** The one light under a list's items. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class, qualifiers = "w731dp-h411dp-land")
public class FocusGliderTest {

    /** Settings puts the focus on its category before it is on a window: nobody is told about that one. */
    @Test
    public void whatWasFocusedBeforeTheScreenOpenedHasTheLight() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false);
        Application app = RuntimeEnvironment.getApplication();
        LinearLayout list = new LinearLayout(app);
        list.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < 3; i++) {
            View item = new View(app);
            item.setFocusable(true);
            list.addView(item, new LinearLayout.LayoutParams(200, 60));
        }
        FocusGlider light = FocusGlider.install(list, 12);
        assertTrue(list.getChildAt(1).requestFocus());
        list.measure(View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(180, View.MeasureSpec.EXACTLY));
        list.layout(0, 0, 200, 180);
        list.draw(new Canvas(Bitmap.createBitmap(200, 180, Bitmap.Config.ARGB_8888)));
        assertTrue(light.isUnder(list.getChildAt(1)));
        assertFalse(light.isUnder(list.getChildAt(0)));
    }
}
