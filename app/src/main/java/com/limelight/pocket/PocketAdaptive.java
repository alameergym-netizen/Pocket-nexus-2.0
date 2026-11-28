package com.limelight.pocket;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.SystemClock;

import com.limelight.pocket.streaming.HorizonAdaptiveMemory;
import com.limelight.pocket.streaming.HorizonAdaptiveMemory.Route;

/**
 * Adaptive stream: picks a starting bitrate that the current Wi-Fi link can actually carry.
 * (Lowering the quality during a stream is done by Game, which reconnects at a lower bitrate
 * while the game keeps running on the PC; the result is remembered here for a while.)
 */
public final class PocketAdaptive {
    private static final HorizonAdaptiveMemory MEMORY = new HorizonAdaptiveMemory();

    private PocketAdaptive() { }

    public static final int MIN_KBPS = 5000;

    /** Away from home (a VPN such as Tailscale, or mobile data): the most a stream starts with. */
    public static final String KEY_AWAY_KBPS = "pocket_away_kbps";
    public static final int[] AWAY_STEPS = {0, 10000, 15000, 20000, 30000, 40000};

    public static int awayKbps(Context context) {
        return PocketPrefs.prefs(context).getInt(KEY_AWAY_KBPS, 20000);
    }

    /** Playing away from home now: through a VPN or on mobile data (not the home Wi-Fi). */
    public static boolean away(Context context) {
        Route route = currentLink(context).route;
        return route == Route.VPN || route == Route.CELLULAR;
    }

    private static Route routeOf(NetworkCapabilities capabilities) {
        if (capabilities == null) return null;
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return Route.VPN;
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return Route.CELLULAR;
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return Route.ETHERNET;
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return Route.WIFI;
        return null;
    }

    @SuppressWarnings("deprecation")
    static Route legacyRoute(ConnectivityManager manager) {
        NetworkInfo info = manager.getActiveNetworkInfo();
        if (info == null || !info.isConnected()) return null;
        switch (info.getType()) {
            case ConnectivityManager.TYPE_VPN: return Route.VPN;
            case ConnectivityManager.TYPE_MOBILE: return Route.CELLULAR;
            case ConnectivityManager.TYPE_ETHERNET: return Route.ETHERNET;
            case ConnectivityManager.TYPE_WIFI: return Route.WIFI;
            default: return null;
        }
    }

    private static final class ActiveLink {
        static final ActiveLink UNKNOWN = new ActiveLink(null, 0);
        final Route route;
        final long handle;

        ActiveLink(Route route, long handle) {
            this.route = route;
            this.handle = handle;
        }
    }

    private static ActiveLink currentLink(Context context) {
        try {
            ConnectivityManager manager = (ConnectivityManager) context.getApplicationContext()
                    .getSystemService(Context.CONNECTIVITY_SERVICE);
            if (manager == null) return ActiveLink.UNKNOWN;
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
                return new ActiveLink(legacyRoute(manager), 0);
            }
            Network active = manager.getActiveNetwork();
            if (active == null) return ActiveLink.UNKNOWN;
            return new ActiveLink(routeOf(manager.getNetworkCapabilities(active)), active.getNetworkHandle());
        } catch (RuntimeException unavailable) {
            return ActiveLink.UNKNOWN;
        }
    }

    public static HorizonAdaptiveMemory.Scope activeScope(Context context, String pcUuid) {
        if (pcUuid == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return null;
        ActiveLink link = currentLink(context);
        return HorizonAdaptiveMemory.scope(pcUuid, link.handle, link.route);
    }

    public static void remember(Context context, String pcUuid, HorizonAdaptiveMemory.Scope scope, int kbps) {
        if (scope != null && scope.equals(activeScope(context, pcUuid))) {
            MEMORY.learn(scope, kbps, SystemClock.elapsedRealtime());
        }
    }

    public static void clearLearnedCap(HorizonAdaptiveMemory.Scope scope) {
        MEMORY.clear(scope);
    }

    public static void clearLearnedCaps() {
        MEMORY.clearAll();
    }

    /** The bitrate to start a Wi-Fi stream with, never above what the player chose. */
    public static int startBitrate(Context context, int configuredKbps, HorizonAdaptiveMemory.Scope scope) {
        // Home and away: away from home, the internet in between carries less than the home Wi-Fi
        ActiveLink link = currentLink(context);
        Route route = link.route;
        int awayCap = awayKbps(context);
        if (awayCap > 0 && (route == Route.VPN || route == Route.CELLULAR)) {
            configuredKbps = Math.min(configuredKbps, awayCap);
        }
        if (!PocketPrefs.adaptiveStream(context)) {
            return configuredKbps;
        }
        int result = configuredKbps;
        if (route == Route.WIFI) {
            result = wifiStartCap(context, result);
        }
        int learned = scope != null && scope.isOnNetwork(link.handle, route)
                ? MEMORY.cap(scope, SystemClock.elapsedRealtime()) : 0;
        if (learned > 0) result = Math.min(result, learned);
        return Math.max(Math.min(MIN_KBPS, configuredKbps), Math.min(configuredKbps, result));
    }

    private static int wifiStartCap(Context context, int result) {
        try {
            WifiManager wifi = (WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            @SuppressWarnings("deprecation")
            WifiInfo info = wifi != null ? wifi.getConnectionInfo() : null;
            if (info != null) {
                int linkMbps = info.getLinkSpeed();
                int rssi = info.getRssi();
                if (linkMbps > 0) {
                    // Real throughput is about half the link rate, and the stream needs headroom
                    result = (int) Math.min(result, linkMbps * 450L);
                }
                // Android may hide the network ID while exposing valid link measurements.
                if (rssi <= -127 || rssi >= 0) return result;
                if (rssi < -75) {
                    result = Math.min(result, 20000);
                }
                else if (rssi < -67) {
                    result = Math.min(result, 40000);
                }
            }
        } catch (RuntimeException ignored) {
        }
        return result;
    }

    /** One step down from the current bitrate (about two thirds), or the same if at the floor. */
    public static int stepDown(int currentKbps) {
        int next = (int) (currentKbps * 0.65f) / 1000 * 1000;
        return Math.max(MIN_KBPS, next);
    }
}
