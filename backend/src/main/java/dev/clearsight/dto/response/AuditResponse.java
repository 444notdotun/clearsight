package dev.clearsight.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record AuditResponse(boolean valid, int entries, String headHash, Long firstBadSeq) {
}
