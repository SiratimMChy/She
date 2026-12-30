package com.example.she;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;
import androidx.fragment.app.Fragment;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.maps.model.LatLng;
import com.google.firebase.auth.FirebaseAuth;

import org.json.JSONArray;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class Maps extends Fragment {

    private static final int LOCATION_PERMISSION_REQUEST_CODE = 100;
    private static final int NOTIFICATION_PERMISSION_REQUEST_CODE = 101;

    private FusedLocationProviderClient fusedLocationClient;
    private WebView mapWebView;
    private boolean isMapPageLoaded = false;
    private ProgressBar progressBar;
    private String userID;
    private boolean pendingStartSharing = false;
    private boolean isSatelliteMode = false;

    private View statusDot;
    private TextView tvTopStatus;
    private TextView tvMapType;
    private TextView tvTrackingTitle;
    private TextView tvTrackingSubtitle;
    private TextView tvCoords;
    private TextView tvSpeed;
    private TextView tvAccuracy;
    private TextView tvMode;
    private Button shareLocationButton;
    private Button reshareLinkButton;
    private final ExecutorService geocodeExecutor = Executors.newSingleThreadExecutor();

    private LatLng pendingLatLng = null;
    private float pendingBearing = 0f;
    private float pendingAccuracy = 15f;
    private List<LatLng> pendingTrail = null;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        FirebaseAuth mAuth = FirebaseAuth.getInstance();
        userID = mAuth.getCurrentUser() != null ? mAuth.getCurrentUser().getUid() : "unknown_user";
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity());
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_maps, container, false);
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        mapWebView = view.findViewById(R.id.mapWebView);
        progressBar = view.findViewById(R.id.progress_bar);
        statusDot = view.findViewById(R.id.statusDot);
        tvTopStatus = view.findViewById(R.id.tvTopStatus);
        tvMapType = view.findViewById(R.id.tvMapType);
        tvTrackingTitle = view.findViewById(R.id.tvTrackingTitle);
        tvTrackingSubtitle = view.findViewById(R.id.tvTrackingSubtitle);
        tvCoords = view.findViewById(R.id.tvCoords);
        tvSpeed = view.findViewById(R.id.tvSpeed);
        tvAccuracy = view.findViewById(R.id.tvAccuracy);
        tvMode = view.findViewById(R.id.tvMode);
        shareLocationButton = view.findViewById(R.id.btn_share_location);
        reshareLinkButton = view.findViewById(R.id.btn_reshare_link);

        setupWebViewMap();

        View btnMapType = view.findViewById(R.id.btn_map_type);
        if (btnMapType != null) {
            btnMapType.setOnClickListener(v -> {
                isSatelliteMode = !isSatelliteMode;
                String mode = isSatelliteMode ? "satellite" : "normal";
                if (tvMapType != null) {
                    tvMapType.setText(isSatelliteMode ? "Normal" : "Satellite");
                }
                if (mapWebView != null && isMapPageLoaded) {
                    mapWebView.evaluateJavascript("setMapType('" + mode + "')", null);
                }
            });
        }

        if (reshareLinkButton != null) {
            reshareLinkButton.setOnClickListener(v -> shareLiveLocationLink());
        }

        View fabRecenter = view.findViewById(R.id.fab_recenter);
        if (fabRecenter != null) {
            fabRecenter.setOnClickListener(v -> {
                if (mapWebView != null && isMapPageLoaded) {
                    mapWebView.evaluateJavascript("recenterMap()", null);
                }
                if (!checkLocationPermission()) {
                    requestLocationPermission();
                } else if (!LiveLocationService.isCurrentlyTracking()) {
                    fetchCurrentLocation();
                }
            });
        }

        shareLocationButton.setOnClickListener(v -> {
            if (LiveLocationService.isCurrentlyTracking()) {
                LiveLocationService.stopTracking(requireContext());
                Toast.makeText(requireContext(), "Stopped sharing live location.", Toast.LENGTH_SHORT).show();
            } else {
                startLiveSharingFlow();
            }
        });

        observeLiveTracking();

        if (checkLocationPermission()) {
            fetchCurrentLocation();
        } else {
            requestLocationPermission();
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void setupWebViewMap() {
        WebSettings settings = mapWebView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);

        mapWebView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                isMapPageLoaded = true;
                if (isSatelliteMode) {
                    mapWebView.evaluateJavascript("setMapType('satellite')", null);
                }
                if (pendingLatLng != null) {
                    pushLocationToWebView(pendingLatLng, pendingBearing, pendingAccuracy, pendingTrail);
                }
            }
        });

        mapWebView.loadUrl("file:///android_asset/in_app_map.html");
    }

    private void observeLiveTracking() {
        LiveLocationService.getTrackingState().observe(getViewLifecycleOwner(), isSharing -> {
            boolean active = Boolean.TRUE.equals(isSharing);
            if (active) {
                shareLocationButton.setText("STOP SHARING");
                if (reshareLinkButton != null) reshareLinkButton.setVisibility(View.VISIBLE);
                if (statusDot != null) {
                    statusDot.setBackgroundTintList(ColorStateList.valueOf(0xFF10B981));
                }
                if (tvTopStatus != null) tvTopStatus.setText("Live GPS Active");
                if (tvTrackingSubtitle != null) {
                    tvTrackingSubtitle.setText("● LIVE BROADCASTING");
                    tvTrackingSubtitle.setTextColor(0xFF10B981);
                }
                if (tvMode != null) tvMode.setText("Live");
            } else {
                shareLocationButton.setText("SHARE LIVE LOCATION");
                if (reshareLinkButton != null) reshareLinkButton.setVisibility(View.GONE);
                if (statusDot != null) {
                    statusDot.setBackgroundTintList(ColorStateList.valueOf(0xFF888888));
                }
                if (tvTopStatus != null) tvTopStatus.setText("Live Safety Map");
                if (tvTrackingSubtitle != null) {
                    tvTrackingSubtitle.setText("READY TO SHARE");
                    tvTrackingSubtitle.setTextColor(0xFFFF4B88);
                }
                if (tvMode != null) tvMode.setText("Standby");
            }
        });

        LiveLocationService.getLatestUpdate().observe(getViewLifecycleOwner(), update -> {
            if (update == null) {
                return;
            }
            updateUiAndMap(update.latLng, update.bearing, update.accuracy, update.speedMps, update.address, LiveLocationService.getSessionTrailSnapshot());
        });
    }

    private void startLiveSharingFlow() {
        if (!checkLocationPermission()) {
            pendingStartSharing = true;
            requestLocationPermission();
            return;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFICATION_PERMISSION_REQUEST_CODE);
        }

        LiveLocationService.startTracking(requireContext());
        Toast.makeText(requireContext(), "Sharing live location...", Toast.LENGTH_SHORT).show();
        shareLiveLocationLink();
    }

    private boolean checkLocationPermission() {
        return ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestLocationPermission() {
        requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, LOCATION_PERMISSION_REQUEST_CODE);
    }

    private void fetchCurrentLocation() {
        if (!checkLocationPermission()) {
            return;
        }
        progressBar.setVisibility(View.VISIBLE);

        fusedLocationClient.getLastLocation().addOnCompleteListener(task -> {
            if (!isAdded()) return;
            progressBar.setVisibility(View.GONE);
            if (task.isSuccessful() && task.getResult() != null) {
                Location location = task.getResult();
                resolveAndShowInitialLocation(location);
            } else {
                requestSingleLocationUpdate();
            }
        });
    }

    private void requestSingleLocationUpdate() {
        if (!checkLocationPermission()) {
            return;
        }
        LocationRequest singleRequest = new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 3000L)
                .setMaxUpdates(1)
                .build();

        fusedLocationClient.requestLocationUpdates(singleRequest, new LocationCallback() {
            @Override
            public void onLocationResult(@NonNull LocationResult locationResult) {
                fusedLocationClient.removeLocationUpdates(this);
                if (!isAdded()) return;
                if (locationResult.getLastLocation() != null) {
                    resolveAndShowInitialLocation(locationResult.getLastLocation());
                }
            }
        }, Looper.getMainLooper());
    }

    private void resolveAndShowInitialLocation(Location location) {
        LatLng latLng = new LatLng(location.getLatitude(), location.getLongitude());
        float bearing = location.hasBearing() ? location.getBearing() : 0f;
        float accuracy = location.hasAccuracy() ? location.getAccuracy() : 15f;
        float speed = location.hasSpeed() ? location.getSpeed() : 0f;

        updateUiAndMap(latLng, bearing, accuracy, speed, "Current Location", null);
        if (geocodeExecutor.isShutdown()) return;

        geocodeExecutor.execute(() -> {
            String placeName = getAddressFromLatLng(latLng);
            if (isAdded()) {
                requireActivity().runOnUiThread(() -> {
                    if (isAdded() && tvTrackingTitle != null) {
                        tvTrackingTitle.setText(placeName);
                    }
                });
            }
        });
    }

    private void updateUiAndMap(LatLng location, float bearing, float accuracy, float speedMps, String placeName, @Nullable List<LatLng> trail) {
        pendingLatLng = location;
        pendingBearing = bearing;
        pendingAccuracy = accuracy;
        pendingTrail = trail;

        if (isMapPageLoaded && mapWebView != null) {
            pushLocationToWebView(location, bearing, accuracy, trail);
        }

        if (tvTrackingTitle != null && placeName != null && !placeName.isEmpty()) {
            tvTrackingTitle.setText(placeName);
        }
        if (tvCoords != null) {
            tvCoords.setText(String.format(Locale.getDefault(), "%.5f, %.5f", location.latitude, location.longitude));
        }
        if (tvSpeed != null) {
            float kmh = speedMps * 3.6f;
            tvSpeed.setText(kmh >= 1.0f ? String.format(Locale.getDefault(), "%.1f km/h", kmh) : "0.0 km/h");
        }
        if (tvAccuracy != null && accuracy > 0f) {
            tvAccuracy.setText(String.format(Locale.getDefault(), "±%d m", Math.round(accuracy)));
        }
    }

    private void pushLocationToWebView(LatLng location, float bearing, float accuracy, @Nullable List<LatLng> trail) {
        JSONArray trailJson = new JSONArray();
        if (trail != null) {
            for (LatLng p : trail) {
                JSONArray pt = new JSONArray();
                try {
                    pt.put(p.latitude);
                    pt.put(p.longitude);
                    trailJson.put(pt);
                } catch (Exception ignored) {
                }
            }
        }
        String js = String.format(
                Locale.US,
                "updateUserLocation(%f, %f, %f, %f, %s)",
                location.latitude,
                location.longitude,
                bearing,
                accuracy,
                trailJson.toString()
        );
        mapWebView.evaluateJavascript(js, null);
    }

    private String getAddressFromLatLng(LatLng latLng) {
        try {
            Geocoder geocoder = new Geocoder(requireContext().getApplicationContext(), Locale.getDefault());
            List<Address> addresses = geocoder.getFromLocation(latLng.latitude, latLng.longitude, 1);
            if (addresses != null && !addresses.isEmpty()) {
                Address address = addresses.get(0);
                String thoroughfare = address.getThoroughfare();
                String subLocality = address.getSubLocality();
                String locality = address.getLocality();

                if (thoroughfare != null && locality != null) {
                    return thoroughfare + ", " + locality;
                } else if (subLocality != null && locality != null) {
                    return subLocality + ", " + locality;
                } else if (address.getAddressLine(0) != null) {
                    return address.getAddressLine(0);
                } else if (locality != null) {
                    return locality;
                }
            }
        } catch (Exception e) {
            Log.e("Geocoder", "Error getting address", e);
        }
        return "Current Location";
    }

    private void shareLiveLocationLink() {
        String baseUrl = getString(R.string.live_map_base_url);
        if (!baseUrl.endsWith("/")) {
            baseUrl += "/";
        }
        String liveWebUrl = baseUrl + "?userId=" + userID;

        Intent shareIntent = new Intent(Intent.ACTION_SEND);
        shareIntent.setType("text/plain");
        shareIntent.putExtra(Intent.EXTRA_SUBJECT, "My Emergency Live Location");
        shareIntent.putExtra(Intent.EXTRA_TEXT, "I am sharing my live location for safety. Track my real-time movement here:\n" + liveWebUrl);

        startActivity(Intent.createChooser(shareIntent, "Share Live Location via"));
    }

    @Override
    public void onDestroyView() {
        if (mapWebView != null) {
            mapWebView.destroy();
            mapWebView = null;
        }
        isMapPageLoaded = false;
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        if (!geocodeExecutor.isShutdown()) {
            geocodeExecutor.shutdownNow();
        }
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == LOCATION_PERMISSION_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                fetchCurrentLocation();
                if (pendingStartSharing) {
                    pendingStartSharing = false;
                    startLiveSharingFlow();
                }
            } else {
                pendingStartSharing = false;
                Toast.makeText(requireContext(), "Location permission is required for live tracking.", Toast.LENGTH_SHORT).show();
            }
        }
    }
}
