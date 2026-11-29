package dev.clearsight.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.mock.env.MockEnvironment;

import dev.clearsight.ClearsightApplication;

class JdbcUrlNormalizerTest {

    @Test
    void rewritesPostgresUrlAndStripsUserinfo() {
        String password = "render-pw";
        MockEnvironment environment = new MockEnvironment()
                .withProperty("SPRING_DATASOURCE_URL",
                        "postgresql://clearsight:" + password + "@db.internal:5432/clearsight");

        new JdbcUrlNormalizer().postProcessEnvironment(environment, new SpringApplication(ClearsightApplication.class));

        assertThat(environment.getProperty("spring.datasource.url"))
                .isEqualTo("jdbc:postgresql://db.internal:5432/clearsight");
        assertThat(environment.getProperty("spring.datasource.url")).doesNotContain(password);
        assertThat(environment.getProperty("spring.datasource.username")).isEqualTo("clearsight");
        assertThat(environment.getProperty("SPRING_DATASOURCE_PASSWORD")).isEqualTo(password);
    }

    @Test
    void keepsAnExistingPasswordAndDoesNotEchoTheUrlOnFailure() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("SPRING_DATASOURCE_PASSWORD", "already-set-and-long-enough-value!!")
                .withProperty("DATABASE_URL", "postgres://other:hidden@db.internal:5432/clearsight?sslmode=require");

        new JdbcUrlNormalizer().postProcessEnvironment(environment, new SpringApplication(ClearsightApplication.class));

        assertThat(environment.getProperty("spring.datasource.url"))
                .isEqualTo("jdbc:postgresql://db.internal:5432/clearsight?sslmode=require");
        assertThat(environment.getProperty("SPRING_DATASOURCE_PASSWORD"))
                .isEqualTo("already-set-and-long-enough-value!!");

        Throwable thrown = org.assertj.core.api.Assertions.catchThrowable(
                () -> JdbcUrlNormalizer.parse("postgres:///clearsight"));
        assertThat(thrown).isInstanceOf(IllegalStateException.class);
        assertThat(thrown.getMessage()).contains("SPRING_DATASOURCE_URL");
        assertThat(thrown.getMessage()).doesNotContain("clearsight");
    }
}
