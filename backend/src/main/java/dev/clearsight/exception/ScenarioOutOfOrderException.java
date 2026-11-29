package dev.clearsight.exception;

import org.springframework.http.HttpStatus;

public class ScenarioOutOfOrderException extends ApiProblem {

    public ScenarioOutOfOrderException() {
        super(HttpStatus.CONFLICT, "SCENARIO_OUT_OF_ORDER", "Scenario out of order", "Run the scenarios in page order.", null);
    }
}
