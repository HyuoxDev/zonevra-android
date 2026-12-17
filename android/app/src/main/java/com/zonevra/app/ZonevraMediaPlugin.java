package com.zonevra.app;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/**
 * Puente entre la web de Zonevra y Android (window.Capacitor.Plugins.ZonevraMedia).
 * La web cuenta qué suena (setNowPlaying) y esta parte muestra la notificación con controles, los controles de la
 * pantalla bloqueada y de los audífonos, y mantiene la app viva mientras suena. Los botones llegan a la web
 * como el evento "command".
 */
@CapacitorPlugin(name = "ZonevraMedia")
public class ZonevraMediaPlugin extends Plugin {

    private static ZonevraMediaPlugin instance;
    private boolean askedNotifications = false;

    @Override
    public void load() {
        instance = this;
    }

    /** Lo llama el servicio cuando se toca un botón (notificación, pantalla bloqueada, audífonos, reloj) */
    static void emit(String action, double position) {
        ZonevraMediaPlugin p = instance;
        if (p == null) return;
        JSObject data = new JSObject();
        data.put("action", action);
        data.put("position", position);
        p.notifyListeners("command", data, true);
    }

    @PluginMethod
    public void setNowPlaying(PluginCall call) {
        String title = call.getString("title", "");
        if (title == null || title.isEmpty()) {
            PlaybackService.clear(getContext());
            call.resolve();
            return;
        }
        boolean playing = Boolean.TRUE.equals(call.getBoolean("playing", false));
        PlaybackService.Info info = new PlaybackService.Info(
            title,
            call.getString("artist", ""),
            call.getString("album", ""),
            call.getString("cover", null),
            playing,
            call.getDouble("position", 0.0),
            call.getDouble("duration", 0.0)
        );
        // Android 13 o más: hay que pedir permiso para mostrar la notificación (una sola vez)
        if (playing && Build.VERSION.SDK_INT >= 33 && !askedNotifications && getActivity() != null &&
            ContextCompat.checkSelfPermission(getContext(), Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            askedNotifications = true;
            ActivityCompat.requestPermissions(getActivity(), new String[] { Manifest.permission.POST_NOTIFICATIONS }, 7041);
        }
        PlaybackService.update(getContext(), info);
        call.resolve();
    }

    @PluginMethod
    public void clear(PluginCall call) {
        PlaybackService.clear(getContext());
        call.resolve();
    }

    @PluginMethod
    public void getInfo(PluginCall call) {
        JSObject r = new JSObject();
        r.put("version", BuildConfig.VERSION_NAME);
        r.put("build", BuildConfig.VERSION_CODE);
        r.put("android", Build.VERSION.RELEASE);
        r.put("sdk", Build.VERSION.SDK_INT);
        call.resolve(r);
    }

    @Override
    protected void handleOnDestroy() {
        if (instance == this) instance = null;
        PlaybackService.clear(getContext());
        super.handleOnDestroy();
    }
}
