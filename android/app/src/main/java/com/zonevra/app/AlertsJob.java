package com.zonevra.app;

import android.app.job.JobParameters;
import android.app.job.JobService;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;

/** Pregunta a Zonevra si hay avisos nuevos. Android la despierta cada 15 minutos o más, cuando hay internet. */
public class AlertsJob extends JobService {

    private volatile Thread work;

    @Override
    public boolean onStartJob(JobParameters params) {
        final String token = Alerts.token(this);
        if (token.isEmpty()) return false;
        Thread t = new Thread(() -> {
            try { check(token); } catch (Exception ignored) { /* sin internet o servidor ocupado: será en la próxima */ }
            jobFinished(params, false);
        }, "zonevra-avisos");
        work = t;
        t.start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        Thread t = work;
        if (t != null) t.interrupt();
        return false;
    }

    private void check(String token) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(MainActivity.SITE + "/api/push/poll").openConnection();
        try {
            c.setConnectTimeout(10000);
            c.setReadTimeout(20000);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("Authorization", "Bearer " + token);
            c.setRequestProperty("User-Agent", "ZonevraAndroid/" + BuildConfig.VERSION_NAME);
            int code = c.getResponseCode();
            // Se quitó este teléfono desde Ajustes o se cerró la sesión: no se pregunta más
            if (code == 410 || code == 401) { if (token.equals(Alerts.token(this))) Alerts.setToken(this, ""); return; }
            if (code != 200) return;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] buf = new byte[4096];
                for (int n; (n = in.read(buf)) > 0 && out.size() < 200_000; ) out.write(buf, 0, n);
            }
            JSONArray items = new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8)).optJSONArray("items");
            for (int i = 0; items != null && i < items.length(); i++) {
                JSONObject x = items.getJSONObject(i);
                Alerts.show(this, x.optString("title"), x.optString("body"), x.optString("url", "/"), x.optString("tag"));
            }
        } finally {
            c.disconnect();
        }
    }
}
