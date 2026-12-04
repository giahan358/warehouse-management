package com.warehouse.vehicle.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.warehouse.common.exception.BusinessException;
import com.warehouse.vehicle.dto.VehicleRequest;
import com.warehouse.vehicle.dto.VehicleResponse;
import com.warehouse.vehicle.dto.VehicleStatusRequest;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class VehicleServiceTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final VehicleService service = new VehicleService(jdbc);
    private final VehicleRequest request = new VehicleRequest(" 51c-12345 ", " Truck ", " GHN ", new BigDecimal("2.5"));

    @BeforeEach
    void mapDatabaseRows() throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getLong("id")).thenReturn(7L);
        when(rs.getString("plate_number")).thenReturn("51C-12345");
        when(rs.getString("vehicle_type")).thenReturn("Truck");
        when(rs.getString("carrier_name")).thenReturn("GHN");
        when(rs.getBigDecimal("capacity_tons")).thenReturn(new BigDecimal("2.5"));
        when(rs.getString("status")).thenReturn("ACTIVE");
        when(jdbc.query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<VehicleResponse>>any(), any(Object[].class)))
                .thenAnswer(invocation -> {
                    RowMapper<VehicleResponse> mapper = invocation.getArgument(1);
                    return List.of(mapper.mapRow(rs, 0));
                });
    }

    @Test
    void listNormalizesSearchAndMapsVehicleDetails() {
        var rows = service.list(true, " GHN ");
        assertEquals(new VehicleResponse(7L, "51C-12345", "Truck", "GHN", new BigDecimal("2.5"), "ACTIVE"), rows.getFirst());
        verify(jdbc).query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<VehicleResponse>>any(),
                eq(true), eq("ghn"), eq("ghn"), eq("ghn"), eq("ghn"));
    }

    @Test
    void listAcceptsMissingAndBlankFilters() {
        assertEquals(1, service.list(null, null).size());
        assertEquals(1, service.list(false, "   ").size());
        verify(jdbc, times(2)).query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<VehicleResponse>>any(),
                eq(false), isNull(), isNull(), isNull(), isNull());
    }

    @Test
    void activeVehicleMustExistAndBeActive() {
        assertEquals("51C-12345", service.getActive(7L).plateNumber());
        verify(jdbc).query(contains("AND status = 'ACTIVE'"), org.mockito.ArgumentMatchers.<RowMapper<VehicleResponse>>any(), eq(7L));
        doReturn(List.of()).when(jdbc).query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<VehicleResponse>>any(), any(Object[].class));
        assertEquals("VEHICLE_UNAVAILABLE", assertThrows(BusinessException.class, () -> service.getActive(7L)).getCode());
    }

    @Test
    void createTrimsDetailsAndNormalizesPlateBeforeSaving() {
        when(jdbc.queryForObject(contains("WHERE plate_number"), eq(Long.class), eq("51C-12345"))).thenReturn(7L);
        assertEquals(7L, service.create(request).id());
        verify(jdbc).update(startsWith("INSERT INTO transport_vehicles"), eq("51C-12345"), eq("Truck"), eq("GHN"), eq(new BigDecimal("2.5")));
    }

    @Test
    void updateKeepsIdentityAndNormalizesDetails() {
        assertEquals(7L, service.update(7L, request).id());
        verify(jdbc).update(startsWith("UPDATE transport_vehicles SET plate_number"), eq("51C-12345"), eq("Truck"), eq("GHN"), eq(new BigDecimal("2.5")), eq(7L));
    }

    @Test
    void duplicatePlatesHaveBusinessErrorsOnCreateAndUpdate() {
        when(jdbc.update(startsWith("INSERT INTO transport_vehicles"), any(Object[].class)))
                .thenThrow(new DuplicateKeyException("duplicate"));
        when(jdbc.update(startsWith("UPDATE transport_vehicles SET plate_number"), any(Object[].class)))
                .thenThrow(new DuplicateKeyException("duplicate"));
        assertEquals("VEHICLE_PLATE_EXISTS", assertThrows(BusinessException.class, () -> service.create(request)).getCode());
        assertEquals("VEHICLE_PLATE_EXISTS", assertThrows(BusinessException.class, () -> service.update(7L, request)).getCode());
    }

    @Test
    void missingVehicleCannotBeEditedOrDisabled() {
        doReturn(List.of()).when(jdbc).query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<VehicleResponse>>any(), any(Object[].class));
        assertEquals("VEHICLE_NOT_FOUND", assertThrows(BusinessException.class, () -> service.update(99L, request)).getCode());
        assertEquals("VEHICLE_NOT_FOUND", assertThrows(BusinessException.class, () -> service.setStatus(99L, new VehicleStatusRequest("INACTIVE"))).getCode());
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void cannotDisableVehicleAssignedToAnOpenReceipt() {
        when(jdbc.queryForObject(contains("COUNT(*)"), eq(Integer.class), eq(7L))).thenReturn(2);
        assertEquals("VEHICLE_HAS_ACTIVE_RECEIPTS", assertThrows(BusinessException.class,
                () -> service.setStatus(7L, new VehicleStatusRequest("INACTIVE"))).getCode());
        verify(jdbc, never()).update(startsWith("UPDATE transport_vehicles SET status"), any(Object[].class));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = 0)
    void canDisableVehicleWithoutOpenReceipts(Integer count) {
        when(jdbc.queryForObject(contains("COUNT(*)"), eq(Integer.class), eq(7L))).thenReturn(count);
        service.setStatus(7L, new VehicleStatusRequest("INACTIVE"));
        verify(jdbc).update(startsWith("UPDATE transport_vehicles SET status"), eq("INACTIVE"), eq(7L));
    }

    @Test
    void activationDoesNotRequireAnOpenReceiptCheck() {
        service.setStatus(7L, new VehicleStatusRequest("ACTIVE"));
        verify(jdbc, never()).queryForObject(contains("COUNT(*)"), eq(Integer.class), anyLong());
        verify(jdbc).update(startsWith("UPDATE transport_vehicles SET status"), eq("ACTIVE"), eq(7L));
    }
}
