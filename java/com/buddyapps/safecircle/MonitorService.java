package com.buddyapps.safecircle;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Optional foreground service for proximity alerts. It keeps a hidden NSOPW engine connected,
 * checks the official radius search while the user has alerts switched on, and compares the
 * returned registered locations with the phone's own location. Nothing is tracked or uploaded
 * anywhere except the coordinates sent to the official NSOPW service for the radius search.
 */
public class MonitorService extends Service {
    static final String ACTION_START = "com.buddyapps.safecircle.action.START_MONITOR";
    static final String ACTION_STOP = "com.buddyapps.safecircle.action.STOP_MONITOR";
    static final String ACTION_REFRESH = "com.buddyapps.safecircle.action.REFRESH_MONITOR";

    static final String PREF = "safecircle";
    static final String KEY_RADIUS = "alert_radius";
    static final String KEY_ACK = "acknowledged";

    private static final String CHANNEL_MONITOR = "sc_monitor";
    private static final String CHANNEL_ALERTS = "sc_alerts";
    private static final int NOTIF_FG = 1001;
    private static final int NOTIF_ALERT = 1002;
    private static final long CHECK_INTERVAL_MS = 85_000L;
    private static final long ALERT_COOLDOWN_MS = 12L * 60L * 60L * 1000L;
    private static final long GATE_MS = 20_000L;

    // State shared with MainActivity on the main thread.
    static volatile boolean sRunning;
    static volatile boolean sEngineReady;
    static volatile boolean sHasCenter;
    static volatile String sStatus = "";
    static volatile String sWarnings = "";
    static volatile JSONArray sMatches = new JSONArray();
    static volatile long sUpdatedAt = 0L;
    static volatile double sRadiusMi = 1.0;
    static volatile double sCenterLat = 0.0;
    static volatile double sCenterLng = 0.0;
    static volatile int sApiDist = 0;
    private static volatile Runnable sUiListener;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private NsopwEngine engine;
    private LocationManager locationManager;
    private LocationListener locationListener;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private boolean hasLocation;
    private double lat;
    private double lng;
    private boolean querying;
    private String activeQueryId;
    private int queryDist;
    private int fallbackDist;
    private double lastQueryLat = Double.NaN;
    private double lastQueryLng = Double.NaN;
    private long lastQueryAt = 0L;
    private boolean retryScheduled;
    private boolean periodicStarted;

    private final Runnable retryRunnable = new Runnable() {
        @Override public void run() {
            maybeQuery("retry");
        }
    };

    private final Runnable periodicRunnable = new Runnable() {
        @Override public void run() {
            if (!sRunning) return;
            long now = System.currentTimeMillis();
            if (hasLocation && (lastQueryAt == 0L || now - lastQueryAt >= CHECK_INTERVAL_MS)) {
                maybeQuery("periodic");
            }
            handler.postDelayed(this, 60_000L);
        }
    };

    static boolean isRunning() {
        return sRunning;
    }

    static void setUiListener(Runnable r) {
        sUiListener = r;
    }

    private static void notifyUi() {
        final Runnable r = sUiListener;
        if (r != null) MAIN.post(r);
    }

    static double savedRadius(Context c) {
        SharedPreferences p = c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
        return p.getFloat(KEY_RADIUS, 1.0f);
    }

    static void saveRadius(Context c, double radius) {
        c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .edit().putFloat(KEY_RADIUS, (float) radius).apply();
    }

