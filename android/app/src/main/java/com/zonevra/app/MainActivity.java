package com.zonevra.app;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.webkit.WebView;
import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.core.splashscreen.SplashScreen;
import com.getcapacitor.WebViewListener;
import com.getcapacitor.BridgeActivity;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Zonevra para Android: abre zonevra.com (siempre la versión más nueva) y le suma lo del teléfono.
 * - Atrás: vuelve a la página anterior; en la primera, manda la app al fondo sin cortar la música.
 * - Enlaces de zonevra.com: se abren aquí en vez del navegador.
 * - Compartir: un enlace de YouTube, Spotify, etc. compartido a Zonevra se busca directamente.
 * - Música de fondo: al salir de la app, la página sigue "visible" para que el audio no se pause.
 */
public class MainActivity extends BridgeActivity {

    static final String SITE = "https://www.zonevra.com";
    private static final Pattern URL_IN_TEXT = Pattern.compile("https?://\\S+");

    private volatile boolean pageReady = false;
    private long startedAt;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Pantalla de inicio con el logo hasta que Zonevra termina de cargar (máximo 4 s)
        SplashScreen splash = SplashScreen.installSplashScreen(this);
        startedAt = System.currentTimeMillis();
        splash.setKeepOnScreenCondition(() -> !pageReady && System.currentTimeMillis() - startedAt < 4000);
        registerPlugin(ZonevraMediaPlugin.class);
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        if (getBridge() != null) {
            getBridge().addWebViewListener(new WebViewListener() {
                @Override
                public void onPageLoaded(WebView webView) { pageReady = true; }
            });
        }

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                WebView wv = getBridge() != null ? getBridge().getWebView() : null;
                if (wv != null && wv.canGoBack()) wv.goBack();
                else moveTaskToBack(true); // como Spotify: la app queda sonando de fondo
            }
        });
    }

    /*
     * Al salir de la app, Android le dice a la página que ya no se ve y el navegador interno (WebView) pausa el audio.
     * Mientras haya una canción en curso, se le dice que sigue visible y que siga corriendo: así suena de fondo
     * como en Spotify, con los controles en la notificación. Sin canción, se deja dormir para ahorrar batería.
     * (Android avisa que la ventana se ocultó un poco después de onStop: por eso se repite a los 300 ms y a 1 s.)
     */
    @Override
    public void onPause() {
        super.onPause();
        keepPlaying();
    }

    @Override
    public void onStop() {
        super.onStop();
        keepPlaying();
        WebView wv = getBridge() != null ? getBridge().getWebView() : null;
        if (wv != null) {
            wv.postDelayed(this::keepPlaying, 300);
            wv.postDelayed(this::keepPlaying, 1000);
        }
    }

    private void keepPlaying() {
        if (!PlaybackService.active()) return;
        WebView wv = getBridge() != null ? getBridge().getWebView() : null;
        if (wv == null) return;
        wv.onResume();
        wv.resumeTimers();
        wv.dispatchWindowVisibilityChanged(View.VISIBLE);
    }

    // Capacitor la llama también al abrir la app (con el intent de inicio)
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        openFrom(intent);
    }

    /** Si la app se abrió desde un enlace o algo compartido, va directo a esa página (una sola vez por intent) */
    private void openFrom(Intent intent) {
        if (intent == null || intent.getBooleanExtra("zv_done", false)) return;
        String target = targetOf(intent);
        if (target == null || getBridge() == null || getBridge().getWebView() == null) return;
        intent.putExtra("zv_done", true);
        // Con Zonevra ya abierta se cambia de página por dentro: la música sigue
        if (pageReady && ZonevraMediaPlugin.open(target.substring(SITE.length()))) return;
        final WebView wv = getBridge().getWebView();
        // Al abrir la app se espera un momento a que arranque la página de inicio para no pisarla
        wv.postDelayed(() -> wv.loadUrl(target), pageReady ? 0 : 700);
    }

    private String targetOf(Intent intent) {
        if (intent == null) return null;
        String action = intent.getAction();
        if (Intent.ACTION_VIEW.equals(action)) {
            Uri u = intent.getData();
            if (u != null && "https".equals(u.getScheme()) && u.getHost() != null && u.getHost().matches("(www\\.)?zonevra\\.com")) {
                return SITE + (u.getEncodedPath() == null ? "/" : u.getEncodedPath()) + (u.getEncodedQuery() == null ? "" : "?" + u.getEncodedQuery());
            }
        }
        if (Intent.ACTION_SEND.equals(action) && "text/plain".equals(intent.getType())) {
            String text = intent.getStringExtra(Intent.EXTRA_TEXT);
            if (text == null || text.trim().isEmpty()) return null;
            Matcher m = URL_IN_TEXT.matcher(text);
            String q = m.find() ? m.group() : text.trim();
            if (q.length() > 500) q = q.substring(0, 500);
            // La búsqueda de Zonevra ya entiende enlaces de YouTube, Spotify, Apple Music, SoundCloud y Bandcamp
            return SITE + "/buscar?q=" + Uri.encode(q);
        }
        return null;
    }
}
