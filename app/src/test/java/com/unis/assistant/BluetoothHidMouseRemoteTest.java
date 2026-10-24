package com.unis.assistant;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BluetoothHidMouseRemoteTest {
    @Test
    public void mapsMouseButtonIndicesToTheirHidReportBits() {
        assertEquals(0x01, BluetoothHidMouseRemote.buttonMask(0));
        assertEquals(0x04, BluetoothHidMouseRemote.buttonMask(1));
        assertEquals(0x02, BluetoothHidMouseRemote.buttonMask(2));
        assertEquals(0, BluetoothHidMouseRemote.buttonMask(-1));
        assertEquals(0, BluetoothHidMouseRemote.buttonMask(3));
    }

    @Test
    public void acceptsNumericKeyboardKeysAndBasicNavigationKeys() {
        for (int usage = 0x1e; usage <= 0x27; usage++) {
            assertTrue(BluetoothHidMouseRemote.isSupportedKeyboardUsage(usage));
        }
        assertTrue(BluetoothHidMouseRemote.isSupportedKeyboardUsage(0x28));
        assertTrue(BluetoothHidMouseRemote.isSupportedKeyboardUsage(0x2a));
        assertTrue(BluetoothHidMouseRemote.isSupportedKeyboardUsage(0x4f));
        assertTrue(BluetoothHidMouseRemote.isSupportedKeyboardUsage(0x52));
    }

    @Test
    public void rejectsKeyboardUsagesOutsideTheRemoteKeySet() {
        assertFalse(BluetoothHidMouseRemote.isSupportedKeyboardUsage(0));
        assertFalse(BluetoothHidMouseRemote.isSupportedKeyboardUsage(0x1d));
        assertFalse(BluetoothHidMouseRemote.isSupportedKeyboardUsage(0x53));
    }
}
