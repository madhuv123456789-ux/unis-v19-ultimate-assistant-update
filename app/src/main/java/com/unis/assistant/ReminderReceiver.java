package com.unis.assistant;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.net.Uri;
import androidx.core.app.NotificationCompat;

public class ReminderReceiver extends BroadcastReceiver {
    public static final String CHANNEL_ID = "unis_reminders_v2";
    public static final String ALARM_CHANNEL_ID = "unis_alarms_v2";
    @Override public void onReceive(Context context, Intent intent) {
        int reminderId=intent.getIntExtra("reminder_id",-1);
        String text = intent.getStringExtra("text");
        if (text == null || text.trim().isEmpty()) text = "UNIS reminder";
        // Restore any sleep-mode settings if the scheduled until time has passed.
        try{ MainActivity.restoreSleepSettingsIfDue(context); }catch(Exception ignored){}
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        boolean alarm = "Alarm".equalsIgnoreCase(text);
        String channelId = alarm ? ALARM_CHANNEL_ID : CHANNEL_ID;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(channelId, alarm ? "UNIS alarms" : "UNIS reminders", NotificationManager.IMPORTANCE_HIGH);
            if (alarm) {
                Uri sound = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM);
                if (sound != null) {
                    android.media.AudioAttributes attrs = new android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build();
                    channel.setSound(sound, attrs);
                }
            }
            nm.createNotificationChannel(channel);
        }
        Intent open = new Intent(context, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String isAlarm = alarm ? "UNIS Alarm" : "UNIS Reminder";
        Uri sound = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM);
        NotificationCompat.Builder b = new NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(isAlarm)
            .setContentText(text)
            .setAutoCancel(true)
            .setCategory(alarm ? NotificationCompat.CATEGORY_ALARM : NotificationCompat.CATEGORY_REMINDER)
            .setPriority(alarm ? NotificationCompat.PRIORITY_MAX : NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pi);
        nm.notify(reminderId>=0?reminderId:(int)(System.currentTimeMillis() & 0x7fffffff), b.build());
        if(reminderId>=0) MainActivity.removePersistedReminder(context,reminderId);
    }
}
