package br.com.ws.base;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebResourceRequest;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    private static final String BASE_URL =
        "https://raw.githubusercontent.com/Welintons/py/main/WS-BASE/";

    private static final String CHANNEL_ID = "ws_base_notifications";

    private WebView webView;
    private final ExecutorService executor =
        Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        createNotificationChannel();

        webView = new WebView(this);
        webView.setBackgroundColor(0xFF080B12);

        webView.getSettings().setJavaScriptEnabled(true);
        webView.getSettings().setDomStorageEnabled(true);
        webView.getSettings().setAllowFileAccess(false);
        webView.getSettings().setAllowContentAccess(false);

        webView.addJavascriptInterface(new NativeBridge(), "WSBase");

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(
                WebView view, WebResourceRequest request) {

                String host = request.getUrl().getHost();

                return host == null ||
                    !host.equals("raw.githubusercontent.com");
            }
        });

        setContentView(webView);

        loadCachedInterface();
        updateFromServer();

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                != PackageManager.PERMISSION_GRANTED) {

            requestPermissions(
                new String[]{"android.permission.POST_NOTIFICATIONS"}, 100);
        }
    }

    private void loadCachedInterface() {
        try {
            FileInputStream input = openFileInput("interface.html");
            String html = readStream(input);
            input.close();

            webView.loadDataWithBaseURL(
                BASE_URL, html, "text/html", "UTF-8", null);

        } catch (Exception ignored) {
            webView.loadData(
                offlinePage(), "text/html", "UTF-8");
        }
    }

    private void updateFromServer() {
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    String configText =
                        download(BASE_URL + "config/base.json");

                    JSONObject config = new JSONObject(configText);

                    String interfacePath =
                        config.optString("interface", "interface/index.html");

                    if (interfacePath.startsWith("/") ||
                        interfacePath.contains("..")) {
                        throw new Exception("Caminho remoto inválido");
                    }

                    String html = download(BASE_URL + interfacePath);

                    FileOutputStream output =
                        openFileOutput("interface.html", MODE_PRIVATE);

                    output.write(html.getBytes(StandardCharsets.UTF_8));
                    output.close();

                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            webView.loadDataWithBaseURL(
                                BASE_URL, html, "text/html", "UTF-8", null);
                        }
                    });

                } catch (Exception error) {
                    android.util.Log.e(
                        "WSBASE", "Atualização remota falhou", error);
                }
            }
        });
    }

    private String download(String address) throws Exception {
        HttpURLConnection connection =
            (HttpURLConnection) new URL(address).openConnection();

        connection.setConnectTimeout(10000);
        connection.setReadTimeout(15000);
        connection.setRequestProperty("User-Agent", "WS-BASE-Android");

        try {
            int status = connection.getResponseCode();

            if (status != 200) {
                throw new Exception("HTTP " + status);
            }

            return readStream(connection.getInputStream());

        } finally {
            connection.disconnect();
        }
    }

    private String readStream(InputStream input) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        int total = 0;

        while ((count = input.read(buffer)) != -1) {
            total += count;

            if (total > 2 * 1024 * 1024) {
                throw new Exception("Arquivo remoto excede 2 MB");
            }

            output.write(buffer, 0, count);
        }

        return output.toString("UTF-8");
    }

    private String offlinePage() {
        return "<html><body style='background:#080B12;color:white;" +
            "font-family:sans-serif;text-align:center;padding:50px'>" +
            "<h2>WS BASE</h2><p>Aguardando conexão com o servidor.</p>" +
            "</body></html>";
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                "WS BASE",
                NotificationManager.IMPORTANCE_DEFAULT
            );

            channel.setDescription("Notificações do WS BASE");

            NotificationManager manager =
                getSystemService(NotificationManager.class);

            manager.createNotificationChannel(channel);
        }
    }

    private void showNativeNotification(String title, String message) {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                != PackageManager.PERMISSION_GRANTED) {

            Toast.makeText(this,
                "Permissão de notificações não concedida",
                Toast.LENGTH_SHORT).show();
            return;
        }

        Notification.Builder builder;

        if (Build.VERSION.SDK_INT >= 26) {
            builder = new Notification.Builder(this, CHANNEL_ID);
        } else {
            builder = new Notification.Builder(this);
        }

        Notification notification = builder
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(message)
            .setAutoCancel(true)
            .build();

        NotificationManager manager =
            (NotificationManager) getSystemService(NOTIFICATION_SERVICE);

        manager.notify((int) System.currentTimeMillis(), notification);
    }

    public class NativeBridge {
        @JavascriptInterface
        public void notify(final String title, final String message) {
            if (title == null || message == null) return;
            if (title.length() > 80 || message.length() > 300) return;

            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    showNativeNotification(title, message);
                }
            });
        }
    }

    @Override
    public void onBackPressed() {
        if (webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();

        if (webView != null) {
            webView.destroy();
        }

        super.onDestroy();
    }
}
