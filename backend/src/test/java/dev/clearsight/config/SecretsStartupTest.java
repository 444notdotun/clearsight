package dev.clearsight.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.mock.env.MockEnvironment;

import dev.clearsight.ClearsightApplication;

class SecretsStartupTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "API_KEY_PEPPER",
            "IP_SALT",
            "BANK_WEBHOOK_SIGNING_SECRET",
            "BYBIT_MOCK_MASTER_SECRET",
            "SPRING_DATASOURCE_PASSWORD"
    })
    void shortSecretFailsNamingTheVariableAndHidingTheValue(String name) {
        String shortValue = "too-short";
        MockEnvironment environment = validEnvironment();
        environment.setProperty(name, shortValue);

        Throwable thrown = org.assertj.core.api.Assertions.catchThrowable(
                () -> SecretsEnvironmentPostProcessor.check(environment));

        String messages = messages(thrown);
        assertThat(messages).contains(name);
        assertThat(messages).doesNotContain(shortValue);
        assertThat(messages).doesNotContain("a".repeat(32));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "API_KEY_PEPPER",
            "IP_SALT",
            "BANK_WEBHOOK_SIGNING_SECRET",
            "BYBIT_MOCK_MASTER_SECRET",
            "SPRING_DATASOURCE_PASSWORD"
    })
    void missingSecretFailsNamingTheVariable(String name) {
        MockEnvironment missing = new MockEnvironment();
        for (String required : SecretsEnvironmentPostProcessor.REQUIRED) {
            if (!required.equals(name)) {
                missing.setProperty(required, "z".repeat(32));
            }
        }

        Throwable thrown = org.assertj.core.api.Assertions.catchThrowable(
                () -> SecretsEnvironmentPostProcessor.check(missing));

        String messages = messages(thrown);
        assertThat(messages).contains(name);
        assertThat(messages).doesNotContain("z".repeat(32));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "API_KEY_PEPPER",
            "IP_SALT",
            "BANK_WEBHOOK_SIGNING_SECRET",
            "BYBIT_MOCK_MASTER_SECRET",
            "SPRING_DATASOURCE_PASSWORD"
    })
    void applicationStartupFailsWhenCommandLineSecretIsShort(String name) {
        String shortValue = "too-short";
        List<String> args = new ArrayList<>();
        for (String required : SecretsEnvironmentPostProcessor.REQUIRED) {
            if (required.equals(name)) {
                args.add("--" + required + "=" + shortValue);
            } else {
                args.add("--" + required + "=" + "q".repeat(32));
            }
        }
        SpringApplication application = new SpringApplication(ClearsightApplication.class);
        application.setWebApplicationType(WebApplicationType.NONE);
        application.setLogStartupInfo(false);
        application.setRegisterShutdownHook(false);

        Throwable thrown = org.assertj.core.api.Assertions.catchThrowable(
                () -> application.run(args.toArray(String[]::new)));

        String messages = messages(thrown);
        assertThat(messages).contains(name);
        assertThat(messages).doesNotContain(shortValue);
        assertThat(messages).doesNotContain("q".repeat(32));
    }

    private static MockEnvironment validEnvironment() {
        MockEnvironment environment = new MockEnvironment();
        for (String name : SecretsEnvironmentPostProcessor.REQUIRED) {
            environment.setProperty(name, "a".repeat(32));
        }
        return environment;
    }

    private static String messages(Throwable thrown) {
        assertThat(thrown).isNotNull();
        StringBuilder builder = new StringBuilder();
        Throwable current = thrown;
        while (current != null) {
            if (current.getMessage() != null) {
                builder.append(current.getMessage()).append('\n');
            }
            current = current.getCause();
        }
        return builder.toString();
    }
}
