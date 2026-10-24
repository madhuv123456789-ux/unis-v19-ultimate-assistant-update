package com.unis.assistant;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHidDevice;
import android.bluetooth.BluetoothHidDeviceAppSdpSettings;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;

import androidx.core.app.ActivityCompat;

import org.json.JSONException;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Set;
import java.util.concurrent.Executor;

public final class BluetoothHidMouseRemote {
    public interface EventListener {
        void onEvent(JSONObject event);
    }

    public static final int REQUEST_PERMISSIONS = 285;
    public static final int REQUEST_ENABLE_BLUETOOTH = 286;
    public static final int REQUEST_DISCOVERABLE = 287;
    private static final String TAG = "UNIS-HidMouse";
    private static final int REPORT_ID_MOUSE = 1;
    private static final int REPORT_ID_CONSUMER_CONTROL = 2;
    private static final int REPORT_ID_KEYBOARD = 3;
    private static final byte[] MOUSE_REPORT_DESCRIPTOR = {
            0x05, 0x01, 0x09, 0x02, (byte) 0xA1, 0x01, (byte) 0x85, REPORT_ID_MOUSE,
            0x09, 0x01, (byte) 0xA1, 0x00,
            0x05, 0x09, 0x19, 0x01, 0x29, 0x03, 0x15, 0x00, 0x25, 0x01, (byte) 0x95,
            0x03, 0x75, 0x01, (byte) 0x81, 0x02, (byte) 0x95, 0x01, 0x75, 0x05,
            (byte) 0x81, 0x03, 0x05, 0x01, 0x09, 0x30, 0x09, 0x31, 0x15, (byte) 0x81,
            0x25, 0x7f, 0x75, 0x08, (byte) 0x95, 0x02, (byte) 0x81, 0x06,
            0x09, 0x38, 0x15, (byte) 0x81, 0x25, 0x7f, 0x75, 0x08, (byte) 0x95,
            0x01, (byte) 0x81, 0x06, (byte) 0xC0,
            (byte) 0xC0, 0x05, 0x0c, 0x09, 0x01, (byte) 0xa1, 0x01, (byte) 0x85,
            REPORT_ID_CONSUMER_CONTROL, 0x15, 0x00, 0x26, (byte) 0xff, 0x03, 0x19, 0x00,
            0x2a, (byte) 0xff, 0x03, 0x75, 0x10, (byte) 0x95, 0x01, (byte) 0x81, 0x00,
            (byte) 0xc0,
            0x05, 0x01, 0x09, 0x06, (byte) 0xa1, 0x01, (byte) 0x85,
            REPORT_ID_KEYBOARD, 0x05, 0x07, 0x19, (byte) 0xe0, 0x29, (byte) 0xe7,
            0x15, 0x00, 0x25, 0x01, 0x75, 0x01, (byte) 0x95, 0x08, (byte) 0x81, 0x02,
            (byte) 0x95, 0x01, 0x75, 0x08, (byte) 0x81, 0x01,
            (byte) 0x95, 0x06, 0x75, 0x08, 0x15, 0x00, 0x25, 0x65, 0x05, 0x07,
            0x19, 0x00, 0x29, 0x65, (byte) 0x81, 0x00,
            (byte) 0xc0
    };

    private final Activity activity;
    private final EventListener listener;
    private final Executor callbackExecutor;
    private BluetoothHidDevice hidDevice;
    private BluetoothDevice connectedHost;
    private boolean appRegistered;
    private boolean discoverableRequested;
    private boolean bondReceiverRegistered;
    private long discoverableUntilElapsed;
    private int buttons;
    private int consumerControlUsage;
    private int keyboardUsage;

