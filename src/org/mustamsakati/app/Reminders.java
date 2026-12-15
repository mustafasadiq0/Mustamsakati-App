package org.mustamsakati.app;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import org.mustamsakati.app.core.Core;

import java.util.Calendar;
import java.util.List;

/** Daily reminder check: an inexact daily alarm (no special permission), notifications, and boot rescheduling. */
public final class Reminders extends BroadcastReceiver {
    static final String CHANNEL = "expiry";
    static final String ACTION_CHECK = "org.mustamsakati.app.CHECK";
    private static final int FLAG_IMMUTABLE = 0x04000000;

    @Override
    public void onReceive(Context ctx, Intent intent) {
        // Runs for the daily alarm, boot, app update, and time/zone changes. Anything else is ignored.
        String a = intent == null ? null : intent.getAction();
        if (a == null || !(a.equals(ACTION_CHECK) || a.equals(Intent.ACTION_BOOT_COMPLETED) || a.equals("android.intent.action.MY_PACKAGE_REPLACED")
                || a.equals(Intent.ACTION_TIME_CHANGED) || a.equals(Intent.ACTION_TIMEZONE_CHANGED) || a.equals("android.intent.action.LOCKED_BOOT_COMPLETED"))) return;
        try { check(ctx); } catch (Throwable ignored) {}
        schedule(ctx);
    }

    /** Schedules the next daily check at the user's chosen time (default 10:00). */
    static void schedule(Context ctx) {
        Store s = new Store(ctx);
        int h = s.getInt(Store.K_HOUR, 10), m = s.getInt(Store.K_MIN, 0);
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, h);
        c.set(Calendar.MINUTE, m);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (c.getTimeInMillis() <= System.currentTimeMillis() + 60_000) c.add(Calendar.DAY_OF_MONTH, 1);
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent i = new Intent(ctx, Reminders.class).setAction(ACTION_CHECK);
        PendingIntent pi = PendingIntent.getBroadcast(ctx, 1, i, PendingIntent.FLAG_UPDATE_CURRENT | FLAG_IMMUTABLE);
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, c.getTimeInMillis(), pi);
    }

    static boolean canNotify(Context ctx) {
        if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) return false;
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return false;
        if (Build.VERSION.SDK_INT >= 24) {
            try { return (Boolean) NotificationManager.class.getMethod("areNotificationsEnabled").invoke(nm); } catch (Throwable ignored) {}
        }
        return true;
    }

    static void ensureChannel(Context ctx) {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            Class<?> ch = Class.forName("android.app.NotificationChannel");
            Object o = ch.getConstructor(String.class, CharSequence.class, int.class).newInstance(CHANNEL, "تذكيرات انتهاء الوثائق", 4);
            ch.getMethod("setDescription", String.class).invoke(o, "تنبيه قبل انتهاء صلاحية وثائقك وبعده");
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            NotificationManager.class.getMethod("createNotificationChannel", ch).invoke(nm, o);
        } catch (Throwable ignored) {}
    }

    @SuppressWarnings("deprecation")
    static Notification.Builder builder(Context ctx) {
        ensureChannel(ctx);
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                return (Notification.Builder) Notification.Builder.class.getConstructor(Context.class, String.class).newInstance(ctx, CHANNEL);
            } catch (Throwable ignored) {}
        }
        Notification.Builder b = new Notification.Builder(ctx);
        b.setPriority(Notification.PRIORITY_HIGH);
        b.setDefaults(Notification.DEFAULT_ALL);
        return b;
    }

    static PendingIntent openApp(Context ctx, long docId) {
        Intent i = new Intent(ctx, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (docId != 0) i.putExtra("doc", docId);
        return PendingIntent.getActivity(ctx, (int) (docId & 0x7fffffff), i, PendingIntent.FLAG_UPDATE_CURRENT | FLAG_IMMUTABLE);
    }

    static void notify(Context ctx, int id, String title, String text, long docId) {
        if (!canNotify(ctx)) return;
        Notification.Builder b = builder(ctx)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setColor(0xFF0E7C66)
                .setContentIntent(openApp(ctx, docId));
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(id, b.build());
    }

    /** Sends due reminders and records them, so each reminder fires once. Returns how many documents were due. */
    static synchronized int check(Context ctx) {
        Store s = new Store(ctx);
        List<Core.Doc> docs = s.docs();
        long today = Store.today();
        List<Core.Due> due = Core.dueAll(docs, today);
        if (due.isEmpty()) return 0;
        boolean can = canNotify(ctx);
        if (due.size() <= 3) {
            for (Core.Due u : due) {
                String title = u.left < 0 ? "⛔ وثيقة منتهية" : (u.left <= 7 ? "⏰ وثيقة تنتهي قريباً" : "📅 تذكير بانتهاء وثيقة");
                notify(ctx, (int) (u.doc.id & 0x7fffffff), title, Core.notificationText(u), u.doc.id);
            }
        } else {
            StringBuilder sb = new StringBuilder();
            for (Core.Due u : due) sb.append("• ").append(Core.notificationText(u)).append("\n");
            notify(ctx, 7, "📂 " + due.size() + " وثائق تحتاج انتباهك", sb.toString().trim(), 0);
        }
        // Only mark as sent if the user can actually see notifications; otherwise the app shows them on open.
        if (can) {
            for (Core.Due u : due) Core.markSent(u.doc, u);
            s.saveAll(docs);
        }
        return due.size();
    }
}
