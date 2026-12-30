package com.alaa.store;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * App-private catalog cache. Writes go to a temp file and then rename so a
 * crash cannot leave a half-written catalog. Corrupt or oversized files are
 * ignored (read returns null).
 */
public final class CatalogCache {

    public static final String FILE_NAME = "catalog-cache.json";
    public static final String TIME_NAME = "catalog-cache.time";

    public static final class Snapshot {
        public final String json;
        public final long savedAtMillis;

        public Snapshot(String json, long savedAtMillis) {
            this.json = json;
            this.savedAtMillis = savedAtMillis;
        }
    }

    private CatalogCache() {
    }

    public static File catalogFile(File dir) {
        return new File(dir, FILE_NAME);
    }

    /** Atomically replace the cached catalog and its saved-at timestamp. */
    public static void writeAtomic(File dir, String json, int maxBytes) throws IOException {
        if (dir == null) {
            throw new IOException("No cache directory");
        }
        if (json == null) {
            throw new IOException("No catalog JSON");
        }
        byte[] bytes;
        try {
            bytes = json.getBytes("UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IOException(e);
        }
        if (bytes.length == 0 || bytes.length > maxBytes) {
            throw new IOException("Catalog JSON size out of range");
        }
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("Could not create cache directory");
        }
        writeAtomicBytes(new File(dir, FILE_NAME), bytes);
        long now = System.currentTimeMillis();
        try {
            writeAtomicBytes(new File(dir, TIME_NAME),
                    Long.toString(now).getBytes("UTF-8"));
        } catch (IOException ignored) {
            // Catalog is already in place; timestamp is optional.
        }
    }

    /**
     * Load a previously saved catalog. Returns null when the file is missing,
     * empty, oversized, unreadable, or does not look like a JSON object.
     */
    public static Snapshot read(File dir, int maxBytes) {
        if (dir == null) {
            return null;
        }
        File file = catalogFile(dir);
        if (!file.isFile()) {
            return null;
        }
        String json = readUtf8(file, maxBytes);
        if (json == null || !looksLikeJsonObject(json)) {
            return null;
        }
        return new Snapshot(json, readSavedAt(dir, file));
    }

    static boolean looksLikeJsonObject(String json) {
        if (json == null) {
            return false;
        }
        String trimmed = json.trim();
        return trimmed.length() >= 2
                && trimmed.charAt(0) == '{'
                && trimmed.charAt(trimmed.length() - 1) == '}';
    }

    private static long readSavedAt(File dir, File catalogFile) {
        File timeFile = new File(dir, TIME_NAME);
        if (timeFile.isFile()) {
            String raw = readUtf8(timeFile, 64);
            if (raw != null) {
                try {
                    long parsed = Long.parseLong(raw.trim());
                    if (parsed > 0L) {
                        return parsed;
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }
        long modified = catalogFile.lastModified();
        return modified > 0L ? modified : 0L;
    }

    private static String readUtf8(File file, int maxBytes) {
        InputStream in = null;
        try {
            in = new FileInputStream(file);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[16384];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
                if (out.size() > maxBytes) {
                    return null;
                }
            }
            if (out.size() == 0) {
                return null;
            }
            return new String(out.toByteArray(), "UTF-8");
        } catch (IOException e) {
            return null;
        } finally {
            closeQuietly(in);
        }
    }

    private static void writeAtomicBytes(File dest, byte[] bytes) throws IOException {
        File tmp = new File(dest.getParentFile(), dest.getName() + ".tmp");
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(tmp);
            out.write(bytes);
            out.flush();
            out.getFD().sync();
        } finally {
            closeQuietly(out);
        }
        File bak = new File(dest.getParentFile(), dest.getName() + ".bak");
        //noinspection ResultOfMethodCallIgnored
        bak.delete();
        if (dest.exists() && !dest.renameTo(bak)) {
            //noinspection ResultOfMethodCallIgnored
            dest.delete();
        }
        if (!tmp.renameTo(dest)) {
            if (bak.exists()) {
                //noinspection ResultOfMethodCallIgnored
                bak.renameTo(dest);
            }
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            throw new IOException("Could not rename " + tmp.getName());
        }
        //noinspection ResultOfMethodCallIgnored
        bak.delete();
        //noinspection ResultOfMethodCallIgnored
        tmp.delete();
    }

    private static void closeQuietly(java.io.Closeable c) {
        if (c != null) {
            try {
                c.close();
            } catch (IOException ignored) {
            }
        }
    }
}