    private final BroadcastReceiver bondReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || !BluetoothDevice.ACTION_BOND_STATE_CHANGED.equals(intent.getAction())) return;
            BluetoothDevice device;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice.class);
            } else {
                device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
            }
            int state = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR);
            if (device == null || state != BluetoothDevice.BOND_BONDED) return;
            Log.i(TAG, "Bluetooth bond completed: " + safeName(device) + " type=" + device.getType());
            if (device.getType() == BluetoothDevice.DEVICE_TYPE_LE) {
                emitStatus("Paired with " + safeName(device) + ", but it only supports Bluetooth LE. The TV remote requires a TV/computer that accepts Classic Bluetooth HID mouse devices.");
                return;
            }
            emitBondedHosts();
            emitStatus("Bluetooth pairing completed with " + safeName(device) + ". Connecting as a mouse…");
            connectBondedHost(device.getAddress());
        }
    };

    private final BluetoothHidDevice.Callback callback = new BluetoothHidDevice.Callback() {
        @Override
        public void onAppStatusChanged(BluetoothDevice pluggedDevice, boolean registered) {
            appRegistered = registered;
            if (registered) {
                emit(json("type", "mouseReady", "name", "UNIS Mouse"));
                syncConnectedHosts();
                requestDiscoverable();
            } else {
                connectedHost = null;
                emit(json("type", "mouseStopped"));
            }
        }

        @Override
        public void onConnectionStateChanged(BluetoothDevice device, int state) {
            Log.i(TAG, "HID connection state changed: " + safeName(device) + " state=" + state);
            if (state == BluetoothProfile.STATE_CONNECTING) {
                emit(json("type", "mouseConnecting", "host", safeName(device)));
            } else if (state == BluetoothProfile.STATE_CONNECTED) {
                connectedHost = device;
                emit(json("type", "mouseConnected", "host", safeName(device)));
            } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                if (connectedHost != null && connectedHost.equals(device)) connectedHost = null;
                buttons = 0;
                consumerControlUsage = 0;
                keyboardUsage = 0;
                emit(json("type", "mouseDisconnected", "host", safeName(device)));
            }
        }

        @Override
        public void onGetReport(BluetoothDevice device, byte type, byte id, int bufferSize) {
            if (type == BluetoothHidDevice.REPORT_TYPE_INPUT && hidDevice != null
                    && (id == REPORT_ID_MOUSE || id == REPORT_ID_CONSUMER_CONTROL
                    || id == REPORT_ID_KEYBOARD)) {
                try {
                    byte[] report;
                    if (id == REPORT_ID_MOUSE) {
                        report = new byte[]{(byte) buttons, 0, 0, 0};
                    } else if (id == REPORT_ID_CONSUMER_CONTROL) {
                        report = new byte[]{(byte) consumerControlUsage, (byte) (consumerControlUsage >>> 8)};
                    } else {
                        report = keyboardReport(keyboardUsage);
                    }
                    hidDevice.replyReport(device, type, id, report);
                } catch (SecurityException error) {
                    emitError("Bluetooth permission is required to reply to the mouse host.");
                }
            } else if (hidDevice != null) {
                try {
                    hidDevice.reportError(device, BluetoothHidDevice.ERROR_RSP_UNSUPPORTED_REQ);
                } catch (SecurityException error) {
                    emitError("Bluetooth permission is required to reply to the mouse host.");
                }
            }
        }

        @Override
        public void onSetReport(BluetoothDevice device, byte type, byte id, byte[] data) {
            if (hidDevice == null) return;
            try {
                hidDevice.reportError(device, BluetoothHidDevice.ERROR_RSP_UNSUPPORTED_REQ);
            } catch (SecurityException error) {
                emitError("Bluetooth permission is required to reply to the mouse host.");
            }
        }

        @Override
        public void onVirtualCableUnplug(BluetoothDevice device) {
            if (hidDevice == null) return;
            try {
                hidDevice.disconnect(device);
            } catch (SecurityException error) {
                emitError("Bluetooth permission is required to disconnect the mouse host.");
            }
        }
    };

    public BluetoothHidMouseRemote(Activity activity, EventListener listener, Executor callbackExecutor) {
        this.activity = activity;
        this.listener = listener;
        this.callbackExecutor = callbackExecutor;
    }

    public void startPairing() {
        if (!hasRequiredPermissions()) {
            String[] permissions = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    ? new String[]{Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE}
                    : new String[]{Manifest.permission.ACCESS_FINE_LOCATION};
            ActivityCompat.requestPermissions(activity, permissions, REQUEST_PERMISSIONS);
            emitStatus("Allow Bluetooth permissions to set up the mouse.");
            return;
        }
        startProfileSetup();
    }

    public void onPermissionResult(int[] grantResults) {
        boolean granted = grantResults != null && grantResults.length > 0;
        if (granted) {
            for (int result : grantResults) {
                if (result != PackageManager.PERMISSION_GRANTED) {
                    granted = false;
                    break;
                }
            }
        }
        if (granted) startProfileSetup();
        else emitError("Bluetooth permission was denied. Mouse pairing was not started.");
    }

    public void onActivityResult(int requestCode, int resultCode) {
        if (requestCode == REQUEST_ENABLE_BLUETOOTH) {
            if (resultCode == Activity.RESULT_OK) startProfileSetup();
            else emitError("Bluetooth was not enabled. Mouse pairing was not started.");
        } else if (requestCode == REQUEST_DISCOVERABLE) {
            discoverableRequested = false;
            if (resultCode > 0) {
                discoverableUntilElapsed = SystemClock.elapsedRealtime() + resultCode * 1000L;
                emitStatus(connectedHost == null
                        ? "Phone is visible for " + (resultCode / 60) + " minutes. On the TV/computer, choose Add Bluetooth device, then select “UNIS Mouse”. The app will connect when pairing finishes."
                        : "Mouse connected to " + safeName(connectedHost) + ".");
            } else {
                discoverableRequested = false;
                discoverableUntilElapsed = 0L;
                emitError("Bluetooth visibility was not approved. Open Bluetooth settings and make the phone discoverable to pair.");
            }
        }
    }

    public void move(int deltaX, int deltaY) {
        sendMouseReport(buttons, deltaX, deltaY, 0);
    }

    public boolean isConnected() {
        return connectedHost != null;
    }

    public void scroll(int delta) {
        sendMouseReport(buttons, 0, 0, delta);
    }

    public void setButton(int button, boolean pressed) {
        if (button < 0 || button > 2) {
            emitError("Unsupported mouse button.");
            return;
        }
        int mask = buttonMask(button);
        buttons = pressed ? buttons | mask : buttons & ~mask;
        sendMouseReport(buttons, 0, 0, 0);
    }

    static int buttonMask(int buttonIndex) {
        switch (buttonIndex) {
            case 0: return 0x01; // left
            case 1: return 0x04; // middle
            case 2: return 0x02; // right
            default: return 0;
        }
    }

    public void sendConsumerControl(int usage) {
        if (!isSupportedConsumerControl(usage)) {
            emitError("Unsupported remote control action.");
            return;
        }
        if (!sendConsumerControlReport(usage)) return;
        sendConsumerControlReport(0);
    }

    public void sendKeyboardKey(int usage) {
        if (!isSupportedKeyboardUsage(usage)) {
            emitError("Unsupported keyboard key.");
            return;
        }
        if (!sendKeyboardReport(usage)) return;
        sendKeyboardReport(0);
    }

    public void connectBondedHost(String address) {
        if (!hasRequiredPermissions()) {
            startPairing();
            return;
        }
        if (hidDevice == null || !appRegistered) {
            emitError("Start pairing as UNIS Mouse first.");
            return;
        }
        if (address == null || !address.matches("(?i)([0-9a-f]{2}:){5}[0-9a-f]{2}")) {
            emitError("The selected Bluetooth host address is invalid.");
            return;
        }
        try {
            BluetoothManager manager = (BluetoothManager) activity.getSystemService(Context.BLUETOOTH_SERVICE);
            BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
            BluetoothDevice device = adapter == null ? null : adapter.getRemoteDevice(address);
            if (device == null || device.getBondState() != BluetoothDevice.BOND_BONDED) {
                emitError("Pair “UNIS Mouse” from the TV/computer first, then connect the bonded host here.");
                return;
            }
            if (!hidDevice.connect(device)) {
                Log.w(TAG, "Android rejected HID connection request for " + safeName(device));
                emitError("Android could not connect to that host as a Bluetooth mouse. Confirm that it supports Bluetooth HID mouse devices.");
                return;
            }
            Log.i(TAG, "HID connection request accepted for " + safeName(device));
            emitStatus("Connecting to " + safeName(device) + " as a Bluetooth mouse…");
        } catch (SecurityException error) {
            emitError("Bluetooth connect permission is required to connect the paired host.");
        } catch (IllegalArgumentException error) {
            Log.w(TAG, "Android rejected the bonded HID host address", error);
            emitError("Android rejected that paired host. Refresh the paired-device list and try again.");
        }
    }

    public void refreshBondedHosts() {
        if (!hasRequiredPermissions()) {
            startPairing();
            return;
        }
        if (hidDevice == null || !appRegistered) {
            emitError("Tap Pair as Bluetooth Mouse before refreshing paired hosts.");
            return;
        }
        syncConnectedHosts();
    }

    public void close() {
        BluetoothHidDevice previous = hidDevice;
        hidDevice = null;
        connectedHost = null;
        appRegistered = false;
        unregisterBondReceiver();
        if (previous != null) {
            try {
                previous.unregisterApp();
            } catch (SecurityException error) {
                Log.w(TAG, "Bluetooth permission was revoked while unregistering HID app", error);
            }
            BluetoothManager manager = (BluetoothManager) activity.getSystemService(Context.BLUETOOTH_SERVICE);
            BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
            if (adapter != null) {
                try {
                    adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, previous);
                } catch (Exception error) {
                    Log.w(TAG, "Unable to close HID profile proxy", error);
                }
            }
        }
    }

    private void startProfileSetup() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            emitError("Bluetooth mouse mode requires Android 9 or newer on this phone.");
            return;
        }
        BluetoothManager manager = (BluetoothManager) activity.getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
        if (adapter == null) {
            emitError("Bluetooth is unavailable on this device.");
            return;
        }
        try {
            if (!adapter.isEnabled()) {
                emitStatus("Bluetooth is off. Approve Android's prompt to turn it on.");
                activity.startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE),
                        REQUEST_ENABLE_BLUETOOTH);
                return;
            }
            if (hidDevice != null) {
                registerMouseApp();
                return;
            }
            emitStatus("Preparing Bluetooth mouse mode…");
            boolean requested = adapter.getProfileProxy(activity, new BluetoothProfile.ServiceListener() {
                @Override
                public void onServiceConnected(int profile, BluetoothProfile proxy) {
                    if (profile != BluetoothProfile.HID_DEVICE || !(proxy instanceof BluetoothHidDevice)) {
                        emitError("This Android device does not expose the Bluetooth mouse profile.");
                        return;
                    }
                    hidDevice = (BluetoothHidDevice) proxy;
                    registerMouseApp();
                }

                @Override
                public void onServiceDisconnected(int profile) {
                    if (profile == BluetoothProfile.HID_DEVICE) {
                        hidDevice = null;
                        connectedHost = null;
                        emitError("Android disconnected the Bluetooth mouse profile.");
                    }
                }
            }, BluetoothProfile.HID_DEVICE);
            if (!requested) emitError("Android could not open its Bluetooth mouse profile.");
        } catch (SecurityException error) {
            emitError("Bluetooth permission is required to start mouse mode.");
        }
    }

    private void registerMouseApp() {
        if (hidDevice == null) {
            emitError("Bluetooth mouse profile is unavailable.");
            return;
        }
        if (appRegistered) {
            syncConnectedHosts();
            requestDiscoverable();
            return;
        }
        try {
            BluetoothHidDeviceAppSdpSettings settings = new BluetoothHidDeviceAppSdpSettings(
                    "UNIS Mouse", "Bluetooth touchpad remote", "UNIS",
                    BluetoothHidDevice.SUBCLASS1_MOUSE, MOUSE_REPORT_DESCRIPTOR);
            boolean accepted = hidDevice.registerApp(settings, null, null, callbackExecutor, callback);
            if (!accepted) emitError("Android rejected Bluetooth mouse registration.");
            else emitStatus("Registering UNIS Mouse with Android…");
        } catch (SecurityException error) {
            emitError("Bluetooth permission is required to register mouse mode.");
        }
    }

    private void requestDiscoverable() {
        if (SystemClock.elapsedRealtime() < discoverableUntilElapsed) {
            emitStatus(connectedHost == null
                    ? "UNIS Mouse is visible. Select it from the TV/computer Bluetooth Add device screen."
                    : "Mouse connected to " + safeName(connectedHost) + ".");
            return;
        }
        if (discoverableRequested) return;
        registerBondReceiver();
        discoverableRequested = true;
        Intent intent = new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300);
        try {
            activity.startActivityForResult(intent, REQUEST_DISCOVERABLE);
        } catch (SecurityException error) {
            discoverableRequested = false;
            emitError("Bluetooth advertise permission is required to make the mouse discoverable.");
        }
    }

    private void registerBondReceiver() {
        if (bondReceiverRegistered) return;
        IntentFilter filter = new IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                activity.registerReceiver(bondReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                activity.registerReceiver(bondReceiver, filter);
            }
            bondReceiverRegistered = true;
        } catch (SecurityException error) {
            emitError("Bluetooth permission is required to detect when the TV/computer finishes pairing.");
        } catch (IllegalArgumentException error) {
            Log.w(TAG, "Unable to register Bluetooth bond listener", error);
            emitError("Unable to monitor Bluetooth pairing state: " + error.getMessage());
        }
    }

    private void unregisterBondReceiver() {
        if (!bondReceiverRegistered) return;
        try {
            activity.unregisterReceiver(bondReceiver);
        } catch (IllegalArgumentException error) {
            Log.w(TAG, "Bluetooth pairing listener was already unregistered", error);
        } finally {
            bondReceiverRegistered = false;
        }
    }

    private void emitBondedHosts() {
        BluetoothManager manager = (BluetoothManager) activity.getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
        JSONArray hosts = new JSONArray();
        try {
            Set<BluetoothDevice> bondedDevices = adapter == null ? null : adapter.getBondedDevices();
            if (bondedDevices != null) {
                for (BluetoothDevice device : bondedDevices) {
                    if (device == null || device.getType() == BluetoothDevice.DEVICE_TYPE_LE) continue;
                    hosts.put(json("name", safeName(device), "address", device.getAddress()));
                }
            }
            emit(json("type", "bondedHosts", "hosts", hosts));
        } catch (SecurityException error) {
            emitError("Bluetooth connect permission is required to list previously paired hosts.");
        }
    }

    private void syncConnectedHosts() {
        emitBondedHosts();
        if (hidDevice == null || !appRegistered) return;
        try {
            for (BluetoothDevice device : hidDevice.getConnectedDevices()) {
                if (device == null) continue;
                if (connectedHost == null || !connectedHost.equals(device)) {
                    connectedHost = device;
                    emit(json("type", "mouseConnected", "host", safeName(device)));
                }
            }
        } catch (SecurityException error) {
            emitError("Bluetooth connect permission is required to restore the mouse connection.");
        }
    }

    private void sendMouseReport(int buttonState, int deltaX, int deltaY, int wheel) {
        if (!appRegistered || hidDevice == null || connectedHost == null) {
            emitError("Pair UNIS Mouse with a TV/computer and wait for it to connect first.");
            return;
        }
        byte[] report = new byte[]{
                (byte) (buttonState & 0x07),
                (byte) Math.max(-127, Math.min(127, deltaX)),
                (byte) Math.max(-127, Math.min(127, deltaY)),
                (byte) Math.max(-127, Math.min(127, wheel))
        };
        try {
            if (!hidDevice.sendReport(connectedHost, REPORT_ID_MOUSE, report)) {
                emitError("The connected host did not accept the mouse report.");
            }
        } catch (SecurityException error) {
            emitError("Bluetooth permission is required to send mouse input.");
        }
    }

    private boolean sendConsumerControlReport(int usage) {
        if (!appRegistered || hidDevice == null || connectedHost == null) {
            emitError("Connect UNIS Mouse to a TV/computer before sending remote controls.");
            return false;
        }
        byte[] report = new byte[]{(byte) usage, (byte) (usage >>> 8)};
        try {
            consumerControlUsage = usage;
            if (!hidDevice.sendReport(connectedHost, REPORT_ID_CONSUMER_CONTROL, report)) {
                consumerControlUsage = 0;
                emitError("The connected host did not accept the remote control action.");
                return false;
            }
            return true;
        } catch (SecurityException error) {
            emitError("Bluetooth permission is required to send remote controls.");
            return false;
        }
    }

    private boolean sendKeyboardReport(int usage) {
        if (!appRegistered || hidDevice == null || connectedHost == null) {
            emitError("Connect UNIS Mouse to a TV/computer before sending keyboard input.");
            return false;
        }
        try {
            keyboardUsage = usage;
            if (!hidDevice.sendReport(connectedHost, REPORT_ID_KEYBOARD, keyboardReport(usage))) {
                keyboardUsage = 0;
                emitError("The connected host did not accept the keyboard key.");
                return false;
            }
            return true;
        } catch (SecurityException error) {
            emitError("Bluetooth permission is required to send keyboard input.");
            return false;
        }
    }

    private static byte[] keyboardReport(int usage) {
        return new byte[]{0, 0, (byte) usage, 0, 0, 0, 0, 0};
    }

    static boolean isSupportedKeyboardUsage(int usage) {
        return (usage >= 0x1e && usage <= 0x27)
                || usage == 0x28 || usage == 0x29 || usage == 0x2a
                || (usage >= 0x4f && usage <= 0x52);
    }

    private static boolean isSupportedConsumerControl(int usage) {
        return usage == 0x0030 || usage == 0x00CD || usage == 0x00E2
                || usage == 0x00E9 || usage == 0x00EA
                || usage == 0x0040 || usage == 0x0061 || usage == 0x006F || usage == 0x0070
                || usage == 0x009C || usage == 0x009D || usage == 0x0156 || usage == 0x0157
                || usage == 0x00B3 || usage == 0x00B4
                || (usage >= 0x01D1 && usage <= 0x01DA)
                || usage == 0x0183
                || usage == 0x0223 || usage == 0x0224 || usage == 0x0225;
    }

    private boolean hasRequiredPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return ActivityCompat.checkSelfPermission(activity, Manifest.permission.BLUETOOTH_CONNECT)
                    == PackageManager.PERMISSION_GRANTED
                    && ActivityCompat.checkSelfPermission(activity, Manifest.permission.BLUETOOTH_ADVERTISE)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    private void emitStatus(String message) {
        emit(json("type", "mouseStatus", "message", message));
    }

    private void emitError(String message) {
        emit(json("type", "mouseError", "message", message));
    }

    private void emit(JSONObject event) {
        if (listener != null) listener.onEvent(event);
    }

    private static String safeName(BluetoothDevice device) {
        if (device == null) return "host";
        try {
            String name = device.getName();
            return name == null || name.trim().isEmpty() ? "paired host" : name;
        } catch (SecurityException error) {
            return "paired host";
        }
    }

    private static JSONObject json(Object... keyValues) {
        JSONObject result = new JSONObject();
        try {
            for (int index = 0; index + 1 < keyValues.length; index += 2) {
                result.put(String.valueOf(keyValues[index]), keyValues[index + 1]);
            }
        } catch (JSONException error) {
            throw new IllegalStateException("Could not construct HID mouse event.", error);
        }
        return result;
    }
}
