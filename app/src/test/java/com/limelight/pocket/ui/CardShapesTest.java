package com.limelight.pocket.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Bitmap;

import com.limelight.R;
import com.limelight.pocket.PocketArt;
import com.limelight.pocket.PocketPrefs;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

/** Where a library's layout counts, and which art each shape of card shows. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class, qualifiers = "w731dp-h411dp-land")
public class CardShapesTest {

    private static final String PC = "11111111-2222-3333-4444-555555555555";
    private final Application app = RuntimeEnvironment.getApplication();

    @Before
    public void everyLibrarysLayout() {
        PocketPrefs.setLayoutScope(null);
    }

    /** The start screen's rows stay shelves, whatever layout the library was given. */
    @Test
    public void onlyALibraryIsLaidOutTheChosenWay() {
        PocketPrefs.setLibraryLayout(app, LibraryLayout.MODE_XMB, LibraryLayout.STYLE_COVER);
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        assertEquals(LibraryLayout.MODE_CAROUSEL, LibraryLayout.viewMode(a));
        assertFalse(LibraryLayout.isVertical(a));
        assertEquals(LibraryLayout.STYLE_COVER, LibraryLayout.cardStyle(a));

        a.getWindow().getDecorView().setTag(R.id.pocket_layouts_on, Boolean.TRUE);
        assertTrue(LibraryLayout.isList(a));
        assertEquals(LibraryLayout.STYLE_ICON, LibraryLayout.cardStyle(a));
        // What only knows the app (the art being looked for) goes by the choice
        assertEquals(LibraryLayout.STYLE_ICON, LibraryLayout.cardStyle(app));
    }

    private void keep(int game, int kind) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, out);
        PocketArt.save(app, PC, game, kind, out.toByteArray());
    }

    @Test
    public void eachShapeShowsItsOwnArt() throws IOException {
        keep(5, PocketArt.ICON);
        keep(5, PocketArt.HERO);
        assertNotNull(HeroArt.shaped(app, LibraryLayout.STYLE_ICON, PC, 5));
        // (a background does for a wide card)
        assertNotNull(HeroArt.shaped(app, LibraryLayout.STYLE_WIDE, PC, 5));
        assertNull(HeroArt.shaped(app, LibraryLayout.STYLE_COVER, PC, 5));
        assertNull(HeroArt.shaped(app, LibraryLayout.STYLE_ICON, PC, 6));
    }

    /** A cover made from the name is known as one: a real one is still looked for. */
    @Test
    public void aMadeCoverIsKnownAsOne() {
        assertTrue(PlaceholderArt.isMade(PlaceholderArt.render("Neon Harbor", 120)));
        assertFalse(PlaceholderArt.isMade(Bitmap.createBitmap(8, 12, Bitmap.Config.ARGB_8888)));
        assertFalse(PlaceholderArt.isMade(null));
        // (the one made for the pane beside the games is as wide and as tall as its place there)
        Bitmap scene = PlaceholderArt.scene("Desktop", 160, 90, 0.35f);
        assertTrue(PlaceholderArt.isMade(scene));
        assertEquals(160, scene.getWidth());
        assertEquals(90, scene.getHeight());
    }
}
