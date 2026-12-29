package com.limelight.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The Dev app updates from the dev pre-release only; the stable app never takes it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class HorizonDevUpdateTest {
    private static final String SHA = "b9704d9";

    private static JSONObject release(String tag, boolean prerelease, String assetTag) throws JSONException {
        String name = "PocketNexus2-" + SHA + ".apk";
        JSONObject apk = new JSONObject().put("name", name).put("size", 456)
                .put("browser_download_url", "https://github.com/" + HorizonUpdatePolicy.REPO
                        + "/releases/download/" + assetTag + "/" + name);
        return new JSONObject().put("tag_name", tag).put("draft", false).put("prerelease", prerelease)
                .put("assets", new JSONArray().put(apk));
    }

    @Test public void theDevAppTakesTheDevPreRelease() throws Exception {
        Updater.Release offer = Updater.readOffer(release("dev", true, "dev"), "0000000", HorizonUpdatePolicy.DEV);
        assertNotNull(offer);
        assertEquals(SHA, offer.sha);
        // The same build: nothing to offer
        assertNull(Updater.readOffer(release("dev", true, "dev"), SHA, HorizonUpdatePolicy.DEV));
    }

    @Test public void theStableAppNeverTakesIt() throws Exception {
        assertNull(Updater.readOffer(release("dev", true, "dev"), "0000000"));
        assertNull(Updater.readOffer(release("latest", true, "latest"), "0000000"));
        assertNull(Updater.readOffer(release("dev", true, "dev"), "0000000", "nightly"));
    }

    @Test public void aDevReleaseMustServeItsOwnFile() throws Exception {
        // A dev release pointing at another release's file is refused
        assertThrows(JSONException.class,
                () -> Updater.readOffer(release("dev", true, "latest"), "0000000", HorizonUpdatePolicy.DEV));
        String url = "https://github.com/" + HorizonUpdatePolicy.REPO + "/releases/download/dev/PocketNexus2-" + SHA + ".apk";
        assertTrue(HorizonUpdatePolicy.releaseAsset(url, SHA, HorizonUpdatePolicy.DEV));
        assertFalse(HorizonUpdatePolicy.releaseAsset(url, SHA));
        assertFalse(HorizonUpdatePolicy.releaseAsset(url.replace("/dev/", "/preview/"), SHA, "preview"));
        assertFalse(HorizonUpdatePolicy.releaseAsset(url.replace(HorizonUpdatePolicy.REPO, "other/repo"), SHA,
                HorizonUpdatePolicy.DEV));
    }
}
