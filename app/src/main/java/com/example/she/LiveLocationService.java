package com.example.she;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.os.Build;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.maps.model.LatLng;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Foreground service that continuously streams the user's live GPS location
 * (coordinates, speed, bearing, and resolved address) to Firebase Realtime Database
 * even when the user switches tabs, minimizes the app, or locks the screen.
 */
public class LiveLocationService extends Service {

    private static final String TAG = "LiveLocationService";
    public static final String ACTION_START = "com.example.she.action.START_LIVE_LOCATION";
    public static final String ACTION_STOP = "com.example.she.action.STOP_LIVE_LOCATION";

    private static final String CHANNEL_ID = "live_location_channel";
    private static final int NOTIFICATION_ID = 1001;
    private static final long UPDATE_INTERVAL_MS = 4000L;
    private static final long MIN_UPDATE_INTERVAL_MS = 2000L;
    private static final float MIN_DISTANCE_METERS = 3f;

    public static class LiveUpdate {
        public final LatLng latLng;
        public final float speedMps;
        public final float bearing;
        public final float accuracy;
        public final String address;
        public final long timestamp;

        public LiveUpdate(LatLng latLng, float speedMps, float bearing, float accuracy, String address, long timestamp) {
            this.latLng = latLng;
            this.speedMps = speedMps;
            this.bearing = bearing;
            this.accuracy = accuracy;
            this.address = address;
            this.timestamp = timestamp;
        }
    }

    private static final MutableLiveData<Boolean> trackingState = new MutableLiveData<>(false);
    private static final MutableLiveData<LiveUpdate> latestUpdate = new MutableLiveData<>();
    private static final List<LatLng> sessionTrail = Collections.synchronizedList(new ArrayList<>());

    private FusedLocationProviderClient fusedLocationClient;
    private LocationCallback locationCallback;
    private DatabaseReference locationRef;
    private ExecutorService geocoderExecutor;

    private String lastResolvedAddress = "Detecting location...";
    private Location lastGeocodedLocation = null;
    private long lastGeocodeTimeMs = 0L;
    private boolean isRunning = false;

    public static LiveData<Boolean> getTrackingState() {
        return trackingState;
    }

    public static LiveData<LiveUpdate> getLatestUpdate() {
        return latestUpdate;
    }

    public static boolean isCurrentlyTracking() {
        Boolean value = trackingState.getValue();
        return value != null && value;
    }

    public static List<LatLng> getSessionTrailSnapshot() {
        synchronized (sessionTrail) {
            return new ArrayList<>(sessionTrail);
        }
    }

    public static void startTracking(Context context) {
        Intent intent = new Intent(context, LiveLocationService.class);
        intent.setAction(ACTION_START);
        ContextCompat.startForegroundService(context, intent);
    }

    public static void stopTracking(Context context) {
        Intent intent = new Intent(context, LiveLocationService.class);
        intent.setAction(ACTION_STOP);
        context.startService(intent);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);
        geocoderExecutor = Executors.newSingleThreadExecutor();

        FirebaseAuth auth = FirebaseAuth.getInstance();
        String userId = auth.getCurrentUser() != null ? auth.getCurrentUser().getUid() : "unknown_user";
        locationRef = FirebaseDatabase.getInstance().getReference("live_locations").child(userId);

        locationCallback = new LocationCallback() {
            @Override
            public void onLocationResult(@NonNull LocationResult locationResult) {
                Location location = locationResult.getLastLocation();
                if (location != null) {
                    handleNewLocation(location);
                }
            }
        };
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_START;
        if (ACTION_STOP.equals(action)) {
            stopTrackingInternal();
            return START_NOT_STICKY;
        }

