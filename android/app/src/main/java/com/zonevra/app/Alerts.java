package com.zonevra.app;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

/**
 * Avisos de Zonevra (mensajes, invitaciones, lanzamientos). Con la app cerrada, AlertsJob pregunta cada 15 minutos
 * si hay algo nuevo; con la app sonando de fondo, la web los manda al momento.
 */
final class Alerts {

    static final String CHANNEL = "zonevra_alerts";
    static final int NOTIF_ID = 4201;
    static final int JOB_ID = 4202;
    private static final long EVERY = 15 * 60 * 1000L;

    private Alerts() {}

    private static SharedPreferences prefs(Context ctx) { return ctx.getSharedPreferences("zv_alerts", Context.MODE_PRIVATE); }

    static String token(Context ctx) { return prefs(ctx).getString("token", ""); }

    /** Guarda el código de este teléfono y programa la revisión. Vacío = dejar de revisar */
    static void setToken(Context ctx, String token) {
        boolean ok = token != null && token.matches("[0-9a-f]{64}");
        prefs(ctx).edit().putString("token", ok ? token : "").apply();
        JobScheduler js = ctx.getSystemService(JobScheduler.class);
        if (js == null) return;
        if (ok) schedule(ctx); else js.cancel(JOB_ID);
    }

    static void schedule(Context ctx) {
        JobScheduler js = ctx.getSystemService(JobScheduler.class);
        if (js == null || token(ctx).isEmpty() || js.getPendingJob(JOB_ID) != null) return;
        js.schedule(new JobInfo.Builder(JOB_ID, new ComponentName(ctx, AlertsJob.class))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPeriodic(EVERY)
            .setPersisted(true)
            .build());
    }

    static boolean allowed(Context ctx) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false;
        return NotificationManagerCompat.from(ctx).areNotificationsEnabled();
    }

    static void show(Context ctx, String title, String body, String url, String tag) {
        if (title == null || title.isEmpty() || !allowed(ctx)) return;
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL, ctx.getString(R.string.channel_alerts), NotificationManager.IMPORTANCE_DEFAULT);
        ch.setDescription(ctx.getString(R.string.channel_alerts_desc));
        nm.createNotificationChannel(ch);
        // Solo páginas de Zonevra
        String path = url != null && url.startsWith("/") && !url.startsWith("//") ? url : "/";
        String id = tag == null || tag.isEmpty() ? "zonevra" : tag;
        Intent open = new Intent(Intent.ACTION_VIEW, Uri.parse(MainActivity.SITE + path), ctx, MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent tap = PendingIntent.getActivity(ctx, id.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        try {
            // Misma etiqueta = mismo aviso: si la app ya lo mostró, no suena dos veces
            nm.notify(id, NOTIF_ID, new NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_zonevra)
                .setContentTitle(title)
                .setContentText(body == null ? "" : body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body == null ? "" : body))
                .setColor(0xFF4E5BFF)
                .setAutoCancel(true)
                .setOnlyAlertOnce(id.startsWith("n"))
                .setContentIntent(tap)
                .build());
        } catch (SecurityException ignored) {
            // Quitaron el permiso justo ahora
        }
    }
}
