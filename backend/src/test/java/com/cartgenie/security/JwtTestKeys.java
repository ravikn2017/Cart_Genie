package com.cartgenie.security;

import com.cartgenie.config.JwtProperties;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;

/** In-memory RSA keys for unit tests. They do not read the real PEM files. */
public final class JwtTestKeys {

    public static final PrivateKey PRIVATE;
    public static final PublicKey PUBLIC;
    public static final PrivateKey OTHER_PRIVATE;
    public static final PublicKey OTHER_PUBLIC;

    static {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair pair = generator.generateKeyPair();
            PRIVATE = pair.getPrivate();
            PUBLIC = pair.getPublic();
            KeyPair other = generator.generateKeyPair();
            OTHER_PRIVATE = other.getPrivate();
            OTHER_PUBLIC = other.getPublic();
        } catch (Exception ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    private JwtTestKeys() {
    }

    public static JwtService service() {
        return new JwtService(PRIVATE, PUBLIC, new JwtProperties("unused", "unused", 15, 7));
    }
}
