package dev.clearsight.config;

import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.Environment;

/**
 * Refuses to start when a required secret is missing or shorter than 32 characters.
 * The failure names the variable and never includes the value.
 */
public class SecretsEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final List<String> REQUIRED = List.of(
            "API_KEY_PEPPER",
            "IP_SALT",
            "BANK_WEBHOOK_SIGNING_SECRET",
            "BYBIT_MOCK_MASTER_SECRET",
            "SPRING_DATASOURCE_PASSWORD");

    static final int MIN_LENGTH = 32;

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 30;
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        check(environment);
    }

    static void check(Environment environment) {
        List<String> bad = new ArrayList<>();
        for (String name : REQUIRED) {
            String value = read(environment, name);
            if (value == null || value.length() < MIN_LENGTH) {
                bad.add(name);
            }
        }
        if (!bad.isEmpty()) {
            throw new IllegalStateException(
                    "Refusing to start. These variables must be set to at least 32 characters: "
                            + String.join(", ", bad));
        }
    }

    private static String read(Environment environment, String name) {
        String direct = environment.getProperty(name);
        if (direct != null) {
            return direct;
        }
        if ("SPRING_DATASOURCE_PASSWORD".equals(name)) {
            return environment.getProperty("spring.datasource.password");
        }
        return null;
    }
}
