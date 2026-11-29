package dev.clearsight.exception;

import org.springframework.http.HttpStatus;

public class ScenarioAlreadyRunException extends ApiProblem {

    public ScenarioAlreadyRunException() {
        super(HttpStatus.CONFLICT, "SCENARIO_ALREADY_RUN", "Scenario already run", "This scenario already ran in this sandbox.", null);
    }
}