    static boolean notificationsAllowed(Context c) {
        if (Build.VERSION.SDK_INT >= 33) {
            return c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createChannels();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : (intent.getAction() == null ? ACTION_START : intent.getAction());
        if (ACTION_STOP.equals(action)) {
            stopSelf();
            return START_NOT_STICKY;
        }

        if (!sRunning) {
            sRunning = true;
            sEngineReady = false;
            sHasCenter = false;
            sStatus = "Starting alert monitoring…";
            sWarnings = "";
            sMatches = new JSONArray();
            sUpdatedAt = 0L;
            hasLocation = false;
            querying = false;
            activeQueryId = null;
            fallbackDist = 0;
            lastQueryAt = 0L;
            lastQueryLat = Double.NaN;
            lastQueryLng = Double.NaN;
            retryScheduled = false;
            periodicStarted = false;
        }

        if (!startForegroundCompat()) {
            sStatus = "Location permission is missing.";
            notifyUi();
            stopSelf();
            return START_NOT_STICKY;
        }

        if (!periodicStarted) {
            periodicStarted = true;
            handler.postDelayed(periodicRunnable, 60_000L);
        }

        if (ACTION_REFRESH.equals(action)) {
            fallbackDist = 0;
            lastQueryAt = 0L;
            sUpdatedAt = 0L;
            sWarnings = "";
            sStatus = hasLocation ? "Refreshing nearby registered addresses…" : "Waiting for your location…";
            updateFgNotification();
            notifyUi();
            handler.removeCallbacks(retryRunnable);
            handler.postDelayed(retryRunnable, 1200L);
        } else {
            ensureEngine();
            startLocationUpdates();
            notifyUi();
            handler.removeCallbacks(retryRunnable);
            handler.postDelayed(retryRunnable, 3000L);
        }
        return START_NOT_STICKY;
    }

    private boolean startForegroundCompat() {
        try {
            Notification n = buildFgNotification();
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_FG, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            } else {
                startForeground(NOTIF_FG, n);
            }
            return true;
        } catch (SecurityException se) {
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    private void ensureEngine() {
        if (engine != null) return;
        engine = new NsopwEngine(getApplicationContext(), new NsopwEngine.Listener() {
            @Override public void onReady() {
                if (!sRunning) return;
                sEngineReady = true;
                retryScheduled = false;
                handler.removeCallbacks(retryRunnable);
                sStatus = hasLocation ? "Connected. Checking nearby registered addresses…" : "Connected. Waiting for your location…";
                notifyUi();
                updateFgNotification();
                maybeQuery("engine ready");
            }

            @Override public void onError(String message) {
                if (!sRunning) return;
                sEngineReady = false;
                sStatus = "Couldn't reach NSOPW. Retrying in the background…";
                notifyUi();
                updateFgNotification();
                if (!retryScheduled) {
                    retryScheduled = true;
                    handler.postDelayed(new Runnable() {
                        @Override public void run() {
                            retryScheduled = false;
                            if (!sRunning || sEngineReady || engine == null) return;
                            engine.reload();
                            handler.postDelayed(new Runnable() {
                                @Override public void run() {
                                    if (sRunning && !sEngineReady && engine != null) {
                                        // The engine will call onError again if its own retries fail.
                                        engine.reload();
                                    }
                                }
                            }, 60_000L);
                        }
                    }, 30_000L);
                }
            }

            @Override public void onResult(String id, int httpStatus, String body) {
                if (!sRunning) return;
                if (activeQueryId == null || !activeQueryId.equals(id)) return;
                handleQueryResult(httpStatus, body);
            }
        });
    }

    @SuppressWarnings("MissingPermission")
    private void startLocationUpdates() {
        if (!LocationHelper.hasLocationPermission(this)) {
            sStatus = "Location permission is needed to check nearby registered addresses.";
            notifyUi();
            return;
        }
        if (locationManager == null) locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        if (locationManager == null) {
            sStatus = "Location service is not available on this phone.";
            notifyUi();
            return;
        }
        if (locationListener == null) {
            locationListener = new LocationListener() {
                @Override public void onLocationChanged(Location location) {
                    if (location != null) onNewLocation(location);
                }
                @Override public void onStatusChanged(String provider, int status, Bundle extras) {}
                @Override public void onProviderEnabled(String provider) {}
                @Override public void onProviderDisabled(String provider) {}
            };
        }
        boolean fine = LocationHelper.hasFineLocation(this);
        try {
            if (fine && locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 30_000L, 200f, locationListener, Looper.getMainLooper());
            }
        } catch (Exception ignored) {}
        try {
            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 30_000L, 200f, locationListener, Looper.getMainLooper());
            }
        } catch (Exception ignored) {}
        Location best = LocationHelper.bestLastKnown(locationManager, fine);
        if (best != null) onNewLocation(best);
    }

    private void onNewLocation(Location location) {
        if (!sRunning) return;
        boolean first = !hasLocation;
        double oldLat = lat, oldLng = lng;
        lat = location.getLatitude();
        lng = location.getLongitude();
        hasLocation = true;
        if (first || !sHasCenter) {
            sHasCenter = true;
            sCenterLat = lat;
            sCenterLng = lng;
            long age = Math.max(0L, System.currentTimeMillis() - location.getTime());
            sStatus = "Location found. Connecting to NSOPW…";
            notifyUi();
            maybeQuery("first fix");
        } else {
            double moved = Registry.haversineMi(oldLat, oldLng, lat, lng);
            if (moved > 300 && System.currentTimeMillis() - lastQueryAt >= 60_000L) {
                maybeQuery("moved");
            }
        }
    }

    private int baseDistFor(double radius) {
        return Math.max(1, Math.min(3, (int) Math.ceil(radius - 0.001)));
    }

    private void maybeQuery(String reason) {
        if (!sRunning || engine == null || !sEngineReady || !hasLocation || querying) return;
        long now = System.currentTimeMillis();
        if (lastQueryAt > 0L && now - lastQueryAt < CHECK_INTERVAL_MS) return;
        int base = baseDistFor(savedRadius(this));
        int useDist = fallbackDist > 0 ? fallbackDist : base;
        long wait = ApiClock.remainingMs(this, GATE_MS);
        if (wait > 0) {
            scheduleMaybeQuery(wait + 700L);
            return;
        }
        try {
            JSONObject body = new JSONObject();
            body.put("latitude", lat);
            body.put("longitude", lng);
            body.put("distance", useDist);
            body.put("clientIp", "");
            if (!ApiClock.tryAcquire(this, GATE_MS)) {
                scheduleMaybeQuery(2000L);
                return;
            }
            String id = "mq" + System.nanoTime();
            querying = true;
            activeQueryId = id;
            queryDist = useDist;
            sStatus = "Checking within " + Registry.radiusLabel(useDist) + "…";
            notifyUi();
            engine.call(id, body);
        } catch (Exception e) {
            querying = false;
            activeQueryId = null;
            scheduleMaybeQuery(15_000L);
        }
    }

    private void scheduleMaybeQuery(long delayMs) {
        if (!sRunning) return;
        handler.removeCallbacks(retryRunnable);
        handler.postDelayed(retryRunnable, Math.max(600L, delayMs));
    }

    private void handleQueryResult(int httpStatus, String body) {
        querying = false;
        activeQueryId = null;
        int usedDist = queryDist;
        int base = baseDistFor(savedRadius(this));
        boolean usedFallback = usedDist < base;

        if (httpStatus != 200) {
            sStatus = httpStatus == 0
                    ? "Registry connection interrupted. Will retry…"
                    : "Registry unavailable (" + httpStatus + "). Will retry…";
            notifyUi();
            updateFgNotification();
            scheduleMaybeQuery(60_000L);
            return;
        }

        Registry.Result result;
        try {
            result = Registry.parseSearch(body, lat, lng);
        } catch (Exception e) {
            sStatus = "Registry returned unexpected data. Will retry…";
            notifyUi();
            scheduleMaybeQuery(60_000L);
            return;
        }

        if (result.hasTooMany && usedDist > 1) {
            fallbackDist = 1;
            sStatus = "Some registries had too many records at " + Registry.radiusLabel(usedDist) + " mi. Retrying with a 1-mile search…";
            notifyUi();
            updateFgNotification();
            scheduleMaybeQuery(ApiClock.remainingMs(this, GATE_MS) + 900L);
            return;
        }

        long now = System.currentTimeMillis();
        fallbackDist = 0;
        lastQueryAt = now;
        lastQueryLat = lat;
        lastQueryLng = lng;
        double alertRadius = savedRadius(this);
        JSONArray matches = buildMatches(result.people, lat, lng, alertRadius);
        String warnings = result.warningText == null ? "" : result.warningText;
        if (usedFallback) {
            String note = "Some registries returned too many records at " + Registry.radiusLabel(base)
                    + " mi, so this check used a 1-mile search.";
            warnings = warnings.isEmpty() ? note : note + "\n\n" + warnings;
        }

        sMatches = matches;
        sWarnings = warnings;
        sUpdatedAt = now;
        sRadiusMi = alertRadius;
        sApiDist = usedDist;
        sCenterLat = lat;
        sCenterLng = lng;
        sHasCenter = true;
        int n = matches.length();
        if (n == 0) {
            sStatus = "No registered addresses within " + Registry.radiusLabel(alertRadius) + " in the latest check.";
        } else {
            sStatus = "Checked. " + n + " registered address" + (n == 1 ? "" : "es") + " within " + Registry.radiusLabel(alertRadius) + ".";
        }
        notifyUi();
        updateFgNotification();
        alertNewMatches(matches, alertRadius);
    }

    private JSONArray buildMatches(List<Registry.Person> people, double centerLat, double centerLng, double alertRadius) {
        List<JSONObject> found = new ArrayList<>();
        for (Registry.Person p : people) {
            Registry.Loc nearest = null;
            double best = Double.MAX_VALUE;
            for (Registry.Loc l : p.locations) {
                if (!l.hasGeo()) continue;
                if (l.street.equalsIgnoreCase("ABSCONDED") && p.absconder) {
                    // Absconded records may carry only a city-centre coordinate; keep them, but only if close.
                }
                double d = Registry.haversineMi(centerLat, centerLng, l.lat, l.lng);
                if (d < best) {
                    best = d;
                    nearest = l;
                }
            }
            if (nearest == null || best > alertRadius + 0.02) continue;
            try {
                JSONObject m = new JSONObject();
                m.put("person", p.toJson());
                m.put("distMi", best);
                m.put("typeLabel", nearest.typeLabel());
                m.put("street", nearest.street);
                m.put("city", nearest.city);
                m.put("state", nearest.state);
                m.put("zip", nearest.zip);
                m.put("lat", nearest.lat);
                m.put("lng", nearest.lng);
                m.put("key", p.key() + "|" + Math.round(nearest.lat * 10000.0) + "," + Math.round(nearest.lng * 10000.0));
                found.add(m);
            } catch (Exception ignored) {}
        }
        Collections.sort(found, new Comparator<JSONObject>() {
            @Override public int compare(JSONObject a, JSONObject b) {
                return Double.compare(a.optDouble("distMi", 999), b.optDouble("distMi", 999));
            }
        });
        JSONArray arr = new JSONArray();
        for (JSONObject o : found) arr.put(o);
        return arr;
    }

    private void alertNewMatches(JSONArray matches, double alertRadius) {
        if (matches == null || matches.length() == 0) return;
        if (!notificationsAllowed(this)) return;
        SharedPreferences prefs = getSharedPreferences(PREF, Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        List<JSONObject> fresh = new ArrayList<>();
        for (int i = 0; i < matches.length(); i++) {
            JSONObject m = matches.optJSONObject(i);
            if (m == null) continue;
            String key = "alerted_" + Integer.toHexString(m.optString("key", "").hashCode());
            long last = prefs.getLong(key, 0L);
            if (last <= 0L || now - last > ALERT_COOLDOWN_MS || now < last) fresh.add(m);
        }
        if (fresh.isEmpty()) return;

        StringBuilder big = new StringBuilder();
        int lines = Math.min(5, fresh.size());
        for (int i = 0; i < lines; i++) {
            JSONObject m = fresh.get(i);
            Registry.Person p = Registry.Person.fromJson(m.optJSONObject("person"));
            if (i > 0) big.append('\n');
            big.append("• ").append(p.displayName()).append(" — ").append(Registry.distanceLabel(m.optDouble("distMi", 0)))
                    .append(" (").append(m.optString("typeLabel", "registered location")).append(")");
        }
        if (fresh.size() > lines) big.append("\n+ ").append(fresh.size() - lines).append(" more");

        String title;
        String text;
        if (fresh.size() == 1) {
            Registry.Person p = Registry.Person.fromJson(fresh.get(0).optJSONObject("person"));
            title = "Registered address nearby";
            text = p.displayName() + " is listed about " + Registry.distanceLabel(fresh.get(0).optDouble("distMi", 0)) + " away.";
        } else {
            title = fresh.size() + " registered addresses nearby";
            text = "Within " + Registry.radiusLabel(alertRadius) + " of your last location. Tap to view.";
        }

        Intent open = new Intent(this, MainActivity.class);
        open.putExtra("tab", "alerts");
        open.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent content = PendingIntent.getActivity(this, 2002, open, piFlags);

        Notification.Builder pub = new Notification.Builder(this, CHANNEL_ALERTS)
                .setSmallIcon(R.drawable.ic_bell)
                .setContentTitle("SafeCircle safety alert")
                .setContentText("Tap to view nearby registered address details.")
                .setContentIntent(content)
                .setAutoCancel(true);
        Notification.Builder b = new Notification.Builder(this, CHANNEL_ALERTS)
                .setSmallIcon(R.drawable.ic_bell)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(big.toString()))
                .setContentIntent(content)
                .setAutoCancel(true)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setPublicVersion(pub.build());
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            try { nm.notify(NOTIF_ALERT, b.build()); } catch (SecurityException ignored) {}
        }
        SharedPreferences.Editor ed = prefs.edit();
        for (JSONObject m : fresh) {
            String key = "alerted_" + Integer.toHexString(m.optString("key", "").hashCode());
            ed.putLong(key, now);
        }
        ed.apply();
    }

    private void createChannels() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel monitor = new NotificationChannel(CHANNEL_MONITOR, "Proximity monitoring", NotificationManager.IMPORTANCE_LOW);
        monitor.setDescription("Shown while SafeCircle is watching for nearby registered addresses.");
        monitor.setShowBadge(false);
        nm.createNotificationChannel(monitor);

        NotificationChannel alerts = new NotificationChannel(CHANNEL_ALERTS, "Nearby registered address alerts", NotificationManager.IMPORTANCE_HIGH);
        alerts.setDescription("Alerts when the official registry lists a registered address near your phone.");
        alerts.enableVibration(true);
        nm.createNotificationChannel(alerts);
    }

    private PendingIntent contentIntent() {
        Intent open = new Intent(this, MainActivity.class);
        open.putExtra("tab", "alerts");
        open.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        return PendingIntent.getActivity(this, 2001, open, flags);
    }

    private Notification buildFgNotification() {
        double radius = savedRadius(this);
        String text;
        int n = sMatches == null ? 0 : sMatches.length();
        if (!sStatus.isEmpty() && (sStatus.startsWith("Couldn't") || sStatus.startsWith("Registry") || sStatus.startsWith("Location") || sStatus.startsWith("No registered") || sStatus.startsWith("Starting"))) {
            text = sStatus;
        } else if (sUpdatedAt > 0L) {
            text = n == 0
                    ? "No registered addresses within " + Registry.radiusLabel(radius) + " at the last check."
                    : n + " registered address" + (n == 1 ? "" : "es") + " within " + Registry.radiusLabel(radius) + " at the last check.";
        } else {
            text = "Watching for registered addresses within " + Registry.radiusLabel(radius) + " of you.";
        }
        Intent stop = new Intent(this, MonitorService.class).setAction(ACTION_STOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent stopPi = PendingIntent.getService(this, 2003, stop, flags);
        return new Notification.Builder(this, CHANNEL_MONITOR)
                .setSmallIcon(R.drawable.ic_bell)
                .setContentTitle("SafeCircle alerts are on")
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(contentIntent())
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .addAction(new Notification.Action.Builder(null, "Stop alerts", stopPi).build())
                .build();
    }

    private void updateFgNotification() {
        if (!sRunning) return;
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            try { nm.notify(NOTIF_FG, buildFgNotification()); } catch (Exception ignored) {}
        }
    }

    @Override
    public void onDestroy() {
        sRunning = false;
        handler.removeCallbacksAndMessages(null);
        if (locationManager != null && locationListener != null) {
            try { locationManager.removeUpdates(locationListener); } catch (Exception ignored) {}
        }
        if (engine != null) {
            engine.destroy();
            engine = null;
        }
        sEngineReady = false;
        sHasCenter = false;
        sMatches = new JSONArray();
        sWarnings = "";
        sStatus = "";
        sUpdatedAt = 0L;
        sApiDist = 0;
        try { stopForeground(STOP_FOREGROUND_REMOVE); } catch (Exception ignored) {}
        notifyUi();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
