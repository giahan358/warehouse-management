package com.warehouse.customer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;

import com.warehouse.common.enums.UserRole;
import com.warehouse.security.SessionPrincipal;
import com.warehouse.customer.service.ServicePlanService;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {"app.jwt.secret=test-secret-that-is-long-enough-for-hs256", "app.google.oauth-enabled=false"})
@AutoConfigureMockMvc
@EnabledIfSystemProperty(named = "mysql.integration.url", matches = "jdbc:mysql:.*warehouse_db_test.*")
class ServicePlanIntegrationTest {
    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ServicePlanService servicePlans;
    @Autowired private com.warehouse.dashboard.repository.DashboardRepository dashboard;
    @Autowired private com.warehouse.product.repository.ProductRepository products;

    @Test
    @org.springframework.transaction.annotation.Transactional
    void productProjectionLocksDimensionsForStockAndActiveReceipts() {
        // Product 1 is part of the database snapshot used by these integration tests.
        org.junit.jupiter.api.Assertions.assertTrue(com.warehouse.product.dto.ProductResponse.from(
                products.findProductViewById(1L).orElseThrow()).dimensionsLocked());
        jdbc.update("UPDATE inventory SET quantity=0,allocated_quantity=0 WHERE product_id=1");
        jdbc.update("UPDATE inbound_receipts r JOIN inbound_receipt_items i ON i.receipt_id=r.id SET r.status='CANCELLED' WHERE i.product_id=1");
        jdbc.update("UPDATE outbound_orders o JOIN outbound_order_items i ON i.order_id=o.id SET o.status='CANCELLED' WHERE i.product_id=1");
        org.junit.jupiter.api.Assertions.assertFalse(com.warehouse.product.dto.ProductResponse.from(
                products.findProductViewById(1L).orElseThrow()).dimensionsLocked());
    }

    @Test
    @org.springframework.transaction.annotation.Transactional
    void warehouseCapacityComesFromZonesRatherThanCustomerPackages() {
        var now = java.time.LocalDateTime.now();
        jdbc.update("UPDATE warehouse_zones SET status='ACTIVE' WHERE zone_code='A'");
        var expected = jdbc.queryForObject("SELECT COALESCE(SUM(capacity_m3),0) FROM warehouse_zones WHERE status='ACTIVE'",BigDecimal.class);
        jdbc.update("UPDATE customers SET capacity_m3=999999");
        assertEquals(0,expected.compareTo(dashboard.getAdminOverview(now,now.plusDays(1),now,now.plusMonths(1)).capacityM3()));
        jdbc.update("UPDATE warehouse_zones SET capacity_m3=capacity_m3+100 WHERE zone_code='A'");
        var after = dashboard.getAdminOverview(now,now.plusDays(1),now,now.plusMonths(1));
        assertEquals(0,expected.add(new BigDecimal("100")).compareTo(after.capacityM3()));
    }

    @Test
    void defaultPricesAreFiftyThousandPerCubicMetreAndMigrationCanBeReapplied() throws Exception {
        try (var connection = jdbc.getDataSource().getConnection()) {
            var migration = new org.springframework.core.io.support.EncodedResource(
                    new org.springframework.core.io.FileSystemResource("../docs/migrations/20261203_01__monthly_service_plan_prices.sql"), "UTF-8");
            org.springframework.jdbc.datasource.init.ScriptUtils.executeSqlScript(connection, migration);
            org.springframework.jdbc.datasource.init.ScriptUtils.executeSqlScript(connection, migration);
        }
        var plans = servicePlans.list();
        assertEquals(3, plans.size());
        for (var plan : plans) {
            assertEquals(0, plan.monthlyFee().unitPrice().compareTo(plan.capacityM3().multiply(new BigDecimal("50000"))));
            assertEquals("tháng", plan.monthlyFee().unit());
        }
        assertEquals(3, jdbc.queryForObject("SELECT COUNT(*) FROM service_tariffs WHERE code IN ('PLAN-STANDARD-MONTH-50K','PLAN-PRO-MONTH-50K','PLAN-ENTERPRISE-MONTH-50K')", Integer.class));
    }

