package dev.clearsight.support;

/**
 * Throwaway test values. Used only when the process does not already have a variable set.
 * These are not credentials. CI generates its own values at runtime.
 */
public final class TestSecrets {

    public static final String PEPPER = "a".repeat(32);
    public static final String IP_SALT = "b".repeat(32);
    public static final String BANK = "c".repeat(32);
    public static final String BYBIT = "d".repeat(32);
    public static final String DB_PASSWORD = "e".repeat(32);

    private TestSecrets() {
    }

    public static void applyIfAbsent() {
        setIfAbsent("API_KEY_PEPPER", PEPPER);
        setIfAbsent("IP_SALT", IP_SALT);
        setIfAbsent("BANK_WEBHOOK_SIGNING_SECRET", BANK);
        setIfAbsent("BYBIT_MOCK_MASTER_SECRET", BYBIT);
        setIfAbsent("SPRING_DATASOURCE_PASSWORD", DB_PASSWORD);
    }

    private static void setIfAbsent(String name, String value) {
        if (System.getenv(name) == null && System.getProperty(name) == null) {
            System.setProperty(name, value);
        }
    }
}
