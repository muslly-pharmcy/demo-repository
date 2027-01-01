package com.musaly.secretary;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import java.time.Instant;

public final class ReminderReceiver extends BroadcastReceiver {
    private static final String CHANNEL = "daily";
    private static final String FIRE = "com.musaly.secretary.DAILY";
    private static final int FLAGS = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;

    static boolean exact(Context context) {
        return Build.VERSION.SDK_INT < 31
                || context.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }

    // Preserve previously scheduled reminders on upgrade; the new app-local
    // pause is independent of the system notification permission.
    static boolean requested(Context context) {
        return context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
                .getBoolean("requested", true);
    }

    static void setRequested(Context context, boolean requested) {
        context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
                .edit().putBoolean("requested", requested).apply();
    }

    static boolean enabled(Context context) {
        if (!requested(context)) return false;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        NotificationChannel channel = manager.getNotificationChannel(CHANNEL);
        return manager.areNotificationsEnabled()
                && channel != null && channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    static void refresh(Context context) {
        context.getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, "تذكيرات المهام", NotificationManager.IMPORTANCE_DEFAULT));
        Instant now = Instant.now();
        for (int id = 0; id < AdenSchedule.TIMES.size(); id++) schedule(context, id, now);
    }

    private static void schedule(Context context, int id, Instant now) {
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        long at = AdenSchedule.next(now, AdenSchedule.TIMES.get(id)).toEpochMilli();
        Intent intent = new Intent(context, ReminderReceiver.class).setAction(FIRE)
                .putExtra("id", id).putExtra("at", at);
        PendingIntent pending = PendingIntent.getBroadcast(context, id, intent, FLAGS);
        if (!enabled(context)) {
            alarms.cancel(pending);
            return;
        }
        if (exact(context)) {
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending);
                return;
            } catch (SecurityException revoked) {
                // Exact access may have changed since the check.
            }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending);
    }

    @Override public void onReceive(Context context, Intent intent) {
        if (!FIRE.equals(intent.getAction())) {
            refresh(context);
            return;
        }
        int id = intent.getIntExtra("id", -1);
        if (id < 0 || id >= AdenSchedule.TIMES.size()) return;
        Instant now = Instant.now();
        Instant scheduled = Instant.ofEpochMilli(intent.getLongExtra("at", 0));
        schedule(context, id, now);
        SharedPreferences sent = context.getSharedPreferences("reminders", Context.MODE_PRIVATE);
        String key = "sent_" + id;
        if (!enabled(context) || !AdenSchedule.due(id, scheduled, now, sent.getLong(key, 0))) return;
        PendingIntent open = PendingIntent.getActivity(context, 200+id,
                new Intent(context, MainActivity.class).putExtra("reviewSlot",id)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP), FLAGS);
        SharedPreferences local = context.getSharedPreferences(Agenda.STORE,Context.MODE_PRIVATE);
        String summary = Agenda.digest(Agenda.read(local.getString(Agenda.KEY,null),
                ""),id,now);
        if(id==2)summary+=" • راجع اقتراح الغد";
        Notification notification = new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.reminder)
                .setContentTitle("سكرتير المصلي • " + AdenSchedule.TIMES.get(id))
                .setContentText(summary).setStyle(new Notification.BigTextStyle().bigText(summary))
                .setOnlyAlertOnce(true)
                .setContentIntent(open).setAutoCancel(true)
                .setVisibility(Notification.VISIBILITY_SECRET).build();
        try {
            context.getSystemService(NotificationManager.class).notify(100 + id, notification);
            sent.edit().putLong(key, scheduled.toEpochMilli()).apply();
        } catch (SecurityException revoked) {
            // The user disabled notifications during delivery.
        }
    }
}

