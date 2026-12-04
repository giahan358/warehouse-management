package com.warehouse.customer.service;

import com.warehouse.common.enums.ServicePackage;
import java.time.LocalDate;
import org.springframework.jdbc.core.JdbcTemplate;

public final class BillingPackageResolver {
    private BillingPackageResolver() {}
    public static ServicePackage resolve(JdbcTemplate jdbc, Long customerId, LocalDate date, ServicePackage fallback) {
        if (jdbc == null || date == null) return fallback;
        var contracts = jdbc.queryForList("""
                SELECT service_package,start_date FROM customer_contracts
                WHERE customer_id=? AND start_date<=? AND end_date>=? AND status IN ('ACTIVE','RENEWED')
                ORDER BY start_date DESC,id DESC LIMIT 1
                """, customerId, date, date);
        if (contracts.isEmpty()) return fallback;
        Object start = contracts.getFirst().get("start_date");
        var changes = jdbc.queryForList("""
                SELECT previous_package FROM customer_plan_change_requests
                WHERE customer_id=? AND status IN ('APPROVED','APPLIED') AND effective_date>? AND effective_date>=? AND previous_package IS NOT NULL
                ORDER BY effective_date,id LIMIT 1
                """, customerId, date, start);
        if (!changes.isEmpty()) return ServicePackage.valueOf(changes.getFirst().get("previous_package").toString());
        var applied = jdbc.queryForList("""
                SELECT requested_package FROM customer_plan_change_requests
                WHERE customer_id=? AND status IN ('APPROVED','APPLIED') AND effective_date<=? AND effective_date>=?
                ORDER BY effective_date DESC,id DESC LIMIT 1
                """, customerId, date, start);
        return ServicePackage.valueOf((applied.isEmpty() ? contracts.getFirst().get("service_package")
                : applied.getFirst().get("requested_package")).toString());
    }
}
