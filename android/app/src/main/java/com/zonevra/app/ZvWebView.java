package com.zonevra.app;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import androidx.annotation.NonNull;
import com.getcapacitor.CapacitorWebView;

/**
 * El navegador interno de la app. Cuando la app pasa al fondo, Android le avisa que su ventana ya no se ve
 * y el WebView pausa el audio (luego volvía a sonar, con un corte feo). Mientras haya una canción en curso,
 * ese aviso no le llega: para la página la app sigue visible y la música no se corta nunca.
 * Sin canción, el aviso pasa normal y la página duerme para ahorrar batería.
 */
public class ZvWebView extends CapacitorWebView {

    public ZvWebView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        if (visibility != View.VISIBLE && PlaybackService.active()) {
            super.onWindowVisibilityChanged(View.VISIBLE);
            return;
        }
        super.onWindowVisibilityChanged(visibility);
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        if (visibility != View.VISIBLE && PlaybackService.active()) {
            super.onVisibilityChanged(changedView, View.VISIBLE);
            return;
        }
        super.onVisibilityChanged(changedView, visibility);
    }
}
