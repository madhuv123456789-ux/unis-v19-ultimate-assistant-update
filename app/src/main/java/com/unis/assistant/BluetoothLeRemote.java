package com.unis.assistant;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.BluetoothStatusCodes;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.core.app.ActivityCompat;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class BluetoothLeRemote {
    public interface EventListener {
        void onEvent(JSONObject event);
    }

    public static final int REQUEST_PERMISSIONS = 281;
    public static final int REQUEST_ENABLE_BLUETOOTH = 282;
    private static final String TAG = "UNIS-BluetoothRemote";
    private static final long SCAN_DURATION_MS = 12_000L;
    private static final int MAX_VISIBLE_DEVICES = 8;

    private final Activity activity;
    private final EventListener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<String, BluetoothDevice> devices = new LinkedHashMap<>();
    private final Map<String, Integer> signalStrengths = new LinkedHashMap<>();
    private final Set<String> bleAdvertisementAddresses = new HashSet<>();
    private BluetoothAdapter adapter;
    private BluetoothLeScanner scanner;
    private BluetoothGatt gatt;
    private boolean scanning;
    private boolean deviceUpdatePending;
    private boolean classicDiscoveryRegistered;

    private final Runnable stopScanTask = this::stopScan;

    private final BroadcastReceiver classicDiscoveryReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || intent.getAction() == null) return;
            if (BluetoothDevice.ACTION_FOUND.equals(intent.getAction())) {
                BluetoothDevice device;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice.class);
                } else {
                    device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                }
                if (device == null) return;
                String address = safeAddress(device);
                if (address.isEmpty()) return;
                int rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, (short) -127);
                devices.put(address, device);
                signalStrengths.put(address, rssi);
                if (!deviceUpdatePending) {
                    deviceUpdatePending = true;
                    handler.postDelayed(publishDevicesTask, 300L);
                }
            } else if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(intent.getAction())) {
                emit(json("type", "status", "message", "Classic Bluetooth scan finished. Devices that support a direct connection are listed above."));
            }
        }
    };
    private final Runnable publishDevicesTask = () -> {
        deviceUpdatePending = false;
        emitDevices();
    };

    private final ScanCallback scanCallback = new ScanCallback() {
        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            rememberDevice(result);
        }

        @Override
        public void onBatchScanResults(List<ScanResult> results) {
            for (ScanResult result : results) rememberDevice(result);
        }

        @Override
        public void onScanFailed(int errorCode) {
            stopScan();
            emitError("Bluetooth scan failed (code " + errorCode + ").");
        }
    };

    private final BluetoothGattCallback gattCallback = new BluetoothGattCallback() {
        @Override
        public void onConnectionStateChange(BluetoothGatt changedGatt, int status, int newState) {
            if (changedGatt != gatt) {
                changedGatt.close();
                return;
            }
            if (status != BluetoothGatt.GATT_SUCCESS) {
                emitError("Bluetooth connection failed (code " + status + ").");
                closeGatt();
                return;
            }
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                emit(json("type", "connected", "address", safeAddress(changedGatt.getDevice())));
                if (!changedGatt.discoverServices()) {
                    emitError("Could not request the device's GATT services.");
                }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                closeGatt();
                emit(json("type", "disconnected"));
            }
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt changedGatt, int status) {
            if (changedGatt != gatt) return;
            if (status != BluetoothGatt.GATT_SUCCESS) {
                emitError("Could not read the device's GATT services (code " + status + ").");
                return;
            }
            emitServices(changedGatt);
        }

        @Override
        public void onCharacteristicRead(BluetoothGatt changedGatt,
                                         BluetoothGattCharacteristic characteristic,
                                         int status) {
            if (changedGatt != gatt) return;
            if (status == BluetoothGatt.GATT_SUCCESS) {
                emitCharacteristicValue(characteristic, characteristic.getValue());
            } else {
                emitError("Characteristic read failed (code " + status + ").");
            }
        }

        @Override
        public void onCharacteristicRead(BluetoothGatt changedGatt,
                                         BluetoothGattCharacteristic characteristic,
                                         byte[] value,
                                         int status) {
            if (changedGatt != gatt) return;
            if (status == BluetoothGatt.GATT_SUCCESS) {
                emitCharacteristicValue(characteristic, value);
            } else {
                emitError("Characteristic read failed (code " + status + ").");
            }
        }

        @Override
        public void onCharacteristicWrite(BluetoothGatt changedGatt,
                                          BluetoothGattCharacteristic characteristic,
                                          int status) {
            if (changedGatt != gatt) return;
            if (status == BluetoothGatt.GATT_SUCCESS) {
                emit(json("type", "writeComplete", "characteristic",
                        characteristic.getUuid().toString().toLowerCase(Locale.ROOT)));
            } else {
                emitError("Characteristic write failed (code " + status + ").");
            }
        }
    };

    public BluetoothLeRemote(Activity activity, EventListener listener) {
        this.activity = activity;
        this.listener = listener;
    }

    public void startScan() {
        if (!hasRequiredPermissions()) {
            requestRequiredPermissions();
            return;
        }
        startScanOrRequestBluetooth();
    }

    public void onPermissionResult(int[] grantResults) {
        if (hasRequiredPermissions()) startScanOrRequestBluetooth();
        else emitError("Bluetooth permissions were not granted. Allow nearby-device access to scan.");
    }

    public void onActivityResult(int resultCode) {
        if (resultCode == Activity.RESULT_OK) {
            startScanNow();
        } else {
            emitError("Bluetooth was not enabled. Enable it to scan for nearby BLE devices.");
        }
    }

    public void connect(String address) {
        if (!hasRequiredPermissions()) {
            requestRequiredPermissions();
            return;
        }
        if (address == null || !address.matches("(?i)([0-9a-f]{2}:){5}[0-9a-f]{2}")) {
            emitError("The selected device address is invalid.");
            return;
        }
        try {
            if (adapter == null) adapter = getAdapter();
            if (adapter == null || !adapter.isEnabled()) {
                emitError("Enable Bluetooth before connecting to a device.");
                return;
            }
            stopScan();
            closeGatt();
            BluetoothDevice device = devices.get(address.toUpperCase(Locale.ROOT));
            if (device == null) device = adapter.getRemoteDevice(address);
            if (device.getType() == BluetoothDevice.DEVICE_TYPE_CLASSIC) {
                emitError("This is a Classic Bluetooth device, not a BLE GATT device. Use the TV/computer mouse-pairing option if you want to control it.");
                return;
            }
            gatt = device.connectGatt(activity, false, gattCallback, BluetoothDevice.TRANSPORT_LE);
            if (gatt == null) emitError("Could not start the BLE connection.");
            else emit(json("type", "connecting", "address", address.toUpperCase(Locale.ROOT)));
        } catch (SecurityException error) {
            emitError("Bluetooth permission is required to connect.");
        } catch (IllegalArgumentException error) {
            emitError("The selected device address is invalid.");
        }
    }

    public void readCharacteristic(String serviceUuid, String characteristicUuid) {
        BluetoothGattCharacteristic characteristic = findCharacteristic(serviceUuid, characteristicUuid);
        if (characteristic == null) return;
        if ((characteristic.getProperties() & BluetoothGattCharacteristic.PROPERTY_READ) == 0) {
            emitError("This characteristic does not support reading.");
            return;
        }
        try {
            if (!gatt.readCharacteristic(characteristic)) emitError("The device did not accept the read request.");
        } catch (SecurityException error) {
            emitError("Bluetooth permission is required to read this characteristic.");
        }
    }

    public void writeCharacteristic(String serviceUuid, String characteristicUuid, String hexValue) {
        BluetoothGattCharacteristic characteristic = findCharacteristic(serviceUuid, characteristicUuid);
        if (characteristic == null) return;
        int properties = characteristic.getProperties();
        boolean withResponse = (properties & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0;
        boolean withoutResponse = (properties & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0;
        if (!withResponse && !withoutResponse) {
            emitError("This characteristic does not support writing.");
            return;
        }
        byte[] value = decodeHex(hexValue);
        if (value == null || value.length == 0 || value.length > 20) {
            emitError("Enter an even-length hexadecimal value from 1 to 20 bytes. Long GATT writes are not enabled.");
            return;
        }
        try {
            int writeType = withResponse
                    ? BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                    : BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                int result = gatt.writeCharacteristic(characteristic, value, writeType);
                if (result != BluetoothStatusCodes.SUCCESS) {
                    emitError("The device did not accept the write request (code " + result + ").");
                }
            } else {
                characteristic.setWriteType(writeType);
                characteristic.setValue(value);
                if (!gatt.writeCharacteristic(characteristic)) {
                    emitError("The device did not accept the write request.");
                }
            }
        } catch (SecurityException error) {
            emitError("Bluetooth permission is required to write to this characteristic.");
        }
    }

    public void disconnect() {
        closeGatt();
        emit(json("type", "disconnected"));
    }

    public void close() {
        stopScan();
        unregisterClassicDiscoveryReceiver();
        closeGatt();
    }

    private void startScanOrRequestBluetooth() {
        adapter = getAdapter();
        if (adapter == null) {
            emitError("This device does not provide Bluetooth LE.");
            return;
        }
        try {
            if (!adapter.isEnabled()) {
                emit(json("type", "status",
                        "message", "Bluetooth is off. Approve Android's prompt to turn it on."));
                activity.startActivityForResult(
                        new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE),
                        REQUEST_ENABLE_BLUETOOTH);
                return;
            }
        } catch (SecurityException error) {
            emitError("Bluetooth permission is required to check the adapter.");
            return;
        }
        startScanNow();
    }

    private void startScanNow() {
        if (!hasRequiredPermissions()) {
            requestRequiredPermissions();
            return;
        }
        if (adapter == null) adapter = getAdapter();
        try {
            if (adapter == null || !adapter.isEnabled()) {
                emitError("Bluetooth is unavailable or switched off.");
                return;
            }
            if (scanning) stopScan();
            if (!classicDiscoveryRegistered) {
                registerClassicDiscoveryReceiver();
            }
            scanner = adapter.getBluetoothLeScanner();
            devices.clear();
            signalStrengths.clear();
            bleAdvertisementAddresses.clear();
            boolean bleScanStarted = false;
            if (scanner != null) {
                scanner.startScan(null, new ScanSettings.Builder()
                        .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                        .build(), scanCallback);
                bleScanStarted = true;
            }
            scanning = bleScanStarted;
            if (adapter.isDiscovering()) adapter.cancelDiscovery();
            boolean startedClassic = adapter.startDiscovery();
            if (!bleScanStarted && !startedClassic) {
                emitError("Android could not start Bluetooth scanning. Check Bluetooth and nearby-device permission, then try again.");
                return;
            }
            scanning = true;
            handler.removeCallbacks(stopScanTask);
            handler.postDelayed(stopScanTask, SCAN_DURATION_MS);
            emit(json("type", "scanning",
                    "message", bleScanStarted
                            ? "Scanning nearby Bluetooth LE and Classic devices for 12 seconds…"
                            : "Scanning nearby Classic Bluetooth devices for 12 seconds…"));
            emitDevices();
        } catch (SecurityException error) {
            stopScan();
            emitError("Bluetooth scan permission is required.");
        } catch (Exception error) {
            stopScan();
            Log.e(TAG, "Unable to start Bluetooth scan", error);
            emitError("Could not start Bluetooth scanning: " + safeMessage(error));
        }
    }

    private void registerClassicDiscoveryReceiver() {
        IntentFilter filter = new IntentFilter(BluetoothDevice.ACTION_FOUND);
        filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                activity.registerReceiver(classicDiscoveryReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                activity.registerReceiver(classicDiscoveryReceiver, filter);
            }
            classicDiscoveryRegistered = true;
        } catch (SecurityException error) {
            emitError("Bluetooth permission is required to list nearby devices.");
        }
    }

    private void unregisterClassicDiscoveryReceiver() {
        if (!classicDiscoveryRegistered) return;
        try {
            activity.unregisterReceiver(classicDiscoveryReceiver);
        } catch (IllegalArgumentException error) {
            Log.w(TAG, "Classic Bluetooth discovery receiver was already unregistered", error);
        } finally {
            classicDiscoveryRegistered = false;
        }
    }

    private void rememberDevice(ScanResult result) {
        try {
            BluetoothDevice device = result.getDevice();
            String address = safeAddress(device);
            if (address.isEmpty() || shouldIgnoreDevice(adapter != null ? adapter.getAddress() : null, address)) return;
            devices.put(address, device);
            bleAdvertisementAddresses.add(address);
            signalStrengths.put(address, result.getRssi());
            if (!deviceUpdatePending) {
                deviceUpdatePending = true;
                handler.postDelayed(publishDevicesTask, 300L);
            }
        } catch (SecurityException error) {
            emitError("Bluetooth permission is required to list nearby devices.");
        }
    }

    static String normalizeDeviceName(String rawName, String address) {
        String candidate = rawName == null ? "" : rawName.trim();
        if (candidate.isEmpty()) return "Device " + address;
        candidate = candidate.replace("\u0000", " ").trim();
        if (candidate.isEmpty()) return "Device " + address;
        if (candidate.equalsIgnoreCase("Unknown device")
                || candidate.equalsIgnoreCase("Bluetooth device")) {
            return "Device " + address;
        }
        return candidate;
    }

    static String transportNameForDeviceType(int deviceType) {
        if (deviceType == BluetoothDevice.DEVICE_TYPE_LE) return "ble";
        if (deviceType == BluetoothDevice.DEVICE_TYPE_DUAL) return "dual";
        if (deviceType == BluetoothDevice.DEVICE_TYPE_CLASSIC) return "classic";
        return "unknown";
    }

    static String transportNameForDeviceType(int deviceType, boolean seenInBleScan) {
        String transport = transportNameForDeviceType(deviceType);
        if (seenInBleScan && deviceType == BluetoothDevice.DEVICE_TYPE_UNKNOWN) return "ble";
        return transport;
    }

    static boolean shouldIgnoreDevice(String localAddress, String candidateAddress) {
        String local = normalizeMacAddress(localAddress);
        String candidate = normalizeMacAddress(candidateAddress);
        return candidate.isEmpty()
                || local.equals(candidate)
                || candidate.equals("00:00:00:00:00:00")
                || candidate.equals("FF:FF:FF:FF:FF:FF");
    }

    private static String normalizeMacAddress(String address) {
        if (address == null) return "";
        String normalized = address.trim().toUpperCase(Locale.ROOT).replace("-", ":");
        while (normalized.contains(" ")) normalized = normalized.replace(" ", "");
        return normalized;
    }

    private void emitDevices() {
        List<String> addresses = new ArrayList<>(devices.keySet());
        Collections.sort(addresses, Comparator.comparingInt(
                address -> -signalStrengths.getOrDefault(address, -127)));

        JSONArray list = new JSONArray();
        int visibleCount = 0;
        for (String address : addresses) {
            if (visibleCount >= MAX_VISIBLE_DEVICES) break;
            BluetoothDevice device = devices.get(address);
            String rawName = "";
            try {
                if (device != null && device.getName() != null) rawName = device.getName();
            } catch (SecurityException error) {
                Log.w(TAG, "Unable to read BLE device name", error);
            }

            int deviceType = BluetoothDevice.DEVICE_TYPE_UNKNOWN;
            try {
                if (device != null) deviceType = device.getType();
            } catch (SecurityException error) {
                Log.w(TAG, "Unable to read Bluetooth device transport", error);
            }
            String transport = transportNameForDeviceType(
                    deviceType,
                    bleAdvertisementAddresses.contains(address));
            list.put(json("address", address, "name", normalizeDeviceName(rawName, address),
                    "rssi", signalStrengths.getOrDefault(address, -127),
                    "transport", transport));
            visibleCount++;
        }
        emit(json("type", "devices", "devices", list));
    }

    private void emitServices(BluetoothGatt changedGatt) {
        JSONArray services = new JSONArray();
        for (BluetoothGattService service : changedGatt.getServices()) {
            JSONArray characteristics = new JSONArray();
            for (BluetoothGattCharacteristic characteristic : service.getCharacteristics()) {
                int properties = characteristic.getProperties();
                characteristics.put(json(
                        "uuid", characteristic.getUuid().toString().toLowerCase(Locale.ROOT),
                        "readable", (properties & BluetoothGattCharacteristic.PROPERTY_READ) != 0,
                        "writable", (properties & (BluetoothGattCharacteristic.PROPERTY_WRITE
                                | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) != 0,
                        "notify", (properties & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0,
                        "indicate", (properties & BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0));
            }
            services.put(json("uuid", service.getUuid().toString().toLowerCase(Locale.ROOT),
                    "characteristics", characteristics));
        }
        emit(json("type", "services", "services", services));
    }

    private void emitCharacteristicValue(BluetoothGattCharacteristic characteristic, byte[] value) {
        StringBuilder hex = new StringBuilder();
        if (value != null) {
            for (byte item : value) hex.append(String.format(Locale.ROOT, "%02X", item & 0xff));
        }
        BluetoothGattService service = characteristic.getService();
        emit(json("type", "value",
                "service", service == null ? "" : service.getUuid().toString().toLowerCase(Locale.ROOT),
                "characteristic", characteristic.getUuid().toString().toLowerCase(Locale.ROOT),
                "hex", hex.toString()));
    }

    private BluetoothGattCharacteristic findCharacteristic(String serviceUuid, String characteristicUuid) {
        if (gatt == null) {
            emitError("Connect to a BLE device first.");
            return null;
        }
        try {
            UUID serviceId = UUID.fromString(serviceUuid);
            UUID characteristicId = UUID.fromString(characteristicUuid);
            BluetoothGattService service = gatt.getService(serviceId);
            BluetoothGattCharacteristic characteristic = service == null
                    ? null : service.getCharacteristic(characteristicId);
            if (characteristic == null) emitError("That characteristic is no longer available.");
            return characteristic;
        } catch (SecurityException error) {
            emitError("Bluetooth permission is required to access this device.");
            return null;
        } catch (IllegalArgumentException error) {
            emitError("The selected GATT service or characteristic UUID is invalid.");
            return null;
        }
    }

    public void stopScan() {
        handler.removeCallbacks(stopScanTask);
        try {
            if (adapter != null && adapter.isDiscovering()) {
                adapter.cancelDiscovery();
            }
        } catch (SecurityException error) {
            Log.w(TAG, "Unable to cancel classic discovery", error);
        }
        if (!scanning) return;
        scanning = false;
        try {
            if (scanner != null && hasScanPermission()) scanner.stopScan(scanCallback);
        } catch (SecurityException error) {
            Log.w(TAG, "Unable to stop BLE scan because permission was revoked", error);
        } catch (Exception error) {
            Log.w(TAG, "Unable to stop BLE scan", error);
        }
        handler.removeCallbacks(publishDevicesTask);
        deviceUpdatePending = false;
        emitDevices();
        emit(json("type", "scanStopped"));
    }

    private void closeGatt() {
        BluetoothGatt previous = gatt;
        gatt = null;
        if (previous == null) return;
        try {
            previous.disconnect();
        } catch (SecurityException error) {
            Log.w(TAG, "Bluetooth permission was revoked while disconnecting", error);
        } finally {
            previous.close();
        }
    }

    private BluetoothAdapter getAdapter() {
        BluetoothManager manager = (BluetoothManager) activity.getSystemService(Context.BLUETOOTH_SERVICE);
        return manager == null ? null : manager.getAdapter();
    }

    private boolean hasRequiredPermissions() {
        boolean bluetoothOk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                ? ActivityCompat.checkSelfPermission(activity, Manifest.permission.BLUETOOTH_SCAN)
                == PackageManager.PERMISSION_GRANTED
                && ActivityCompat.checkSelfPermission(activity, Manifest.permission.BLUETOOTH_CONNECT)
                == PackageManager.PERMISSION_GRANTED
                : true;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return bluetoothOk;
        boolean locationGranted =
                ActivityCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_FINE_LOCATION)
                        == PackageManager.PERMISSION_GRANTED
                || ActivityCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_COARSE_LOCATION)
                        == PackageManager.PERMISSION_GRANTED;
        return bluetoothOk && locationGranted;
    }

    private boolean hasScanPermission() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                ? ActivityCompat.checkSelfPermission(activity, Manifest.permission.BLUETOOTH_SCAN)
                == PackageManager.PERMISSION_GRANTED
                : ActivityCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || ActivityCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestRequiredPermissions() {
        String[] permissions = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                ? new String[]{Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT}
                : new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION};
        ActivityCompat.requestPermissions(activity, permissions, REQUEST_PERMISSIONS);
        emit(json("type", "status",
                "message", "Allow nearby-device access in Android's permission prompt to continue."));
    }

    private static byte[] decodeHex(String source) {
        if (source == null) return null;
        String hex = source.replaceAll("\\s+", "");
        if (hex.isEmpty() || (hex.length() & 1) != 0 || !hex.matches("(?i)[0-9a-f]+")) return null;
        byte[] bytes = new byte[hex.length() / 2];
        for (int index = 0; index < bytes.length; index++) {
            bytes[index] = (byte) Integer.parseInt(hex.substring(index * 2, index * 2 + 2), 16);
        }
        return bytes;
    }

    private static String safeAddress(BluetoothDevice device) {
        try {
            return device == null ? "" : device.getAddress().toUpperCase(Locale.ROOT);
        } catch (SecurityException error) {
            return "";
        }
    }

    private static String safeMessage(Exception error) {
        String message = error.getMessage();
        return message == null || message.trim().isEmpty() ? error.getClass().getSimpleName() : message;
    }

    private void emitError(String message) {
        emit(json("type", "error", "message", message));
    }

    private void emit(JSONObject event) {
        if (listener != null) listener.onEvent(event);
    }

    private static JSONObject json(Object... keyValues) {
        JSONObject result = new JSONObject();
        try {
            for (int index = 0; index + 1 < keyValues.length; index += 2) {
                result.put(String.valueOf(keyValues[index]), keyValues[index + 1]);
            }
        } catch (JSONException error) {
            throw new IllegalStateException("Could not construct Bluetooth remote event.", error);
        }
        return result;
    }
}
