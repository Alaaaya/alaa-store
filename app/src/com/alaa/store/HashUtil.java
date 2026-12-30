package com.alaa.store;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** SHA-256 helpers: APK integrity check and icon-cache file naming. */
public final class HashUtil {

    private HashUtil() {
    }

    /** True when the catalog supplied a non-empty SHA-256 hex string. */
    public static boolean hasCatalogSha256(String sha256) {
        return sha256 != null && sha256.trim().length() > 0;
    }

    /**
     * Empty or missing catalog sha256 is a hard failure: delete the file
     * and tell the caller to refuse the install. Hashing stays with the
     * existing SHA-256 check when a value is present.
     */
    public static boolean rejectMissingSha256(File file, String sha256) {
        if (hasCatalogSha256(sha256)) {
            return false;
        }
        if (file != null) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
        return true;
    }

    /** Lowercase hex SHA-256 of a file, streamed (APKs can be large). */
    public static String sha256Hex(File file) throws IOException {
        MessageDigest digest = newDigest();
        InputStream in = new FileInputStream(file);
        try {
            byte[] buffer = new byte[65536];
            int read;
            while ((read = in.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
        } finally {
            Net.closeQuietly(in);
        }
        return toHex(digest.digest());
    }

    /** Lowercase hex SHA-256 of a string (UTF-8). */
    public static String sha256Hex(String value) {
        MessageDigest digest = newDigest();
        try {
            digest.update(value.getBytes("UTF-8"));
        } catch (java.io.UnsupportedEncodingException e) {
            // UTF-8 is guaranteed on Android; unreachable.
            throw new IllegalStateException(e);
        }
        return toHex(digest.digest());
    }

    private static MessageDigest newDigest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 is guaranteed on Android; unreachable.
            throw new IllegalStateException(e);
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }
}
