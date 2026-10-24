package com.unis.assistant;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ReminderTimePolicyTest {
    @Test
    public void acceptsValid24HourAndMeridiemTimes() {
        assertTrue(ReminderTimePolicy.isValid(0, 0, false));
        assertTrue(ReminderTimePolicy.isValid(23, 59, false));
        assertTrue(ReminderTimePolicy.isValid(12, 30, true));
        assertTrue(ReminderTimePolicy.isValid(1, 0, true));
    }

    @Test
    public void rejectsOutOfRangeHoursAndMinutes() {
        assertFalse(ReminderTimePolicy.isValid(24, 0, false));
        assertFalse(ReminderTimePolicy.isValid(-1, 0, false));
        assertFalse(ReminderTimePolicy.isValid(0, 30, true));
        assertFalse(ReminderTimePolicy.isValid(13, 30, true));
        assertFalse(ReminderTimePolicy.isValid(7, 60, false));
        assertFalse(ReminderTimePolicy.isValid(7, 60, true));
    }
}
