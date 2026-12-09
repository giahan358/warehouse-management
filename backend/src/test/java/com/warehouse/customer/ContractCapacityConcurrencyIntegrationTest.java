package com.warehouse.customer;

import static org.junit.jupiter.api.Assertions.*;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.customer.service.ContractCapacityGuard;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(properties={"app.jwt.secret=test-secret-that-is-long-enough-for-hs256","app.google.oauth-enabled=false"})
@EnabledIfSystemProperty(named="mysql.integration.url",matches="jdbc:mysql:.*warehouse_db_test.*")
class ContractCapacityConcurrencyIntegrationTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager manager;
    @Test void simultaneousBookingsCannotBothClaimTheLastSpace() throws Exception {
        var owner=jdbc.queryForMap("SELECT id,user_id FROM customers ORDER BY id LIMIT 1");
        String prefix="CAP-"+UUID.randomUUID().toString().substring(0,12);
        var start=LocalDate.of(2090,1,1); var end=start.plusMonths(12).minusDays(1);
        var gate=new CyclicBarrier(2);
        var executor=Executors.newFixedThreadPool(2);
        try {
            Callable<String> task=()-> {
                gate.await(10,TimeUnit.SECONDS);
                try {
                    new TransactionTemplate(manager).execute(status->{
                        new ContractCapacityGuard(jdbc).ensureAvailable(new BigDecimal("4000"),start,end,null);
                        jdbc.update("INSERT INTO customer_contracts(customer_id,contract_code,service_package,capacity_m3,start_date,end_date,status,created_by) VALUES(?,?,'ENTERPRISE',4000,?,?,'ACTIVE',?)",
                                owner.get("id"),prefix+UUID.randomUUID().toString().substring(0,6),start,end,owner.get("user_id"));
                        return null;
                    });
                    return "OK";
                } catch(BusinessException full) {
                    assertEquals("WAREHOUSE_CAPACITY_EXCEEDED",full.getCode()); return "FULL";
                }
            };
            var first=executor.submit(task); var second=executor.submit(task);
            var results=List.of(first.get(20,TimeUnit.SECONDS),second.get(20,TimeUnit.SECONDS)).stream().sorted().toList();
            assertEquals(List.of("FULL","OK"),results);
        } finally {
            executor.shutdownNow(); executor.awaitTermination(5,TimeUnit.SECONDS);
            jdbc.update("DELETE FROM customer_contracts WHERE contract_code LIKE ?",prefix+"%");
        }
    }
}
