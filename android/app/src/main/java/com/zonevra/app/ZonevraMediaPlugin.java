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
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;

/**
 * Puente entre la web de Zonevra y Android (window.Capacitor.Plugins.ZonevraMedia).
 * La web cuenta qué suena (setNowPlaying) y esta parte muestra la notificación con controles, los controles de la
 * pantalla bloqueada y de los audífonos, y mantiene la app viva mientras suena. Los botones llegan a la web
 * como el evento "command".
 */
@CapacitorPlugin(
    name = "ZonevraMedia",
    permissions = @Permission(alias = "alerts", strings = { Manifest.permission.POST_NOTIFICATIONS })
)
public class ZonevraMediaPlugin extends Plugin {

    private static ZonevraMediaPlugin instance;
    private boolean askedNotifications = false;

    @Override
    public void load() {
        instance = this;
        Alerts.schedule(getContext());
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

    /** Lleva la web a una página sin recargarla (así la música no se corta). false = la web todavía no está lista */
    static boolean open(String path) {
        ZonevraMediaPlugin p = instance;
        if (p == null || !p.hasListeners("open")) return false;
        JSObject data = new JSObject();
        data.put("url", path);
        p.notifyListeners("open", data);
        return true;
    }

    /** Activa los avisos con el código que da Zonevra para este teléfono. Vacío = apagarlos */
    @PluginMethod
    public void setAlerts(PluginCall call) {
        String token = call.getString("token", "");
        if (token == null || token.isEmpty()) {
            Alerts.setToken(getContext(), "");
            answer(call, false);
            return;
        }
        if (Build.VERSION.SDK_INT >= 33 && !Alerts.allowed(getContext())) requestPermissionForAlias("alerts", call, "alertsPermission");
        else finishAlerts(call);
    }

    @PermissionCallback
    private void alertsPermission(PluginCall call) {
        finishAlerts(call);
    }

    private void finishAlerts(PluginCall call) {
        boolean ok = Alerts.allowed(getContext());
        if (ok) Alerts.setToken(getContext(), call.getString("token", ""));
        answer(call, ok);
    }

    private static void answer(PluginCall call, boolean granted) {
        JSObject r = new JSObject();
        r.put("granted", granted);
        call.resolve(r);
    }

    /** Un aviso que la web recibió mientras suena de fondo */
    @PluginMethod
    public void notify(PluginCall call) {
        Alerts.show(getContext(), call.getString("title", ""), call.getString("body", ""), call.getString("url", "/"), call.getString("tag", ""));
        call.resolve();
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