    @Test
    void catalogueIsPublicWhileSubscriptionAndBillingRemainProtected() throws Exception {
        mvc.perform(get("/api/v1/service-plans")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/service-plans/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/service-plans/billing/1").param("date", "2026-12-01")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/service-plans").with(authentication(auth("staff@example.test", UserRole.WAREHOUSE_STAFF))))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/service-plans/me").with(authentication(auth("staff@example.test", UserRole.WAREHOUSE_STAFF))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/service-plans").with(authentication(auth("owner@example.test", UserRole.CUSTOMER))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[1].code").value("PRO"))
                .andExpect(jsonPath("$.data[1].capacityM3").value(500));
    }

    @Test
    void selfRegistrationPersistsSelectedPlanServerCapacityAndContract() throws Exception {
        String email = "plan-" + UUID.randomUUID() + "@example.test";
        jdbc.update("INSERT INTO users(full_name,email,login_method,role,status,created_at) VALUES(?,?,'EMAIL','CUSTOMER','ACTIVE',NOW())", "Plan test", email);
        Long userId = jdbc.queryForObject("SELECT id FROM users WHERE email=?", Long.class, email);
        try {
            mvc.perform(post("/api/v1/customers/me").with(authentication(auth(email, UserRole.CUSTOMER)))
                    .contentType(MediaType.APPLICATION_JSON).content("""
                        {"businessName":"Plan test","phone":"0900000000","address":"Test address",
                        "taxCode":"0314892019","servicePackage":"PRO","capacityM3":999999,"unitPrice":1}
                        """))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.data.servicePackage").value("PRO"))
                    .andExpect(jsonPath("$.data.capacityM3").value(500));
            assertEquals(1, jdbc.queryForObject("""
                    SELECT COUNT(*) FROM customer_contracts co JOIN customers c ON c.id=co.customer_id
                    WHERE c.user_id=? AND co.service_package='PRO' AND co.capacity_m3=500
                      AND co.end_date=DATE_SUB(DATE_ADD(co.start_date,INTERVAL 12 MONTH),INTERVAL 1 DAY)
                    """, Integer.class, userId));
            mvc.perform(get("/api/v1/service-plans/me").with(authentication(auth(email, UserRole.CUSTOMER))))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.plan.code").value("PRO"))
                    .andExpect(jsonPath("$.data.startDate").isEmpty()).andExpect(jsonPath("$.data.endDate").isEmpty());
        } finally {
            jdbc.update("DELETE ii FROM invoice_items ii JOIN invoices i ON i.id=ii.invoice_id JOIN customers c ON c.id=i.customer_id WHERE c.user_id=?",userId);
            jdbc.update("DELETE i FROM invoices i JOIN customers c ON c.id=i.customer_id WHERE c.user_id=?",userId);
            jdbc.update("DELETE co FROM customer_contracts co JOIN customers c ON c.id=co.customer_id WHERE c.user_id=?", userId);
            jdbc.update("DELETE FROM customers WHERE user_id=?", userId);
            jdbc.update("DELETE FROM users WHERE id=?", userId);
        }
    }

    private UsernamePasswordAuthenticationToken auth(String email, UserRole role) {
        return UsernamePasswordAuthenticationToken.authenticated(new SessionPrincipal(email, role), null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role.name())));
    }

    @Test
    @org.springframework.transaction.annotation.Transactional
    void renewalChecksDebtAndKeepsCurrentPackageUntilNextTerm() {
        String email = "renew-" + UUID.randomUUID() + "@example.test";
        jdbc.update("INSERT INTO users(full_name,email,login_method,role,status,created_at) VALUES(?,?,'EMAIL','CUSTOMER','ACTIVE',NOW())", "Renewal test", email);
        Long userId=jdbc.queryForObject("SELECT id FROM users WHERE email=?",Long.class,email);
        jdbc.update("INSERT INTO customers(user_id,customer_code,business_name,phone,address,service_package,capacity_m3,created_at) VALUES(?,?,'Renewal test','0900000000','Test','STANDARD',100,NOW())",userId,"T-"+UUID.randomUUID().toString().substring(0,12));
        Long customerId=jdbc.queryForObject("SELECT id FROM customers WHERE user_id=?",Long.class,userId);
        var today=java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        var start=today.minusMonths(11);
        var end=start.plusMonths(12).minusDays(1);
        jdbc.update("INSERT INTO customer_contracts(customer_id,contract_code,service_package,capacity_m3,start_date,end_date,status,created_by) VALUES(?,?,'STANDARD',100,?,?,'ACTIVE',?)",customerId,"HD-"+UUID.randomUUID(),start,end,userId);
        Long contractId=jdbc.queryForObject("SELECT id FROM customer_contracts WHERE customer_id=?",Long.class,customerId);
        var workflow=new com.warehouse.customer.service.CustomerWorkflowService(jdbc);
        jdbc.update("INSERT INTO invoices(invoice_code,customer_id,description,amount,vat_rate,vat_amount,total_amount,status,created_at) VALUES(?,?,'Debt',100,0,0,100,'UNPAID',NOW())","TEST-"+UUID.randomUUID(),customerId);
        assertEquals("OUTSTANDING_INVOICE_BALANCE",org.junit.jupiter.api.Assertions.assertThrows(
                com.warehouse.common.exception.BusinessException.class,
                ()->workflow.renew(customerId,contractId,java.util.Map.of(),email)).getCode());
        jdbc.update("UPDATE invoices SET status='CANCELLED' WHERE customer_id=?",customerId);
        var renewed=workflow.renew(customerId,contractId,java.util.Map.of("servicePackage","PRO","months",6),email);
        assertEquals(java.sql.Date.valueOf(end.plusDays(1)),renewed.get("start_date"));
        assertEquals(java.sql.Date.valueOf(end.plusDays(1).plusMonths(12).minusDays(1)),renewed.get("end_date"));
        assertEquals("STANDARD",jdbc.queryForObject("SELECT service_package FROM customers WHERE id=?",String.class,customerId));
        org.junit.jupiter.api.Assertions.assertThrows(com.warehouse.common.exception.BusinessException.class,
                ()->workflow.renew(customerId,contractId,java.util.Map.of(),email));
    }
}
