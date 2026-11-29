package dev.clearsight.exception;

import org.springframework.http.HttpStatus;

public class ScenarioBusyException extends ApiProblem {

    public ScenarioBusyException() {
        super(HttpStatus.CONFLICT, "SCENARIO_BUSY", "Scenario busy", "Another scenario is still running.", null);
    }
}
