package com.limelight.pocket;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;

import com.limelight.pocket.streaming.HorizonAdaptiveMemory;
import com.limelight.pocket.streaming.HorizonAdaptiveMemory.Route;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowNetworkCapabilities;
import org.robolectric.shadows.ShadowNetworkInfo;
import org.robolectric.shadows.ShadowWifiInfo;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@SuppressWarnings("deprecation")
public class PocketAdaptiveStartTest {
    private final Context context = RuntimeEnvironment.getApplication();
    private void connect(int type, int transport) {
        ConnectivityManager manager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        NetworkInfo info = ShadowNetworkInfo.newInstance(NetworkInfo.DetailedState.CONNECTED, type, 0, true, true);
        shadowOf(manager).setActiveNetworkInfo(info);
        NetworkCapabilities caps = ShadowNetworkCapabilities.newInstance();
        shadowOf(caps).addTransportType(transport);
        shadowOf(manager).setNetworkCapabilities(manager.getActiveNetwork(), caps);
    }

    private WifiInfo wifiInfo(int mbps, int rssi) {
        WifiInfo info = ShadowWifiInfo.newInstance();
        shadowOf(info).setNetworkId(-1);
        shadowOf(info).setLinkSpeed(mbps);
        shadowOf(info).setRssi(rssi);
        shadowOf((WifiManager) context.getSystemService(Context.WIFI_SERVICE)).setConnectionInfo(info);
        return info;
    }

    @Test public void redactedWifiIdentityRetainsIndependentSpeedAndSignal() {
        connect(ConnectivityManager.TYPE_WIFI, NetworkCapabilities.TRANSPORT_WIFI);
        HorizonAdaptiveMemory.Scope wifi = PocketAdaptive.activeScope(context, "pc");
        WifiInfo info = wifiInfo(100, -127);
        assertEquals(45000, PocketAdaptive.startBitrate(context, 80000, wifi));
        shadowOf(info).setRssi(-80);
        assertEquals(20000, PocketAdaptive.startBitrate(context, 80000, wifi));
        shadowOf(info).setLinkSpeed(-1);
        shadowOf(info).setRssi(-127);
        assertEquals(80000, PocketAdaptive.startBitrate(context, 80000, wifi));
    }

    @Test public void wiredAndVpnIgnoreWifiAndKeepAwayAndManualLimits() {
        connect(ConnectivityManager.TYPE_WIFI, NetworkCapabilities.TRANSPORT_WIFI);
        HorizonAdaptiveMemory.Scope wifi = PocketAdaptive.activeScope(context, "pc");
        wifiInfo(10, -83);
        PocketAdaptive.remember(context, "pc", wifi, 6000);
        try {
            connect(ConnectivityManager.TYPE_ETHERNET, NetworkCapabilities.TRANSPORT_ETHERNET);
            assertEquals(80000, PocketAdaptive.startBitrate(context, 80000, wifi));
            connect(ConnectivityManager.TYPE_VPN, NetworkCapabilities.TRANSPORT_VPN);
            assertEquals(20000, PocketAdaptive.startBitrate(context, 80000, wifi));
            connect(ConnectivityManager.TYPE_WIFI, NetworkCapabilities.TRANSPORT_WIFI);
            PocketPrefs.prefs(context).edit().putBoolean(PocketPrefs.KEY_ADAPTIVE, false).apply();
            assertEquals(80000, PocketAdaptive.startBitrate(context, 80000, wifi));
        } finally {
            PocketAdaptive.clearLearnedCap(wifi);
        }
    }

    @Test public void legacyConnectedRouteSupportsWifiVpnCellularAndDisconnect() {
        ConnectivityManager manager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        int[] types = {ConnectivityManager.TYPE_WIFI, ConnectivityManager.TYPE_VPN,
                ConnectivityManager.TYPE_MOBILE, ConnectivityManager.TYPE_ETHERNET};
        Route[] expected = {Route.WIFI, Route.VPN, Route.CELLULAR, Route.ETHERNET};
        for (int i = 0; i < types.length; i++) {
            NetworkInfo info = ShadowNetworkInfo.newInstance(NetworkInfo.DetailedState.CONNECTED,
                    types[i], 0, true, true);
            shadowOf(manager).setActiveNetworkInfo(info);
            assertEquals(expected[i], PocketAdaptive.legacyRoute(manager));
        }
        shadowOf(manager).setActiveNetworkInfo(null);
        assertNull(PocketAdaptive.legacyRoute(manager));
    }
}