        startForegroundNotification();
        if (!isRunning) {
            sessionTrail.clear();
            isRunning = true;
            trackingState.postValue(true);
            requestLocationUpdates();
        }
        return START_STICKY;
    }

    private void startForegroundNotification() {
        createNotificationChannel();

        Intent openAppIntent = new Intent(this, Drawer_menu.class);
        openAppIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(
                this, 0, openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Intent stopIntent = new Intent(this, LiveLocationService.class);
        stopIntent.setAction(ACTION_STOP);
        PendingIntent stopPendingIntent = PendingIntent.getService(
                this, 1, stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Notification notification = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("She Safety - Live Location Active")
                .setContentText("Sharing your real-time movement for safety")
                .setSmallIcon(R.mipmap.safety)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
                .setContentIntent(contentIntent)
                .addAction(0, "Stop Sharing", stopPendingIntent)
                .build();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private void createNotificationChannel() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null && manager.getNotificationChannel(CHANNEL_ID) == null) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Live Location Sharing",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Keeps your live location active during emergencies");
            manager.createNotificationChannel(channel);
        }
    }

    private void requestLocationUpdates() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                && ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "Location permission missing; stopping service.");
            stopTrackingInternal();
            return;
        }

        LocationRequest request = new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, UPDATE_INTERVAL_MS)
                .setMinUpdateIntervalMillis(MIN_UPDATE_INTERVAL_MS)
                .setMinUpdateDistanceMeters(MIN_DISTANCE_METERS)
                .build();

        fusedLocationClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper());
    }

    private void handleNewLocation(Location location) {
        LatLng latLng = new LatLng(location.getLatitude(), location.getLongitude());
        long now = System.currentTimeMillis();

        synchronized (sessionTrail) {
            if (sessionTrail.isEmpty()) {
                sessionTrail.add(latLng);
            } else {
                LatLng last = sessionTrail.get(sessionTrail.size() - 1);
                float[] results = new float[1];
                Location.distanceBetween(last.latitude, last.longitude, latLng.latitude, latLng.longitude, results);
                if (results[0] >= 2f) {
                    sessionTrail.add(latLng);
                }
            }
        }

        resolveAddressAsync(location, now);
        pushToFirebase(location, now);

        LiveUpdate update = new LiveUpdate(
                latLng,
                location.hasSpeed() ? location.getSpeed() : 0f,
                location.hasBearing() ? location.getBearing() : 0f,
                location.hasAccuracy() ? location.getAccuracy() : 0f,
                lastResolvedAddress,
                now
        );
        latestUpdate.postValue(update);
    }

    private void resolveAddressAsync(Location location, long now) {
        boolean shouldGeocode = lastGeocodedLocation == null
                || location.distanceTo(lastGeocodedLocation) > 25f
                || (now - lastGeocodeTimeMs) > 15000L;

        if (!shouldGeocode || geocoderExecutor.isShutdown()) {
            return;
        }

        lastGeocodedLocation = new Location(location);
        lastGeocodeTimeMs = now;

        geocoderExecutor.execute(() -> {
            try {
                Geocoder geocoder = new Geocoder(getApplicationContext(), Locale.getDefault());
                List<Address> addresses = geocoder.getFromLocation(location.getLatitude(), location.getLongitude(), 1);
                if (addresses != null && !addresses.isEmpty()) {
                    Address address = addresses.get(0);
                    String thoroughfare = address.getThoroughfare();
                    String subLocality = address.getSubLocality();
                    String locality = address.getLocality();

                    String formatted;
                    if (thoroughfare != null && locality != null) {
                        formatted = thoroughfare + ", " + locality;
                    } else if (subLocality != null && locality != null) {
                        formatted = subLocality + ", " + locality;
                    } else if (address.getAddressLine(0) != null) {
                        formatted = address.getAddressLine(0);
                    } else if (locality != null) {
                        formatted = locality;
                    } else {
                        formatted = "Current Location";
                    }

                    lastResolvedAddress = formatted;
                    if (locationRef != null && isRunning) {
                        locationRef.child("address").setValue(formatted);
                    }
                    latestUpdate.postValue(new LiveUpdate(
                            new LatLng(location.getLatitude(), location.getLongitude()),
                            location.hasSpeed() ? location.getSpeed() : 0f,
                            location.hasBearing() ? location.getBearing() : 0f,
                            location.hasAccuracy() ? location.getAccuracy() : 0f,
                            formatted,
                            System.currentTimeMillis()
                    ));
                }
            } catch (Exception e) {
                Log.e(TAG, "Geocoder error", e);
            }
        });
    }

    private void pushToFirebase(Location location, long timestamp) {
        if (locationRef == null) {
            return;
        }
        Map<String, Object> data = new HashMap<>();
        data.put("latitude", location.getLatitude());
        data.put("longitude", location.getLongitude());
        data.put("speed", location.hasSpeed() ? location.getSpeed() : 0f);
        data.put("bearing", location.hasBearing() ? location.getBearing() : 0f);
        data.put("accuracy", location.hasAccuracy() ? location.getAccuracy() : 0f);
        data.put("address", lastResolvedAddress);
        data.put("timestamp", timestamp);
        data.put("isSharing", true);

        locationRef.updateChildren(data)
                .addOnFailureListener(e -> Log.e(TAG, "Failed to update Firebase live location", e));
    }

    private void stopTrackingInternal() {
        isRunning = false;
        trackingState.postValue(false);

        if (fusedLocationClient != null && locationCallback != null) {
            fusedLocationClient.removeLocationUpdates(locationCallback);
        }
        if (locationRef != null) {
            Map<String, Object> stopData = new HashMap<>();
            stopData.put("isSharing", false);
            stopData.put("timestamp", System.currentTimeMillis());
            locationRef.updateChildren(stopData);
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        if (fusedLocationClient != null && locationCallback != null) {
            fusedLocationClient.removeLocationUpdates(locationCallback);
        }
        if (geocoderExecutor != null && !geocoderExecutor.isShutdown()) {
            geocoderExecutor.shutdownNow();
        }
        isRunning = false;
        trackingState.postValue(false);
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
