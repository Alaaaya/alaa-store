package com.alaa.store;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Minimal HTTP helper on HttpURLConnection (no third-party libraries).
 * Redirects are followed manually so http->https hops work too
 * (HttpURLConnection only auto-follows same-protocol redirects).
 */
public final class Net {

    private static final int MAX_REDIRECTS = 5;
    private static final int CONNECT_TIMEOUT_MS = 15000;
    private static final int READ_TIMEOUT_MS = 30000;

    private Net() {
    }

    /**
     * Opens a GET connection, following up to 5 redirects, and returns it
     * positioned at a 2xx response. Caller owns the connection and must
     * disconnect it. Throws IOException on non-2xx or network failure.
     */
    public static HttpURLConnection open(String url) throws IOException {
        String current = url;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            URL u = new URL(current);
            HttpURLConnection conn = (HttpURLConnection) u.openConnection();
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", "AlaaStore/1.0.0 (Android TV)");
            conn.setRequestProperty("Accept", "*/*");
            int code = conn.getResponseCode();
            if (code == HttpURLConnection.HTTP_MOVED_PERM
                    || code == HttpURLConnection.HTTP_MOVED_TEMP
                    || code == HttpURLConnection.HTTP_SEE_OTHER
                    || code == 307 || code == 308) {
                String location = conn.getHeaderField("Location");
                conn.disconnect();
                if (location == null || location.length() == 0) {
                    throw new IOException("Redirect without Location from " + current);
                }
                current = new URL(u, location).toString();
                continue;
            }
            if (code < 200 || code >= 300) {
                conn.disconnect();
                throw new IOException("HTTP " + code + " for " + current);
            }
            return conn;
        }
        throw new IOException("Too many redirects for " + url);
    }

    /** Downloads a small resource fully into memory (catalog, icons). */
    public static byte[] getBytes(String url, int maxBytes) throws IOException {
        HttpURLConnection conn = open(url);
        try {
            InputStream in = conn.getInputStream();
            try {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[16384];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                    if (out.size() > maxBytes) {
                        throw new IOException("Response too large for " + url);
                    }
                }
                return out.toByteArray();
            } finally {
                closeQuietly(in);
            }
        } finally {
            conn.disconnect();
        }
    }

    public static String getString(String url, int maxBytes) throws IOException {
        return new String(getBytes(url, maxBytes), "UTF-8");
    }

    public static void closeQuietly(Closeable c) {
        if (c != null) {
            try {
                c.close();
            } catch (IOException ignored) {
                // Nothing useful to do on close failure.
            }
        }
    }
}
