package com.warehouse.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.access.AccessDeniedException;
import tools.jackson.databind.ObjectMapper;

class ApiSecurityHandlersTest {
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void unauthenticatedRequestReturnsApiJsonAndUnauthorizedStatus() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        ApiAuthenticationEntryPoint entryPoint = new ApiAuthenticationEntryPoint(objectMapper);

        entryPoint.commence(
                new MockHttpServletRequest(),
                response,
                new BadCredentialsException("bad credentials"));

        assertEquals(HttpStatus.UNAUTHORIZED.value(), response.getStatus());
        assertTrue(response.getContentType().startsWith(MediaType.APPLICATION_JSON_VALUE));
        assertTrue(response.getContentAsString().contains("UNAUTHENTICATED"));
    }

    @Test
    void lockedAccountUsesForbiddenStatusAndAccountLockedError() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        ApiAuthenticationEntryPoint entryPoint = new ApiAuthenticationEntryPoint(objectMapper);

        entryPoint.commence(
                new MockHttpServletRequest(),
                response,
                new AccountLockedAuthenticationException());

        assertEquals(HttpStatus.FORBIDDEN.value(), response.getStatus());
        assertTrue(response.getContentAsString().contains("ACCOUNT_LOCKED"));
    }

    @Test
    void accessDeniedHandlerReturnsForbiddenApiJson() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        ApiAccessDeniedHandler handler = new ApiAccessDeniedHandler(objectMapper);

        handler.handle(
                new MockHttpServletRequest(),
                response,
                new AccessDeniedException("forbidden"));

        assertEquals(HttpStatus.FORBIDDEN.value(), response.getStatus());
        assertTrue(response.getHeader(HttpHeaders.CONTENT_TYPE).startsWith(MediaType.APPLICATION_JSON_VALUE));
        assertTrue(response.getContentAsString().contains("FORBIDDEN"));
    }
}
