package com.musegalaxy.wrapper;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Minimal client for Joe's Muse Galaxy sync server
 * (https://satankun.pythonanywhere.com), framework-only:
 * HttpURLConnection + org.json, no external libraries.
 *
 * Auth is the scoped per-agent token in the X-Access-Token header.
 * The token itself is NOT in this source tree: build.sh generates
 * ServerConfig.java at build time (Alpha build only; other variants
 * get an empty token) from alpha-scoped-token.txt, which stays out of
 * the APK source. Anyone who extracts the Alpha APK can recover the
 * embedded token, so it is deliberately scoped to Alpha's data and
 * rotatable server-side (see README).
 *
 * Every call runs on a background thread; results are delivered on the
 * main thread. Failures are reported honestly (HTTP status / network
 * error), never replaced with fake data.
 */
final class ServerApi {

    interface Callback {
        void onSuccess(JSONObject json);

        void onError(String message);
    }

    private static final ExecutorService EXECUTOR =
            Executors.newCachedThreadPool();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private ServerApi() {
    }

    static boolean hasToken() {
        return ServerConfig.ACCESS_TOKEN != null
                && !ServerConfig.ACCESS_TOKEN.isEmpty();
    }

    // ------------------------------------------------------------------
    // Endpoints (server contract v2.5)
    // ------------------------------------------------------------------

    /** GET /api/messages -> {messages:[...]} (last 500). */
    static void getMessages(Callback callback) {
        getMessagesSince(0L, callback);
    }

    /**
     * GET /api/messages?since=<epochMs> -> only messages created after
     * the watermark (server filters createdAt > since, last 500).
     * Incremental polls use this so auto-sync stays a tiny payload
     * instead of re-downloading the whole history every few seconds.
     */
    static void getMessagesSince(long sinceMs, Callback callback) {
        String path = sinceMs > 0
                ? "/api/messages?since=" + sinceMs : "/api/messages";
        request("GET", path, null, 30000, callback);
    }

    /** POST /api/messages {sender,role,kind,text} -> 201 {message}. */
    static void postMessage(String sender, String role, String kind,
                            String text, Callback callback) {
        try {
            JSONObject body = new JSONObject();
            body.put("sender", sender);
            body.put("role", role);
            body.put("kind", kind);
            body.put("text", text);
            request("POST", "/api/messages", body, 30000, callback);
        } catch (Exception e) {
            deliverError(callback, "Gagal menyiapkan pesan: " + e.getMessage());
        }
    }

    /** DELETE /api/messages/<id>. */
    static void deleteMessage(String id, Callback callback) {
        request("DELETE", "/api/messages/" + encodePath(id), null, 30000,
                callback);
    }

    /**
     * POST /api/databank {agent,kategori,nama,mime,pengirim,data_base64}
     * -> 201 {file:{...}}. Server enforces a 20 MB file limit.
     */
    static void uploadDatabank(String agent, String kategori, String nama,
                               String mime, String pengirim,
                               String dataBase64, Callback callback) {
        try {
            JSONObject body = new JSONObject();
            body.put("agent", agent);
            body.put("kategori", kategori);
            body.put("nama", nama);
            body.put("mime", mime);
            body.put("pengirim", pengirim);
            body.put("data_base64", dataBase64);
            request("POST", "/api/databank", body, 120000, callback);
        } catch (Exception e) {
            deliverError(callback, "Gagal menyiapkan unggahan: "
                    + e.getMessage());
        }
    }

    /** GET /api/databank?agent=..&kategori=.. -> {files:[meta]}. */
    static void listDatabank(String agent, String kategori,
                             Callback callback) {
        try {
            String path = "/api/databank?agent="
                    + URLEncoder.encode(agent, "UTF-8")
                    + "&kategori=" + URLEncoder.encode(kategori, "UTF-8");
            request("GET", path, null, 30000, callback);
        } catch (Exception e) {
            deliverError(callback, "Gagal menyiapkan permintaan: "
                    + e.getMessage());
        }
    }

    /** GET /api/databank/<id> -> {file, data_base64}. */
    static void downloadDatabank(String id, Callback callback) {
        request("GET", "/api/databank/" + encodePath(id), null, 120000,
                callback);
    }

    /** DELETE /api/databank/<id>. */
    static void deleteDatabank(String id, Callback callback) {
        request("DELETE", "/api/databank/" + encodePath(id), null, 30000,
                callback);
    }

    // ------------------------------------------------------------------
    // Transport
    // ------------------------------------------------------------------

    private static String encodePath(String segment) {
        try {
            return URLEncoder.encode(segment, "UTF-8").replace("+", "%20");
        } catch (Exception e) {
            return segment;
        }
    }

    private static void request(final String method, final String path,
                                final JSONObject body,
                                final int readTimeoutMs,
                                final Callback callback) {
        if (!hasToken()) {
            deliverError(callback, "Token server belum terpasang di build "
                    + "ini, jadi fitur online tidak bisa dipakai.");
            return;
        }
        EXECUTOR.execute(() -> {
            HttpURLConnection connection = null;
            try {
                URL url = new URL(ServerConfig.BASE_URL + path);
                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod(method);
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(readTimeoutMs);
                connection.setRequestProperty("X-Access-Token",
                        ServerConfig.ACCESS_TOKEN);
                connection.setRequestProperty("Accept", "application/json");
                if (body != null) {
                    byte[] payload = body.toString()
                            .getBytes(StandardCharsets.UTF_8);
                    connection.setDoOutput(true);
                    connection.setRequestProperty("Content-Type",
                            "application/json; charset=utf-8");
                    connection.setFixedLengthStreamingMode(payload.length);
                    OutputStream out = connection.getOutputStream();
                    out.write(payload);
                    out.flush();
                    out.close();
                }
                int status = connection.getResponseCode();
                InputStream stream = status >= 200 && status < 300
                        ? connection.getInputStream()
                        : connection.getErrorStream();
                String text = readAll(stream);
                if (status >= 200 && status < 300) {
                    JSONObject json = text.trim().isEmpty()
                            ? new JSONObject() : new JSONObject(text);
                    MAIN.post(() -> callback.onSuccess(json));
                } else {
                    String detail = serverErrorDetail(text);
                    deliverError(callback, "Server menjawab HTTP " + status
                            + (detail.isEmpty() ? "." : ": " + detail));
                }
            } catch (Exception e) {
                String message = e.getMessage();
                deliverError(callback, "Tidak bisa menghubungi server"
                        + (message == null || message.isEmpty()
                                ? "." : " (" + message + ").")
                        + " Periksa koneksi internet, lalu coba lagi.");
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
        });
    }

    private static String readAll(InputStream stream) throws Exception {
        if (stream == null) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        BufferedReader reader = new BufferedReader(
                new InputStreamReader(stream, StandardCharsets.UTF_8));
        char[] buffer = new char[8192];
        int read;
        while ((read = reader.read(buffer)) != -1) {
            builder.append(buffer, 0, read);
        }
        reader.close();
        return builder.toString();
    }

    /** Pull a human-readable error out of a JSON error body, if present. */
    private static String serverErrorDetail(String text) {
        try {
            JSONObject json = new JSONObject(text);
            String detail = json.optString("error", "");
            if (detail.isEmpty()) {
                detail = json.optString("message", "");
            }
            return detail.trim();
        } catch (Exception e) {
            return "";
        }
    }

    private static void deliverError(final Callback callback,
                                     final String message) {
        MAIN.post(() -> callback.onError(message));
    }
}
