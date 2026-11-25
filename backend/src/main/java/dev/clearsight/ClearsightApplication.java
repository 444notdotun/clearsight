package dev.clearsight;

import java.time.Clock;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class ClearsightApplication {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean(name = "rulesExecutor")
    Executor rulesExecutor() {
        return Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "rules");
            thread.setDaemon(true);
            return thread;
        });
    }

    public static void main(String[] args) {
        SpringApplication.run(ClearsightApplication.class, args);
    }
}
