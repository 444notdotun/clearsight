package dev.clearsight.config;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * Turns a Render-style postgres URL into a JDBC URL and lifts userinfo into
 * datasource username and password when those are not already set.
 * Failure messages name the variable and do not include the URL.
 */
public class JdbcUrlNormalizer implements EnvironmentPostProcessor, Ordered {

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 20;
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String url = first(
                environment.getProperty("SPRING_DATASOURCE_URL"),
                environment.getProperty("spring.datasource.url"),
                environment.getProperty("DATABASE_URL"));
        if (url == null || !(url.startsWith("postgres://") || url.startsWith("postgresql://"))) {
            return;
        }
        Parsed parsed = parse(url);
        Map<String, Object> overrides = new LinkedHashMap<>();
        overrides.put("spring.datasource.url", parsed.jdbcUrl());
        overrides.put("SPRING_DATASOURCE_URL", parsed.jdbcUrl());
        if (!hasText(environment.getProperty("SPRING_DATASOURCE_USERNAME"))
                && !hasText(environment.getProperty("spring.datasource.username"))
                && hasText(parsed.username())) {
            overrides.put("spring.datasource.username", parsed.username());
            overrides.put("SPRING_DATASOURCE_USERNAME", parsed.username());
        }
        if (!hasText(environment.getProperty("SPRING_DATASOURCE_PASSWORD"))
                && !hasText(environment.getProperty("spring.datasource.password"))
                && parsed.password() != null) {
            overrides.put("spring.datasource.password", parsed.password());
            overrides.put("SPRING_DATASOURCE_PASSWORD", parsed.password());
        }
        environment.getPropertySources().addFirst(new MapPropertySource("clearsight-jdbc-url", overrides));
    }

    static Parsed parse(String url) {
        String rest = url.startsWith("postgresql://")
                ? url.substring("postgresql://".length())
                : url.substring("postgres://".length());
        String userInfo = null;
        int at = rest.lastIndexOf('@');
        if (at >= 0) {
            userInfo = rest.substring(0, at);
            rest = rest.substring(at + 1);
        }
        if (rest.isBlank() || rest.startsWith("/") || rest.startsWith("?")) {
            throw new IllegalStateException("SPRING_DATASOURCE_URL is not a valid postgres URL");
        }
        String username = null;
        String password = null;
        if (userInfo != null && !userInfo.isEmpty()) {
            int colon = userInfo.indexOf(':');
            if (colon >= 0) {
                username = decode(userInfo.substring(0, colon));
                password = decode(userInfo.substring(colon + 1));
            } else {
                username = decode(userInfo);
            }
        }
        return new Parsed("jdbc:postgresql://" + rest, username, password);
    }

    private static String decode(String raw) {
        return URLDecoder.decode(raw, StandardCharsets.UTF_8);
    }

    private static String first(String... values) {
        for (String value : values) {
            if (hasText(value)) {
                return value;
            }
        }
        return null;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    record Parsed(String jdbcUrl, String username, String password) {
    }
}
