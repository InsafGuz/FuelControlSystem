package com.example.fuelcontrollab2;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.preference.PreferenceManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import org.json.JSONArray;
import org.json.JSONObject;
import org.osmdroid.config.Configuration;
import org.osmdroid.tileprovider.tilesource.TileSourceFactory;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.Marker;
import org.osmdroid.views.overlay.Polyline;
import org.osmdroid.views.overlay.ScaleBarOverlay;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends AppCompatActivity implements LocationListener {

    private static final int REQUEST_PERMISSIONS = 200;
    private static final String CHANNEL_ID = "fuel_control_channel";
    private static final String PREF_NAME = "fuel_control_lab2_prefs";
    private static final String PREF_CONSUMPTION = "consumption";
    private static final String PREF_FUEL_LEFT = "fuel_left";
    private static final String PREF_PRICE = "price";
    private static final String PREF_TRACK = "track_json";
    private static final long LOCATION_INTERVAL_MS = 3000L;
    private static final float LOCATION_DISTANCE_M = 5f;

    private MapView mapView;
    private TextView tvLocation;
    private TextView tvStats;
    private TextView tvFuel;
    private TextView tvStatus;
    private EditText etConsumption;
    private EditText etFuelLeft;
    private EditText etPrice;
    private EditText etRefuel;
    private Button btnStartStop;

    private LocationManager locationManager;
    private Location currentLocation;
    private Location lastTrackLocation;
    private Marker userMarker;
    private Polyline routeLine;
    private Polyline trackLine;

    private boolean isListeningLocation = false;
    private boolean isTracking = false;
    private boolean fuelWarningShown = false;
    private long trackingStartMillis = 0L;
    private float totalDistanceMeters = 0f;
    private int simulationIndex = 0;

    private final List<GeoPoint> caminoRoute = new ArrayList<>();
    private final List<GeoPoint> trackPoints = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Configuration.getInstance().load(this, PreferenceManager.getDefaultSharedPreferences(this));
        Configuration.getInstance().setUserAgentValue(BuildConfig.APPLICATION_ID);

        setContentView(R.layout.activity_main);

        mapView = findViewById(R.id.mapView);
        tvLocation = findViewById(R.id.tvLocation);
        tvStats = findViewById(R.id.tvStats);
        tvFuel = findViewById(R.id.tvFuel);
        tvStatus = findViewById(R.id.tvStatus);
        etConsumption = findViewById(R.id.etConsumption);
        etFuelLeft = findViewById(R.id.etFuelLeft);
        etPrice = findViewById(R.id.etPrice);
        etRefuel = findViewById(R.id.etRefuel);
        btnStartStop = findViewById(R.id.btnStartStop);
        Button btnCenter = findViewById(R.id.btnCenter);
        Button btnClearTrack = findViewById(R.id.btnClearTrack);
        Button btnSaveFuel = findViewById(R.id.btnSaveFuel);
        Button btnAddRefuel = findViewById(R.id.btnAddRefuel);
        Button btnSimulate = findViewById(R.id.btnSimulate);

        locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        createNotificationChannel();
        loadFuelSettings();
        setupMap();
        setupCaminoScenario();
        setupTrackLine();
        loadTrack();
        updateAllTexts();

        btnStartStop.setOnClickListener(v -> toggleTracking());
        btnCenter.setOnClickListener(v -> centerOnUserOrRoute());
        btnClearTrack.setOnClickListener(v -> clearTrack());
        btnSaveFuel.setOnClickListener(v -> saveFuelSettings());
        btnAddRefuel.setOnClickListener(v -> addRefuel());
        btnSimulate.setOnClickListener(v -> simulateNextCaminoPoint());

        requestNeededPermissions();
    }

    @Override
    protected void onResume() {
        super.onResume();
        mapView.onResume();
        if (hasLocationPermission()) {
            startLocationUpdates();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        mapView.onPause();
        saveTrack();
        stopLocationUpdates();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        saveTrack();
    }

    private void setupMap() {
        mapView.setTileSource(TileSourceFactory.MAPNIK);
        mapView.setMultiTouchControls(true);
        mapView.getController().setZoom(10.0);
        mapView.getController().setCenter(new GeoPoint(42.88, -8.05));

        ScaleBarOverlay scaleBar = new ScaleBarOverlay(mapView);
        scaleBar.setAlignBottom(true);
        scaleBar.setAlignRight(true);
        mapView.getOverlays().add(scaleBar);
    }

    private void setupCaminoScenario() {
        caminoRoute.clear();
        caminoRoute.add(new GeoPoint(42.7780, -7.4146)); // Sarria
        caminoRoute.add(new GeoPoint(42.7835, -7.4640)); // Barbadelo
        caminoRoute.add(new GeoPoint(42.7894, -7.5680)); // Ferreiros
        caminoRoute.add(new GeoPoint(42.8064, -7.6160)); // Portomarin
        caminoRoute.add(new GeoPoint(42.8330, -7.6720)); // Gonzar
        caminoRoute.add(new GeoPoint(42.8590, -7.7570)); // Hospital da Cruz
        caminoRoute.add(new GeoPoint(42.8730, -7.8680)); // Palas de Rei
        caminoRoute.add(new GeoPoint(42.8880, -7.9090)); // San Xulian
        caminoRoute.add(new GeoPoint(42.9133, -8.0146)); // Melide
        caminoRoute.add(new GeoPoint(42.9140, -8.0640)); // Boente
        caminoRoute.add(new GeoPoint(42.9230, -8.1410)); // Ribadiso
        caminoRoute.add(new GeoPoint(42.9307, -8.1646)); // Arzua
        caminoRoute.add(new GeoPoint(42.9070, -8.2730)); // Salceda
        caminoRoute.add(new GeoPoint(42.9046, -8.3639)); // O Pedrouzo
        caminoRoute.add(new GeoPoint(42.8860, -8.5000)); // Monte do Gozo
        caminoRoute.add(new GeoPoint(42.8806, -8.5456)); // Santiago de Compostela

        routeLine = new Polyline();
        routeLine.setTitle("Маршрут El Camino de Santiago: Саррия — Сантьяго-де-Компостела");
        routeLine.setColor(Color.rgb(25, 118, 210));
        routeLine.setWidth(8f);
        routeLine.setPoints(caminoRoute);
        mapView.getOverlays().add(routeLine);

        addRouteMarker(0, "Старт: Саррия", "Начало маршрута El Camino de Santiago");
        addRouteMarker(3, "Portomarín", "Контрольная точка маршрута");
        addRouteMarker(6, "Palas de Rei", "Контрольная точка маршрута");
        addRouteMarker(8, "Melide", "Контрольная точка маршрута");
        addRouteMarker(11, "Arzúa", "Контрольная точка маршрута");
        addRouteMarker(13, "O Pedrouzo", "Контрольная точка маршрута");
        addRouteMarker(15, "Финиш: Сантьяго-де-Компостела", "Финиш маршрута");
    }

    private void setupTrackLine() {
        trackLine = new Polyline();
        trackLine.setTitle("Фактический трек пользователя");
        trackLine.setColor(Color.rgb(211, 47, 47));
        trackLine.setWidth(7f);
        mapView.getOverlays().add(trackLine);
    }

    private void addRouteMarker(int routeIndex, String title, String description) {
        GeoPoint point = caminoRoute.get(routeIndex);
        double kmFromStart = calculatePolylineDistanceKm(caminoRoute.subList(0, routeIndex + 1));
        double fuelFromStart = kmFromStart * getConsumption() / 100.0;
        Marker marker = new Marker(mapView);
        marker.setPosition(point);
        marker.setTitle(title);
        marker.setSubDescription(String.format(Locale.getDefault(),
                "%s\nОт старта: %.1f км | топливо по норме: %.2f л",
                description, kmFromStart, fuelFromStart));
        marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
        mapView.getOverlays().add(marker);
    }

    private void toggleTracking() {
        if (!hasLocationPermission()) {
            requestNeededPermissions();
            return;
        }

        isTracking = !isTracking;
        if (isTracking) {
            if (trackingStartMillis == 0L) {
                trackingStartMillis = System.currentTimeMillis();
            }
            lastTrackLocation = currentLocation == null ? null : new Location(currentLocation);
            btnStartStop.setText("Остановить трек");
            tvStatus.setText("Статус: запись трека и расчет топлива включены");
            startLocationUpdates();
        } else {
            btnStartStop.setText("Начать трек");
            tvStatus.setText("Статус: запись трека остановлена, данные сохранены");
            saveTrack();
        }
        updateAllTexts();
    }

    private void centerOnUserOrRoute() {
        if (currentLocation != null) {
            mapView.getController().animateTo(new GeoPoint(currentLocation.getLatitude(), currentLocation.getLongitude()));
            mapView.getController().setZoom(16.0);
        } else {
            mapView.getController().animateTo(new GeoPoint(42.88, -8.05));
            mapView.getController().setZoom(10.0);
            Toast.makeText(this, "Текущая локация пока не получена", Toast.LENGTH_SHORT).show();
        }
    }

    private void clearTrack() {
        trackPoints.clear();
        totalDistanceMeters = 0f;
        lastTrackLocation = currentLocation == null ? null : new Location(currentLocation);
        trackingStartMillis = isTracking ? System.currentTimeMillis() : 0L;
        simulationIndex = 0;
        fuelWarningShown = false;
        trackLine.setPoints(trackPoints);
        saveTrack();
        updateAllTexts();
        mapView.invalidate();
        tvStatus.setText("Статус: фактический трек очищен");
    }

    private boolean hasLocationPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestNeededPermissions() {
        List<String> permissions = new ArrayList<>();
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            permissions.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            permissions.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS);
        }

        if (!permissions.isEmpty()) {
            ActivityCompat.requestPermissions(this, permissions.toArray(new String[0]), REQUEST_PERMISSIONS);
        } else {
            startLocationUpdates();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_PERMISSIONS) {
            if (hasLocationPermission()) {
                tvStatus.setText("Статус: разрешения получены, ожидаю координаты GPS/сети");
                startLocationUpdates();
            } else {
                tvStatus.setText("Статус: геолокация запрещена, карта работает без трека");
                Toast.makeText(this, "Для ЛР нужно разрешить доступ к геолокации", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void startLocationUpdates() {
        if (!hasLocationPermission() || locationManager == null || isListeningLocation) {
            return;
        }
        boolean requested = false;
        try {
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, LOCATION_INTERVAL_MS, LOCATION_DISTANCE_M, this);
                Location lastGps = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER);
                if (lastGps != null) onLocationChanged(lastGps);
                requested = true;
            }
            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, LOCATION_INTERVAL_MS, LOCATION_DISTANCE_M, this);
                Location lastNetwork = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
                if (lastNetwork != null) onLocationChanged(lastNetwork);
                requested = true;
            }
            isListeningLocation = requested;
            if (requested && !isTracking) {
                tvStatus.setText("Статус: координаты GPS/сети получаются, трек пока не записывается");
            } else if (!requested) {
                tvStatus.setText("Статус: включите GPS или геолокацию по сети");
            }
        } catch (SecurityException e) {
            tvStatus.setText("Статус: нет разрешения на геолокацию");
        }
    }

    private void stopLocationUpdates() {
        if (locationManager != null && isListeningLocation) {
            try {
                locationManager.removeUpdates(this);
            } catch (SecurityException ignored) {
            }
        }
        isListeningLocation = false;
    }

    @Override
    public void onLocationChanged(@NonNull Location location) {
        currentLocation = new Location(location);
        updateUserMarker(currentLocation);
        updateLocationText(currentLocation);

        if (isTracking) {
            appendTrackPoint(currentLocation);
        }

        updateAllTexts();
        checkFuelWarning();
        mapView.invalidate();
    }

    @Override
    public void onProviderEnabled(@NonNull String provider) {
        tvStatus.setText("Статус: провайдер геолокации включен: " + provider);
    }

    @Override
    public void onProviderDisabled(@NonNull String provider) {
        tvStatus.setText("Статус: провайдер геолокации отключен: " + provider);
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onStatusChanged(String provider, int status, Bundle extras) {
        // Оставлено для совместимости со старыми версиями Android.
    }

    private void updateUserMarker(Location location) {
        GeoPoint point = new GeoPoint(location.getLatitude(), location.getLongitude());
        if (userMarker == null) {
            userMarker = new Marker(mapView);
            userMarker.setTitle("Моё местоположение");
            userMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
            mapView.getOverlays().add(userMarker);
        }
        userMarker.setPosition(point);
        userMarker.setSubDescription(String.format(Locale.getDefault(),
                "%.5f, %.5f", location.getLatitude(), location.getLongitude()));
    }

    private void updateLocationText(Location location) {
        String accuracy = location.hasAccuracy()
                ? String.format(Locale.getDefault(), " | точность: %.0f м", location.getAccuracy())
                : "";
        String speed = location.hasSpeed()
                ? String.format(Locale.getDefault(), " | скорость: %.1f км/ч", location.getSpeed() * 3.6)
                : "";
        tvLocation.setText(String.format(Locale.getDefault(), "Локация: %.5f, %.5f%s%s",
                location.getLatitude(), location.getLongitude(), accuracy, speed));
    }

    private void appendTrackPoint(Location location) {
        GeoPoint point = new GeoPoint(location.getLatitude(), location.getLongitude());

        if (trackPoints.isEmpty()) {
            trackPoints.add(point);
            lastTrackLocation = new Location(location);
            trackLine.setPoints(trackPoints);
            saveTrack();
            return;
        }

        float distance = lastTrackLocation == null
                ? distanceMeters(trackPoints.get(trackPoints.size() - 1), point)
                : lastTrackLocation.distanceTo(location);

        if (distance >= 2f) {
            totalDistanceMeters += distance;
            trackPoints.add(point);
            lastTrackLocation = new Location(location);
            trackLine.setPoints(trackPoints);
            saveTrack();
        }
    }

    private void simulateNextCaminoPoint() {
        if (simulationIndex >= caminoRoute.size()) {
            Toast.makeText(this, "Симуляция маршрута завершена", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!isTracking) {
            isTracking = true;
            trackingStartMillis = System.currentTimeMillis();
            btnStartStop.setText("Остановить трек");
        }
        GeoPoint point = caminoRoute.get(simulationIndex);
        Location simulated = new Location("camino_simulation");
        simulated.setLatitude(point.getLatitude());
        simulated.setLongitude(point.getLongitude());
        simulated.setAccuracy(5f);
        simulated.setTime(System.currentTimeMillis());
        simulated.setSpeed(1.4f);
        onLocationChanged(simulated);
        mapView.getController().animateTo(point);
        mapView.getController().setZoom(14.0);
        tvStatus.setText("Статус: добавлена контрольная точка Camino №" + (simulationIndex + 1));
        simulationIndex++;
    }

    private float distanceMeters(GeoPoint a, GeoPoint b) {
        return distanceMeters(a.getLatitude(), a.getLongitude(), b.getLatitude(), b.getLongitude());
    }

    private float distanceMeters(double lat1, double lon1, double lat2, double lon2) {
        float[] result = new float[1];
        Location.distanceBetween(lat1, lon1, lat2, lon2, result);
        return result[0];
    }

    private void updateAllTexts() {
        updateStatsText();
        updateFuelText();
    }

    private void updateStatsText() {
        double routeKm = calculatePolylineDistanceKm(caminoRoute);
        double trackKm = totalDistanceMeters / 1000.0;
        double avgSpeedKmh = 0.0;
        if (trackingStartMillis > 0L) {
            long elapsedMs = Math.max(1L, System.currentTimeMillis() - trackingStartMillis);
            double hours = elapsedMs / 3600000.0;
            avgSpeedKmh = trackKm / hours;
        }
        tvStats.setText(String.format(Locale.getDefault(),
                "Маршрут Camino: %.1f км | Мой трек: %.2f км | Средняя скорость: %.1f км/ч",
                routeKm, trackKm, avgSpeedKmh));
    }

    private void updateFuelText() {
        double consumption = getConsumption();
        double fuelLeftStart = getFuelLeft();
        double price = getFuelPrice();
        double routeKm = calculatePolylineDistanceKm(caminoRoute);
        double trackKm = totalDistanceMeters / 1000.0;
        double usedLiters = trackKm * consumption / 100.0;
        double usedCost = usedLiters * price;
        double remainingLiters = Math.max(0.0, fuelLeftStart - usedLiters);
        double rangeKm = consumption > 0.0 ? remainingLiters * 100.0 / consumption : 0.0;
        double routeNeedLiters = routeKm * consumption / 100.0;
        double routeCost = routeNeedLiters * price;
        double remainingRouteKm = estimateRemainingRouteKm();
        double remainingNeedLiters = remainingRouteKm * consumption / 100.0;

        String fuelStatus;
        if (remainingLiters <= 2.0) {
            fuelStatus = "Критично: топлива почти нет";
        } else if (remainingLiters < remainingNeedLiters) {
            fuelStatus = "Внимание: топлива не хватит до финиша";
        } else {
            fuelStatus = "Норма: топлива достаточно по текущему расчету";
        }

        tvFuel.setText(String.format(Locale.getDefault(),
                "Контроль топлива:\n" +
                        "Расход: %.1f л/100 км | в баке на старте: %.1f л | цена: %.2f/л\n" +
                        "По моему треку: израсходовано %.2f л, стоимость %.2f, остаток %.2f л\n" +
                        "Запас хода: %.1f км | до финиша по маршруту: %.1f км, нужно %.2f л\n" +
                        "Весь Camino: нужно %.2f л, стоимость %.2f\n%s",
                consumption, fuelLeftStart, price,
                usedLiters, usedCost, remainingLiters,
                rangeKm, remainingRouteKm, remainingNeedLiters,
                routeNeedLiters, routeCost, fuelStatus));
    }

    private double calculatePolylineDistanceKm(List<GeoPoint> points) {
        if (points.size() < 2) return 0.0;
        float total = 0f;
        for (int i = 1; i < points.size(); i++) {
            total += distanceMeters(points.get(i - 1), points.get(i));
        }
        return total / 1000.0;
    }

    private double estimateRemainingRouteKm() {
        if (caminoRoute.isEmpty()) return 0.0;
        GeoPoint currentPoint;
        if (currentLocation != null) {
            currentPoint = new GeoPoint(currentLocation.getLatitude(), currentLocation.getLongitude());
        } else if (!trackPoints.isEmpty()) {
            currentPoint = trackPoints.get(trackPoints.size() - 1);
        } else {
            return calculatePolylineDistanceKm(caminoRoute);
        }

        int nearestIndex = 0;
        float nearestDistance = Float.MAX_VALUE;
        for (int i = 0; i < caminoRoute.size(); i++) {
            float d = distanceMeters(currentPoint, caminoRoute.get(i));
            if (d < nearestDistance) {
                nearestDistance = d;
                nearestIndex = i;
            }
        }

        float remaining = nearestDistance;
        for (int i = nearestIndex + 1; i < caminoRoute.size(); i++) {
            remaining += distanceMeters(caminoRoute.get(i - 1), caminoRoute.get(i));
        }
        return remaining / 1000.0;
    }

    private void checkFuelWarning() {
        if (fuelWarningShown) return;
        double consumption = getConsumption();
        double fuelLeftStart = getFuelLeft();
        double trackKm = totalDistanceMeters / 1000.0;
        double usedLiters = trackKm * consumption / 100.0;
        double remainingLiters = Math.max(0.0, fuelLeftStart - usedLiters);
        double remainingNeedLiters = estimateRemainingRouteKm() * consumption / 100.0;

        if (isTracking && (remainingLiters <= 2.0 || remainingLiters < remainingNeedLiters)) {
            fuelWarningShown = true;
            String text = String.format(Locale.getDefault(),
                    "Остаток %.2f л, до финиша нужно %.2f л. Рекомендуется заправка.",
                    remainingLiters, remainingNeedLiters);
            tvStatus.setText("Предупреждение топлива: " + text);
            Toast.makeText(this, text, Toast.LENGTH_LONG).show();
            vibrate();
            showFuelNotification(text);
        }
    }

    private void loadFuelSettings() {
        SharedPreferences prefs = getSharedPreferences(PREF_NAME, MODE_PRIVATE);
        etConsumption.setText(prefs.getString(PREF_CONSUMPTION, "7.5"));
        etFuelLeft.setText(prefs.getString(PREF_FUEL_LEFT, "40"));
        etPrice.setText(prefs.getString(PREF_PRICE, "60"));
    }

    private void saveFuelSettings() {
        SharedPreferences prefs = getSharedPreferences(PREF_NAME, MODE_PRIVATE);
        prefs.edit()
                .putString(PREF_CONSUMPTION, etConsumption.getText().toString().trim())
                .putString(PREF_FUEL_LEFT, etFuelLeft.getText().toString().trim())
                .putString(PREF_PRICE, etPrice.getText().toString().trim())
                .apply();
        fuelWarningShown = false;
        updateAllTexts();
        Toast.makeText(this, "Параметры топлива сохранены", Toast.LENGTH_SHORT).show();
        tvStatus.setText("Статус: параметры топлива сохранены");
    }

    private void addRefuel() {
        double liters = readDouble(etRefuel, 0.0);
        if (liters <= 0.0) {
            Toast.makeText(this, "Введите количество литров для заправки", Toast.LENGTH_SHORT).show();
            return;
        }
        double newFuelLeft = getFuelLeft() + liters;
        etFuelLeft.setText(String.format(Locale.US, "%.2f", newFuelLeft));
        saveFuelSettings();
        tvStatus.setText(String.format(Locale.getDefault(), "Статус: добавлена заправка %.2f л", liters));
    }

    private double getConsumption() {
        return Math.max(0.1, readDouble(etConsumption, 7.5));
    }

    private double getFuelLeft() {
        return Math.max(0.0, readDouble(etFuelLeft, 40.0));
    }

    private double getFuelPrice() {
        return Math.max(0.0, readDouble(etPrice, 60.0));
    }

    private double readDouble(EditText editText, double defaultValue) {
        try {
            String text = editText.getText().toString().trim().replace(',', '.');
            if (text.isEmpty()) return defaultValue;
            return Double.parseDouble(text);
        } catch (Exception e) {
            return defaultValue;
        }
    }

    private void saveTrack() {
        try {
            JSONArray array = new JSONArray();
            for (GeoPoint point : trackPoints) {
                JSONObject object = new JSONObject();
                object.put("lat", point.getLatitude());
                object.put("lon", point.getLongitude());
                array.put(object);
            }
            getSharedPreferences(PREF_NAME, MODE_PRIVATE)
                    .edit()
                    .putString(PREF_TRACK, array.toString())
                    .apply();
        } catch (Exception ignored) {
        }
    }

    private void loadTrack() {
        SharedPreferences prefs = getSharedPreferences(PREF_NAME, MODE_PRIVATE);
        String json = prefs.getString(PREF_TRACK, "[]");
        try {
            JSONArray array = new JSONArray(json);
            trackPoints.clear();
            for (int i = 0; i < array.length(); i++) {
                JSONObject object = array.getJSONObject(i);
                trackPoints.add(new GeoPoint(object.getDouble("lat"), object.getDouble("lon")));
            }
            totalDistanceMeters = 0f;
            for (int i = 1; i < trackPoints.size(); i++) {
                totalDistanceMeters += distanceMeters(trackPoints.get(i - 1), trackPoints.get(i));
            }
            if (!trackPoints.isEmpty()) {
                GeoPoint last = trackPoints.get(trackPoints.size() - 1);
                lastTrackLocation = new Location("saved_track");
                lastTrackLocation.setLatitude(last.getLatitude());
                lastTrackLocation.setLongitude(last.getLongitude());
            }
            if (trackLine != null) {
                trackLine.setPoints(trackPoints);
            }
        } catch (Exception ignored) {
            trackPoints.clear();
            totalDistanceMeters = 0f;
        }
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Контроль топлива",
                    NotificationManager.IMPORTANCE_HIGH
            );
            channel.setDescription("Предупреждения о недостатке топлива на маршруте");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    private void showFuelNotification(String text) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return;
        }

        Intent intent = new Intent(this, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_map)
                .setContentTitle("Система контроля топлива")
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true);

        NotificationManagerCompat.from(this).notify(2600, builder.build());
    }

    private void vibrate() {
        Vibrator vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        if (vibrator == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(600, VibrationEffect.DEFAULT_AMPLITUDE));
        } else {
            vibrator.vibrate(600);
        }
    }
}
