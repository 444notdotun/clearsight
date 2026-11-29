package dev.clearsight.service.impl;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

public final class NameFixtureReport {

    private static final Logger log = LoggerFactory.getLogger(NameFixtureReport.class);

    public record Pair(String payer, String buyer, String bucket) {
    }

    public record Result(int hits, int total) {
    }

    private NameFixtureReport() {
    }

    public static List<Pair> pairs() {
        List<Pair> pairs = new ArrayList<>();
        for (int i = 1; i <= 20; i++) {
            String name = "DEMO PERSON " + i;
            pairs.add(new Pair(name, name, "PASS"));
        }
        for (int i = 1; i <= 10; i++) {
            pairs.add(new Pair("ALICE" + i + " BOB" + i, "BOB" + i + " ALICE" + i, "PASS"));
        }
        for (int i = 1; i <= 10; i++) {
            pairs.add(new Pair("ALICE" + i + " BOB" + i + " C", "ALICE" + i + " BOB" + i + " CAROL" + i, "PASS"));
        }
        for (int i = 1; i <= 5; i++) {
            pairs.add(new Pair("A B CAROL" + i, "ALICE BOB CAROL" + i, "CLOSE"));
        }
        for (int i = 1; i <= 5; i++) {
            pairs.add(new Pair("XXXX" + i + " YYYY" + i, "ALICE" + i + " BOB" + i, "FAIL"));
        }
        for (int i = 1; i <= 5; i++) {
            pairs.add(new Pair("ALICE" + i + " ZZZZ" + i, "ALICE" + i + " BOB" + i, "FAIL"));
        }
        pairs.add(new Pair("ADÉBAYO", "ADEBAYO", "PASS"));
        pairs.add(new Pair("NGOZI ADAEZE", "NGOZÍ ADAEZÉ", "PASS"));
        pairs.add(new Pair("FOLASADE TEMITOPE", "FOLASADÉ TEMITOPÉ", "PASS"));
        pairs.add(new Pair("IBRAHIM MUSA", "IBRAHÍM MUSA", "PASS"));
        pairs.add(new Pair("CHINEDU OKAFOR", "CHINEDÚ OKAFOR", "PASS"));
        return pairs;
    }

    public static Result evaluate() {
        int hits = 0;
        List<Pair> pairs = pairs();
        for (Pair pair : pairs) {
            if (pair.bucket().equals(NameScorer.score(pair.payer(), pair.buyer()).bucket())) {
                hits++;
            }
        }
        log.info("name fixture hitRate={}/{}", hits, pairs.size());
        return new Result(hits, pairs.size());
    }

    @Configuration
    static class Startup {
        @Bean
        ApplicationRunner nameFixtureRunner() {
            return args -> evaluate();
        }
    }
}
