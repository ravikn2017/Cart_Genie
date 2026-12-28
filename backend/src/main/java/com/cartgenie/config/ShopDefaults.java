package com.cartgenie.config;

/** Fixed money values and platform account codes used across the shop. */
public final class ShopDefaults {

    /** Dummy money each new user receives, in cents ($500). */
    public static final long SIGNUP_CREDIT_CENTS = 50_000L;
    /** Code of the platform account that funds signup credit and wallet top-ups. */
    public static final String OPENING_FLOAT = "OPENING_FLOAT";
    /** Code of the platform account that receives payments and pays refunds. */
    public static final String PLATFORM_CASH = "PLATFORM_CASH";

    private ShopDefaults() {
    }
}
