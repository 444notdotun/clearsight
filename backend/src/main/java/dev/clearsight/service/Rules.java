package dev.clearsight.service;

import dev.clearsight.service.impl.RulesEngine;

public interface Rules {
    RulesEngine.Verdict evaluate(RulesEngine.Input input);
}
