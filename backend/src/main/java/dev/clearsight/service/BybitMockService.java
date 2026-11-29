package dev.clearsight.service;

import com.fasterxml.jackson.databind.JsonNode;

import dev.clearsight.dto.response.BybitEnvelopeResponse;
import jakarta.servlet.http.HttpServletRequest;

public interface BybitMockService {
    BybitEnvelopeResponse list(HttpServletRequest request);

    BybitEnvelopeResponse info(HttpServletRequest request, JsonNode body);

    BybitEnvelopeResponse finish(HttpServletRequest request, JsonNode body);

    BybitEnvelopeResponse message(HttpServletRequest request, JsonNode body);
}
