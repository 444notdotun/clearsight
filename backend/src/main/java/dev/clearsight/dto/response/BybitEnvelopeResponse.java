package dev.clearsight.dto.response;

import java.util.Map;

import com.fasterxml.jackson.annotation.JsonProperty;

public record BybitEnvelopeResponse(
        @JsonProperty("ret_code") int retCode,
        @JsonProperty("ret_msg") String retMsg,
        Object result,
        @JsonProperty("ext_code") String extCode,
        @JsonProperty("ext_info") Map<String, Object> extInfo,
        @JsonProperty("time_now") String timeNow) {
}
