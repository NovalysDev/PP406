package com.cockpit406.diagnostic;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Entrée dans PP406 sans la LEXIA branchée, avec le code choisi par le propriétaire.
 * Seule l'empreinte SHA-256 du code est dans le source, pas le code lui-même.
 * Verrou de confort : un code de 8 chiffres reste devinable par quelqu'un qui a l'APK et du temps.
 */
public final class OfflineAccess {
    private static final String CODE_SHA256 = "7c6b7e355526df9069c98c59a48db5e5b6a389af747531b5a2b8532350c33d5e";
    /** Après 5 codes faux, il faut attendre 60 s. */
    public static final int MAX_TRIES = 5;
    public static final long LOCK_MS = 60_000;

    private int failures;
    private long lockedUntil = Long.MIN_VALUE;

    public enum Result { ACCEPTED, REFUSED, LOCKED }

    public static boolean matches(String code) {
        if (code == null) return false;
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(code.trim().getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : digest) hex.append(String.format("%02x", b & 0xff));
            return MessageDigest.isEqual(hex.toString().getBytes(StandardCharsets.US_ASCII), CODE_SHA256.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException e) {
            return false;
        }
    }

    public Result attempt(String code, long now) {
        if (now < lockedUntil) return Result.LOCKED;
        if (matches(code)) {
            failures = 0;
            return Result.ACCEPTED;
        }
        if (++failures >= MAX_TRIES) {
            failures = 0;
            lockedUntil = now + LOCK_MS;
            return Result.LOCKED;
        }
        return Result.REFUSED;
    }

    public long secondsLeft(long now) {
        return now < lockedUntil ? (lockedUntil - now + 999) / 1000 : 0;
    }
}
