package com.warehouse.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.cors.CorsConfiguration;

class CorsConfigTest {
    private final CorsConfig config = new CorsConfig();

    @Test
    void trimsDeduplicatesAndRegistersExplicitOrigins() {
        var source = config.corsConfigurationSource(
                " https://warehouse.example , , https://warehouse.example, http://localhost:5173 ");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/products");
        CorsConfiguration cors = source.getCorsConfiguration(request);

        assertEquals(
                List.of("https://warehouse.example", "http://localhost:5173"),
                cors.getAllowedOrigins());
        assertEquals(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"), cors.getAllowedMethods());
    }

    @Test
    void rejectsEmptyOriginListsAndOriginsWithUnsupportedSchemesOrPaths() {
        assertThrows(IllegalStateException.class, () -> config.corsConfigurationSource(" , "));
        assertThrows(
                IllegalStateException.class,
                () -> config.corsConfigurationSource("ftp://warehouse.example"));
        assertThrows(
                IllegalStateException.class,
                () -> config.corsConfigurationSource("https://warehouse.example/api"));
    }
}
