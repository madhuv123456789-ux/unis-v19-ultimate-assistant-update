package com.unis.assistant;

final class ReminderTimePolicy {
    private ReminderTimePolicy() {
    }

    static boolean isValid(int hour, int minute, boolean usesMeridiem) {
        return minute >= 0 && minute <= 59 &&
                (usesMeridiem ? hour >= 1 && hour <= 12 : hour >= 0 && hour <= 23);
    }
}
