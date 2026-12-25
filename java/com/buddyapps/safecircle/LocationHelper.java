package com.buddyapps.safecircle;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.atomic.AtomicBoolean;

/** Gets one reasonably fresh location fix, with a clear error when that is not possible. */
final class LocationHelper {
    interface Callback {
        void onLocation(double lat, double lng, float accuracyM);
        void onError(String message);
    }

    private LocationHelper() {}

    static boolean hasLocationPermission(Context c) {
        return c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    static boolean hasFineLocation(Context c) {
        return c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    static void getCurrent(Context context, Callback callback) {
        final Context c = context.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        final LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) {
            callback.onError("Location service is not available on this phone.");
            return;
        }
        if (!hasLocationPermission(c)) {
            callback.onError("Location permission is needed.");
            return;
        }
        final boolean fine = hasFineLocation(c);
        final String gps = LocationManager.GPS_PROVIDER;
        final String network = LocationManager.NETWORK_PROVIDER;
        Location best = bestLastKnown(lm, fine);
        long age = best == null ? Long.MAX_VALUE : Math.max(0, System.currentTimeMillis() - best.getTime());
        if (best != null && age < 60_000L) {
            callback.onLocation(best.getLatitude(), best.getLongitude(), best.getAccuracy());
            return;
        }

        String provider = null;
        if (fine && lm.isProviderEnabled(gps)) provider = gps;
        else if (lm.isProviderEnabled(network)) provider = network;
        else if (lm.isProviderEnabled(gps)) provider = gps;

        if (provider == null) {
            if (best != null && age < 30 * 60_000L) {
                callback.onLocation(best.getLatitude(), best.getLongitude(), best.getAccuracy());
            } else {
                callback.onError("Location is turned off. Turn on Location (GPS) and try again.");
            }
            return;
        }

        if (Build.VERSION.SDK_INT >= 30) {
            final AtomicBoolean done = new AtomicBoolean(false);
            final CancellationSignal cancel = new CancellationSignal();
            final Location fallback = best;
            final Runnable timeout = new Runnable() {
                @Override public void run() {
                    if (done.compareAndSet(false, true)) {
                        try { cancel.cancel(); } catch (Exception ignored) {}
                        if (fallback != null && System.currentTimeMillis() - fallback.getTime() < 30 * 60_000L) {
                            callback.onLocation(fallback.getLatitude(), fallback.getLongitude(), fallback.getAccuracy());
                        } else {
                            callback.onError("Couldn't get a location fix. Move near a window or turn on Location, then try again.");
                        }
                    }
                }
            };
            main.postDelayed(timeout, 18000);
            try {
                lm.getCurrentLocation(provider, cancel, c.getMainExecutor(), new java.util.function.Consumer<Location>() {
                    @Override public void accept(Location location) {
                        if (location != null && done.compareAndSet(false, true)) {
                            main.removeCallbacks(timeout);
                            callback.onLocation(location.getLatitude(), location.getLongitude(), location.getAccuracy());
                        }
                    }
                });
            } catch (SecurityException se) {
                main.removeCallbacks(timeout);
                if (best != null) callback.onLocation(best.getLatitude(), best.getLongitude(), best.getAccuracy());
                else callback.onError("Location permission was denied.");
            } catch (Exception e) {
                main.removeCallbacks(timeout);
                if (best != null) callback.onLocation(best.getLatitude(), best.getLongitude(), best.getAccuracy());
                else callback.onError("Couldn't get a location fix. Try again.");
            }
            return;
        }

        // Older Android: use the best recent cached fix, if any.
        if (best != null) {
            callback.onLocation(best.getLatitude(), best.getLongitude(), best.getAccuracy());
        } else {
            callback.onError("Open Maps once to get a location fix, then try again.");
        }
    }

    static Location bestLastKnown(LocationManager lm, boolean fine) {
        Location best = null;
        String[] providers = new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER};
        for (String p : providers) {
            try {
                if (p.equals(LocationManager.GPS_PROVIDER) && !fine) continue;
                Location l = lm.getLastKnownLocation(p);
                if (l == null) continue;
                if (best == null || l.getTime() > best.getTime()) best = l;
            } catch (Exception ignored) {}
        }
        return best;
    }
}
