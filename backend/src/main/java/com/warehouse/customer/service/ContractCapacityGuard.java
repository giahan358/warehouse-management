package com.warehouse.customer.service;

import com.warehouse.common.exception.BusinessException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.TreeMap;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

/** All contract writers acquire the same lock before checking temporal commitments. */
public final class ContractCapacityGuard {
    private final JdbcTemplate jdbc;
    public ContractCapacityGuard(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public void ensureAvailable(BigDecimal capacity, LocalDate start, LocalDate end, Long excludedId) {
        jdbc.queryForObject("SELECT id FROM warehouse_capacity_lock WHERE id=1 FOR UPDATE", Long.class);
        BigDecimal total = jdbc.queryForObject(
                "SELECT COALESCE(SUM(capacity_m3),0) FROM warehouse_zones WHERE status='ACTIVE'", BigDecimal.class);
        var contracts = jdbc.queryForList("""
                SELECT id,capacity_m3,start_date,end_date FROM customer_contracts
                WHERE (status='ACTIVE' OR (status='PENDING_PAYMENT' AND reservation_expires_at>?))
                  AND start_date<=? AND end_date>=? AND (? IS NULL OR id<>?) FOR UPDATE
                """, java.time.LocalDateTime.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")), end, start, excludedId, excludedId);
        var events = new TreeMap<LocalDate, BigDecimal>();
        events.put(start, capacity);
        for (var row : contracts) {
            LocalDate from = date(row.get("start_date")), to = date(row.get("end_date"));
            BigDecimal amount = (BigDecimal) row.get("capacity_m3");
            events.merge(from.isBefore(start) ? start : from, amount, BigDecimal::add);
            if (to.isBefore(end)) events.merge(to.plusDays(1), amount.negate(), BigDecimal::add);
        }
        BigDecimal committed = BigDecimal.ZERO;
        for (var event : events.entrySet()) {
            committed = committed.add(event.getValue());
            if (committed.compareTo(total == null ? BigDecimal.ZERO : total) > 0)
                throw new BusinessException(HttpStatus.CONFLICT, "WAREHOUSE_CAPACITY_EXCEEDED",
                        "Kho không còn đủ dung tích cho gói thuê trong thời hạn hợp đồng. Vui lòng chọn gói nhỏ hơn hoặc liên hệ kho.");
        }
    }

    static LocalDate date(Object value) {
        return value instanceof java.sql.Date d ? d.toLocalDate() : LocalDate.parse(value.toString());
    }
}
