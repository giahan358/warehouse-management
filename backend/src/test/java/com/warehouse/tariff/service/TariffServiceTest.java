package com.warehouse.tariff.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.warehouse.common.exception.BusinessException;
import com.warehouse.tariff.dto.TariffRequest;
import com.warehouse.tariff.dto.TariffStatusRequest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;

class TariffServiceTest {
    private static final LocalDate START = LocalDate.of(2026, 12, 1);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final TariffService service = new TariffService(jdbc);

    @Test
    void listPreservesFiltersAndCalculatesPagination() {
        var rows = List.<Map<String, Object>>of(Map.of("id", 9L));
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class))).thenReturn(21L);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(rows);

        var page = service.list("STORAGE", "STANDARD", "ACTIVE", START, 1, 10);

        assertEquals(rows, page.content());
        assertEquals(21, page.totalElements());
        assertEquals(3, page.totalPages());
        assertEquals(1, page.page());
        assertEquals(10, page.size());
        verify(jdbc).queryForList(anyString(), eq("STORAGE"), eq("STORAGE"), eq("STANDARD"),
                eq("STANDARD"), eq("ACTIVE"), eq("ACTIVE"), eq(START), eq(START), eq(10), eq(10));
    }

    @Test
    void emptyListUsesCurrentDateWhenNoEffectiveDateIsSupplied() {
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class))).thenReturn(null);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());

        var page = service.list(null, null, null, null, 0, 100);

        assertEquals(List.of(), page.content());
        assertEquals(0, page.totalElements());
        assertEquals(0, page.totalPages());
    }

    @ParameterizedTest
    @CsvSource({"-1,10", "0,0", "0,101"})
    void rejectsInvalidPaginationBeforeReadingTariffs(int page, int size) {
        var error = assertThrows(BusinessException.class,
                () -> service.list(null, null, null, START, page, size));

        assertEquals("INVALID_PAGE", error.getCode());
        verifyNoInteractions(jdbc);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  ", " STANDARD "})
    void createNormalizesFieldsAndPreservesTheAgreedPrice(String servicePackage) {
        var saved = Map.<String, Object>of("id", 9L, "unit_price", new BigDecimal("10000.00"));
        when(jdbc.queryForObject(anyString(), eq(Long.class), eq("STORAGE-M3"))).thenReturn(9L);
        when(jdbc.queryForList(anyString(), eq(9L))).thenReturn(List.of(saved));
        var request = request(servicePackage, null);

        assertEquals(saved, service.create(request, "admin@example.com"));

        String expectedPackage = servicePackage == null || servicePackage.isBlank() ? null : "STANDARD";
        verify(jdbc).update(anyString(), eq("STORAGE-M3"), eq("Storage fee"), eq("STORAGE"),
                eq(expectedPackage), eq("m3/day"), eq(new BigDecimal("10000.00")),
                eq(START), eq((LocalDate) null), eq("admin@example.com"));
    }

    @Test
    void createRejectsAnEndDateBeforeTheStartWithoutWriting() {
        var error = assertThrows(BusinessException.class,
                () -> service.create(request(null, START.minusDays(1)), "admin@example.com"));

        assertEquals("INVALID_TARIFF_PERIOD", error.getCode());
        verifyNoInteractions(jdbc);
    }

    @Test
    void usedTariffCannotBeEditedBecauseExistingInvoicesMustKeepTheirPrice() {
        when(jdbc.queryForList(anyString(), eq(9L))).thenReturn(List.of(Map.of("id", 9L)));
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(9L))).thenReturn(1);

        var error = assertThrows(BusinessException.class,
                () -> service.update(9L, request("STANDARD", START.plusDays(30))));

        assertEquals("TARIFF_ALREADY_USED", error.getCode());
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = 0)
    void unusedTariffCanBeUpdatedWithAnInclusiveEffectivePeriod(Integer invoiceCount) {
        var saved = Map.<String, Object>of("id", 9L, "name", "Storage fee");
        when(jdbc.queryForList(anyString(), eq(9L))).thenReturn(List.of(saved));
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(9L))).thenReturn(invoiceCount);

        assertEquals(saved, service.update(9L, request(" STANDARD ", START)));

        verify(jdbc).update(anyString(), eq("STORAGE-M3"), eq("Storage fee"), eq("STORAGE"),
                eq("STANDARD"), eq("m3/day"), eq(new BigDecimal("10000.00")),
                eq(START), eq(START), eq(9L));
    }

    @Test
    void missingTariffCannotBeReadOrUpdated() {
        when(jdbc.queryForList(anyString(), eq(9L))).thenReturn(List.of());

        assertEquals("TARIFF_NOT_FOUND", assertThrows(BusinessException.class, () -> service.get(9L)).getCode());
        assertEquals("TARIFF_NOT_FOUND", assertThrows(BusinessException.class,
                () -> service.update(9L, request(null, null))).getCode());
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void changingStatusReturnsThePersistedTariff() {
        var before = Map.<String, Object>of("id", 9L, "status", "ACTIVE");
        var after = Map.<String, Object>of("id", 9L, "status", "INACTIVE");
        when(jdbc.queryForList(anyString(), eq(9L))).thenReturn(List.of(before), List.of(after));

        assertEquals(after, service.status(9L, new TariffStatusRequest("INACTIVE")));

        verify(jdbc).update(anyString(), eq("INACTIVE"), eq(9L));
    }

    private TariffRequest request(String servicePackage, LocalDate end) {
        return new TariffRequest(" storage-m3 ", " Storage fee ", " storage ", servicePackage,
                " m3/day ", new BigDecimal("10000.00"), START, end);
    }
}
