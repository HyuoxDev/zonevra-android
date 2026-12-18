package com.zonevra.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;
import androidx.media.app.NotificationCompat.MediaStyle;
import androidx.media.session.MediaButtonReceiver;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Servicio de reproducción: mientras suena música, Android lo trata como un reproductor (no cierra la app) y
 * muestra la notificación con portada y controles. También publica la sesión de medios, que es lo que usan la
 * pantalla bloqueada, los audífonos Bluetooth, Android Auto y los relojes.
 */
public class PlaybackService extends Service {

    static final String CHANNEL = "zonevra_playback";
    static final int NOTIF_ID = 4101;
    static final String ACTION_UPDATE = "com.zonevra.app.UPDATE";
    static final String ACTION_STOP = "com.zonevra.app.STOP";

    /** Lo que está sonando (lo manda la web) */
    static final class Info {
        final String title, artist, album, cover;
        final boolean playing;
        final double position, duration;
        final long at = System.currentTimeMillis();

        Info(String title, String artist, String album, String cover, boolean playing, double position, double duration) {
            this.title = title;
            this.artist = artist == null ? "" : artist;
            this.album = album == null ? "" : album;
            this.cover = cover;
            this.playing = playing;
            this.position = Math.max(0, position);
            this.duration = Math.max(0, duration);
        }
    }

    private static volatile Info current;
    private MediaSessionCompat session;
    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private String artUrl;
    private Bitmap art;
    private boolean foreground = false;

    /** Si hay una canción en curso (sonando o en pausa, con su notificación) */
    static boolean active() { return current != null; }

    static void update(Context ctx, Info info) {
        current = info;
        Intent i = new Intent(ctx, PlaybackService.class).setAction(ACTION_UPDATE);
        try {
            if (info.playing) ContextCompat.startForegroundService(ctx, i);
            else ctx.startService(i);
        } catch (Exception e) {
            // Android no deja arrancar el servicio desde segundo plano en algunos casos: se intenta en el próximo cambio
        }
    }

    static void clear(Context ctx) {
        current = null;
        try { ctx.startService(new Intent(ctx, PlaybackService.class).setAction(ACTION_STOP)); } catch (Exception ignored) {}
    }

