package com.limelight.pocket.device;

import android.Manifest;
import android.app.Application;
import android.content.Intent;
import android.provider.Settings;
import com.limelight.R;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import static com.limelight.pocket.device.HorizonPermissions.Capability.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class HorizonPermissionsTest {
    @Test public void listsTheOptionalCapabilitiesTheStreamUses() {
        assertEquals(2, HorizonPermissions.Capability.values().length);
        for (HorizonPermissions.Capability c : HorizonPermissions.Capability.values()) {
            assertNotEquals(0, c.title);
            assertNotEquals(0, c.description);
        }
    }
    @Test public void systemSettingsRoutesAreExplicitAndPackageScopedWhereNeeded() {
        Application c = RuntimeEnvironment.getApplication();
        Intent mic = HorizonPermissions.settingsIntent(c, MICROPHONE);
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, mic.getAction());
        assertEquals("package:" + c.getPackageName(), mic.getDataString());
    }
    @Test public void microphoneReflectsCurrentGrantWithoutStartingActivity() {
        Application c = RuntimeEnvironment.getApplication();
        Shadows.shadowOf(c).denyPermissions(Manifest.permission.RECORD_AUDIO);
        assertEquals(R.string.horizon_perm_missing, HorizonPermissions.status(c, MICROPHONE));
        Shadows.shadowOf(c).grantPermissions(Manifest.permission.RECORD_AUDIO);
        assertEquals(R.string.horizon_perm_granted, HorizonPermissions.status(c, MICROPHONE));
        assertNull(Shadows.shadowOf(c).getNextStartedActivity());
    }
    @Test public void bluetoothPermissionIsReadWithoutOpeningSettings() {
        Application context = RuntimeEnvironment.getApplication();
        Shadows.shadowOf(context).denyPermissions(Manifest.permission.BLUETOOTH_CONNECT);
        assertEquals(R.string.horizon_perm_missing, HorizonPermissions.status(context, BLUETOOTH_DETAILS));
        Shadows.shadowOf(context).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT);
        assertEquals(R.string.horizon_perm_granted, HorizonPermissions.status(context, BLUETOOTH_DETAILS));
        Intent settings = HorizonPermissions.settingsIntent(context, BLUETOOTH_DETAILS);
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, settings.getAction());
        assertEquals("package:" + context.getPackageName(), settings.getDataString());
        assertNull(Shadows.shadowOf(context).getNextStartedActivity());
    }
    @Test public void readingAllStatusesDoesNotOpenSettings() {
        Application c = RuntimeEnvironment.getApplication();
        for (HorizonPermissions.Capability capability : HorizonPermissions.Capability.values()) {
            int value = HorizonPermissions.status(c, capability);
            assertTrue(value == R.string.horizon_perm_granted
                    || value == R.string.horizon_perm_missing || value == R.string.horizon_perm_unavailable);
        }
        assertNull(Shadows.shadowOf(c).getNextStartedActivity());
    }
}
