package com.warehouse.common.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.server.ResponseStatusException;

class GlobalExceptionHandlerCoverageTest {
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void mapsResponseStatusesToStableErrorCodesAndMessages() {
        Map<Integer, String> knownMappings = Map.of(
                400, "INVALID_REQUEST",
                401, "UNAUTHENTICATED",
                403, "FORBIDDEN",
                404, "RESOURCE_NOT_FOUND",
                409, "RESOURCE_CONFLICT",
                422, "BUSINESS_RULE_VIOLATION",
                500, "INTERNAL_ERROR");
        knownMappings.forEach((status, code) -> {
            var response = handler.handleResponseStatus(
                    new ResponseStatusException(HttpStatusCode.valueOf(status), "expected"));
            assertEquals(status.intValue(), response.getStatusCode().value());
            assertEquals(code, response.getBody().error().code());
            assertEquals("expected", response.getBody().error().message());
        });

        var knownDefault = handler.handleResponseStatus(new ResponseStatusException(HttpStatus.I_AM_A_TEAPOT));
        assertEquals(HttpStatus.I_AM_A_TEAPOT, knownDefault.getStatusCode());
        assertEquals("I_AM_A_TEAPOT", knownDefault.getBody().error().code());
        assertEquals(HttpStatus.I_AM_A_TEAPOT.getReasonPhrase(), knownDefault.getBody().error().message());

        var unknownWithReason = handler.handleResponseStatus(
                new ResponseStatusException(HttpStatusCode.valueOf(599), "custom failure"));
        assertEquals("HTTP_ERROR", unknownWithReason.getBody().error().code());
        assertEquals("custom failure", unknownWithReason.getBody().error().message());

        var unknownWithoutReason = handler.handleResponseStatus(
                new ResponseStatusException(HttpStatusCode.valueOf(599)));
        assertEquals("HTTP_ERROR", unknownWithoutReason.getBody().error().code());
        assertEquals("Request failed", unknownWithoutReason.getBody().error().message());
    }
}
