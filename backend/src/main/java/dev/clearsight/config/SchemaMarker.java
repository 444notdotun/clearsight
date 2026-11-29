package dev.clearsight.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
public class SchemaMarker implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SchemaMarker.class);

    private final JdbcClient jdbc;

    public SchemaMarker(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        String value = jdbc.sql("select value from app_meta where \"key\" = :key")
                .param("key", "schema")
                .query(String.class)
                .optional()
                .orElseThrow(() -> new IllegalStateException("app_meta is missing key schema"));
        if (!"clearsight".equals(value)) {
            throw new IllegalStateException("app_meta key schema has an unexpected marker");
        }
        log.info("app_meta schema marker ok");
    }
}