    @Override
    public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, getString(R.string.channel_playback), NotificationManager.IMPORTANCE_LOW);
            ch.setDescription(getString(R.string.channel_playback_desc));
            ch.setShowBadge(false);
            getSystemService(NotificationManager.class).createNotificationChannel(ch);
        }
        session = new MediaSessionCompat(this, "Zonevra");
        session.setCallback(new MediaSessionCompat.Callback() {
            @Override public void onPlay() { ZonevraMediaPlugin.emit("play", 0); }
            @Override public void onPause() { ZonevraMediaPlugin.emit("pause", 0); }
            @Override public void onSkipToNext() { ZonevraMediaPlugin.emit("next", 0); }
            @Override public void onSkipToPrevious() { ZonevraMediaPlugin.emit("prev", 0); }
            @Override public void onSeekTo(long pos) { ZonevraMediaPlugin.emit("seek", pos / 1000.0); }
            @Override public void onStop() { ZonevraMediaPlugin.emit("pause", 0); }
        });
        Intent open = new Intent(this, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        session.setSessionActivity(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        session.setActive(true);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // Botones de los audífonos y de la notificación
        MediaButtonReceiver.handleIntent(session, intent);
        String action = intent != null ? intent.getAction() : null;
        Info info = current;
        if (ACTION_STOP.equals(action) || info == null) {
            if (ACTION_STOP.equals(action)) current = null;
            stopEverything();
            return START_NOT_STICKY;
        }
        // Si nos despertó un botón (audífonos o notificación), Android exige mostrar la notificación de inmediato
        render(info, Intent.ACTION_MEDIA_BUTTON.equals(action));
        return START_NOT_STICKY;
    }

    private void render(Info info) { render(info, false); }

    private void render(Info info, boolean mustStartForeground) {
        long actions = PlaybackStateCompat.ACTION_PLAY | PlaybackStateCompat.ACTION_PAUSE | PlaybackStateCompat.ACTION_PLAY_PAUSE |
            PlaybackStateCompat.ACTION_SKIP_TO_NEXT | PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS | PlaybackStateCompat.ACTION_SEEK_TO |
            PlaybackStateCompat.ACTION_STOP;
        session.setPlaybackState(new PlaybackStateCompat.Builder()
            .setActions(actions)
            .setState(info.playing ? PlaybackStateCompat.STATE_PLAYING : PlaybackStateCompat.STATE_PAUSED, (long) (info.position * 1000), info.playing ? 1f : 0f, android.os.SystemClock.elapsedRealtime())
            .build());
        MediaMetadataCompat.Builder meta = new MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, info.title)
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, info.artist)
            .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, info.album);
        if (info.duration > 0) meta.putLong(MediaMetadataCompat.METADATA_KEY_DURATION, (long) (info.duration * 1000));
        if (art != null && info.cover != null && info.cover.equals(artUrl)) meta.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, art);
        session.setMetadata(meta.build());

        Notification n = build(info);
        if (info.playing || mustStartForeground) {
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    ServiceCompat.startForeground(this, NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
                } else {
                    startForeground(NOTIF_ID, n);
                }
                foreground = true;
            } catch (Exception e) {
                // Android no lo permitió en este momento: al menos se muestra la notificación
                NotificationManager nm = getSystemService(NotificationManager.class);
                if (nm != null) nm.notify(NOTIF_ID, n);
            }
        }
        if (!info.playing) {
            // En pausa la notificación se queda (para volver a darle play), pero Android ya puede cerrar la app si quiere
            if (foreground) {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH);
                foreground = false;
            }
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.notify(NOTIF_ID, n);
        }
        loadArt(info);
    }

    private Notification build(Info info) {
        Intent open = new Intent(this, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        PendingIntent content = PendingIntent.getActivity(this, 1, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_zonevra)
            .setContentTitle(info.title)
            .setContentText(info.artist)
            .setSubText(info.album.isEmpty() ? null : info.album)
            .setContentIntent(content)
            // Si la persona desliza la notificación (en pausa), se quita del todo
            .setDeleteIntent(PendingIntent.getService(this, 2, new Intent(this, PlaybackService.class).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setOngoing(info.playing)
            .setColor(0xFF7C5CFF)
            .addAction(R.drawable.ic_prev, getString(R.string.action_prev), MediaButtonReceiver.buildMediaButtonPendingIntent(this, PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS))
            .addAction(info.playing ? R.drawable.ic_pause : R.drawable.ic_play, getString(info.playing ? R.string.action_pause : R.string.action_play),
                MediaButtonReceiver.buildMediaButtonPendingIntent(this, PlaybackStateCompat.ACTION_PLAY_PAUSE))
            .addAction(R.drawable.ic_next, getString(R.string.action_next), MediaButtonReceiver.buildMediaButtonPendingIntent(this, PlaybackStateCompat.ACTION_SKIP_TO_NEXT))
            .setStyle(new MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0, 1, 2));
        if (art != null && info.cover != null && info.cover.equals(artUrl)) b.setLargeIcon(art);
        return b.build();
    }

    /** Descarga la portada (una vez por canción) y vuelve a pintar la notificación con ella */
    private void loadArt(Info info) {
        final String url = info.cover;
        if (url == null || url.isEmpty() || url.equals(artUrl) || !url.startsWith("https://")) return;
        artUrl = url;
        art = null;
        loader.execute(() -> {
            Bitmap bmp = null;
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(8000);
                try (InputStream in = c.getInputStream()) {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inPreferredConfig = Bitmap.Config.RGB_565;
                    bmp = BitmapFactory.decodeStream(in, null, o);
                }
                if (bmp != null && (bmp.getWidth() > 512 || bmp.getHeight() > 512)) {
                    float k = 512f / Math.max(bmp.getWidth(), bmp.getHeight());
                    bmp = Bitmap.createScaledBitmap(bmp, Math.round(bmp.getWidth() * k), Math.round(bmp.getHeight() * k), true);
                }
            } catch (Exception ignored) {}
            final Bitmap done = bmp;
            main.post(() -> {
                if (!url.equals(artUrl) || done == null) return;
                art = done;
                Info now = current;
                if (now != null && url.equals(now.cover)) render(now);
            });
        });
    }

    private void stopEverything() {
        if (foreground) ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
        foreground = false;
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) nm.cancel(NOTIF_ID);
        stopSelf();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // La persona cerró Zonevra desde las apps recientes: la música se detiene con ella
        current = null;
        stopEverything();
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        if (session != null) { session.setActive(false); session.release(); }
        loader.shutdownNow();
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) { return null; }
}
