package com.cartgenie.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Constant-time compare for service keys, so response time does not leak a guess. */
public final class KeysMatch {

    private KeysMatch() {
    }

    /**
     * Compares two keys without stopping at the first different byte.
     *
     * @param provided key from the request
     * @param expected configured key
     * @return true when the keys are identical
     */
    public static boolean keysMatch(String provided, String expected) {
        if (provided == null || expected == null) {
            return false;
        }
        byte[] providedBytes = provided.getBytes(StandardCharsets.UTF_8);
        byte[] expectedBytes = expected.getBytes(StandardCharsets.UTF_8);
        if (providedBytes.length != expectedBytes.length) {
            // Do a comparison anyway, so a wrong length takes about as long as a wrong key.
            MessageDigest.isEqual(expectedBytes, expectedBytes);
            return false;
        }
        return MessageDigest.isEqual(providedBytes, expectedBytes);
    }
}
