package com.unis.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.bluetooth.BluetoothDevice;

import org.junit.Test;

public class BluetoothLeRemoteTest {
    @Test
    public void normalizeDeviceName_replacesGenericLabels() {
        assertEquals("Device AA:BB:CC:DD:EE:FF",
                BluetoothLeRemote.normalizeDeviceName("Unknown device", "AA:BB:CC:DD:EE:FF"));
        assertEquals("Device 11:22:33:44:55:66",
                BluetoothLeRemote.normalizeDeviceName("Bluetooth device", "11:22:33:44:55:66"));
        assertEquals("Living Room Speaker",
                BluetoothLeRemote.normalizeDeviceName("Living Room Speaker", "88:77:66:55:44:33"));
    }

    @Test
    public void shouldIgnoreDevice_filtersLocalBluetoothAdapter() {
        assertTrue(BluetoothLeRemote.shouldIgnoreDevice("AA:BB:CC:DD:EE:FF", "AA:BB:CC:DD:EE:FF"));
        assertFalse(BluetoothLeRemote.shouldIgnoreDevice("AA:BB:CC:DD:EE:FF", "11:22:33:44:55:66"));
    }

    @Test
    public void transportNameForDeviceType_distinguishesGattFromClassic() {
        assertEquals("ble", BluetoothLeRemote.transportNameForDeviceType(BluetoothDevice.DEVICE_TYPE_LE));
        assertEquals("dual", BluetoothLeRemote.transportNameForDeviceType(BluetoothDevice.DEVICE_TYPE_DUAL));
        assertEquals("classic", BluetoothLeRemote.transportNameForDeviceType(BluetoothDevice.DEVICE_TYPE_CLASSIC));
        assertEquals("unknown", BluetoothLeRemote.transportNameForDeviceType(BluetoothDevice.DEVICE_TYPE_UNKNOWN));
    }

    @Test
    public void transportNameForDeviceType_recognizesBleAdvertisementWhenDeviceTypeIsUnknown() {
        assertEquals("ble", BluetoothLeRemote.transportNameForDeviceType(
                BluetoothDevice.DEVICE_TYPE_UNKNOWN, true));
        assertEquals("unknown", BluetoothLeRemote.transportNameForDeviceType(
                BluetoothDevice.DEVICE_TYPE_UNKNOWN, false));
        assertEquals("dual", BluetoothLeRemote.transportNameForDeviceType(
                BluetoothDevice.DEVICE_TYPE_DUAL, true));
        assertEquals("classic", BluetoothLeRemote.transportNameForDeviceType(
                BluetoothDevice.DEVICE_TYPE_CLASSIC, true));
    }
}
