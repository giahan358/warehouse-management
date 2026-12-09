package com.warehouse.customer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.warehouse.common.enums.ServicePackage;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.customer.model.Customer;
import com.warehouse.customer.service.ContractCapacityGuard;
import com.warehouse.customer.service.RentalBillingService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties={"app.jwt.secret=test-secret-that-is-long-enough-for-hs256","app.google.oauth-enabled=false"})
@EnabledIfSystemProperty(named="mysql.integration.url",matches="jdbc:mysql:.*warehouse_db_test.*")
@Transactional
class RentalBillingIntegrationTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired RentalBillingService rentals;
    Customer customer;
    String email;
    @BeforeEach void seed() {
        // Only the disposable test database. Each test rolls all changes back.
        jdbc.update("UPDATE customer_contracts SET status='CANCELLED'");
        jdbc.update("UPDATE warehouse_zones SET status='ACTIVE',capacity_m3=2000");
        var row=jdbc.queryForMap("SELECT c.id,c.user_id,u.email FROM customers c JOIN users u ON u.id=c.user_id ORDER BY c.id LIMIT 1");
        customer=mock(Customer.class);
        when(customer.getId()).thenReturn(((Number)row.get("id")).longValue());
        when(customer.getUserId()).thenReturn(((Number)row.get("user_id")).longValue());
        when(customer.getServicePackage()).thenReturn(ServicePackage.STANDARD);
        when(customer.getCapacityM3()).thenReturn(new BigDecimal("100"));
        email=(String)row.get("email");
    }
    private Map<String,Object> contract() { return jdbc.queryForMap("SELECT * FROM customer_contracts WHERE customer_id=? ORDER BY id DESC LIMIT 1",customer.getId()); }
    private Long invoice() { return jdbc.queryForObject("SELECT id FROM invoices WHERE rental_contract_id=? ORDER BY id DESC LIMIT 1",Long.class,contract().get("id")); }

    @Test void firstRentalRequiresAgreementAndVerifiedPaymentThenActivatesOnce() {
        rentals.start(customer);
        Long invoice=invoice();
        assertEquals("PENDING_PAYMENT",contract().get("status"));
        assertFalse(rentals.operational(customer.getId()));
        assertThrows(BusinessException.class,()->rentals.ensurePayable(invoice));
        assertEquals(0,new BigDecimal("5400000").compareTo(jdbc.queryForObject("SELECT total_amount FROM invoices WHERE id=?",BigDecimal.class,invoice)));
        rentals.accept(email);
        rentals.ensurePayable(invoice);
        rentals.paid(invoice); // An unpaid invoice must not activate anything.
        assertEquals("PENDING_PAYMENT",contract().get("status"));
        jdbc.update("UPDATE invoices SET status='PAID' WHERE id=?",invoice);
        rentals.paid(invoice);
        assertEquals("ACTIVE",contract().get("status"));
        assertTrue(rentals.operational(customer.getId()));
        Object activation=contract().get("activated_at");
        rentals.paid(invoice);
        assertEquals(activation,contract().get("activated_at"));
        var next=rentals.preview(customer.getId());
        assertEquals(1,next.get("index"));
        assertEquals(LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).plusMonths(1),next.get("periodStart"));
        assertEquals(false,next.get("canIssue"));
        assertEquals("RENTAL_INVOICE_UNAVAILABLE", assertThrows(BusinessException.class,
                () -> rentals.issueNext(customer.getId())).getCode());
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM invoices WHERE rental_contract_id=?",Integer.class,contract().get("id")));
    }

    @Test void issuingNextPeriodOnceBlocksAnotherIssueInTheSameMonth() {
        jdbc.update("UPDATE invoices SET status='CANCELLED' WHERE customer_id=?",customer.getId());
        rentals.start(customer);
        Long firstInvoice=invoice();
        LocalDate anchor=LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).minusMonths(1);
        jdbc.update("UPDATE customer_contracts SET status='ACTIVE',start_date=?,end_date=? WHERE id=?",
                anchor,anchor.plusMonths(12).minusDays(1),contract().get("id"));
        jdbc.update("UPDATE invoices SET status='PAID',period_start=?,period_end=?,created_at=? WHERE id=?",
                anchor,RentalBillingService.cycleEnd(anchor,0),anchor.atStartOfDay(),firstInvoice);
        var next=rentals.preview(customer.getId());
        assertEquals(true,next.get("canIssue"));
        Long issued=rentals.issueNext(customer.getId(),(LocalDate)next.get("periodStart"));
        assertNotEquals(firstInvoice,issued);
        assertEquals(false,rentals.preview(customer.getId()).get("canIssue"));
        assertEquals("RENTAL_INVOICE_UNAVAILABLE",assertThrows(BusinessException.class,
                ()->rentals.issueNext(customer.getId())).getCode());
        assertEquals(2,jdbc.queryForObject("SELECT COUNT(*) FROM invoices WHERE rental_contract_id=?",Integer.class,contract().get("id")));
    }

    @Test void expiredHoldReleasesSpaceAndCanBeReservedAgainWithoutRewritingOldInvoice() {
        rentals.start(customer);
        Long oldInvoice=invoice();
        jdbc.update("UPDATE customer_contracts SET reservation_expires_at=DATE_SUB(CURRENT_TIMESTAMP,INTERVAL 1 HOUR) WHERE id=?",contract().get("id"));
        rentals.expireHolds();
        assertEquals("EXPIRED",contract().get("status"));
        assertEquals("CANCELLED",jdbc.queryForObject("SELECT status FROM invoices WHERE id=?",String.class,oldInvoice));
        rentals.reserveAgain(email);
        assertEquals("PENDING_PAYMENT",contract().get("status"));
        assertNotEquals(oldInvoice,invoice());
        assertEquals("CANCELLED",jdbc.queryForObject("SELECT status FROM invoices WHERE id=?",String.class,oldInvoice));
    }

    @Test void warehouseCommitmentsRespectExactCapacityAndIgnoreExpiredHolds() {
        rentals.start(customer);
        var guard=new ContractCapacityGuard(jdbc);
        LocalDate start=LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        guard.ensureAvailable(new BigDecimal("5900"),start,start.plusMonths(11),null);
        assertEquals("WAREHOUSE_CAPACITY_EXCEEDED",assertThrows(BusinessException.class,()->guard.ensureAvailable(new BigDecimal("5901"),start,start.plusMonths(11),null)).getCode());
        jdbc.update("UPDATE customer_contracts SET reservation_expires_at=DATE_SUB(CURRENT_TIMESTAMP,INTERVAL 1 HOUR) WHERE id=?",contract().get("id"));
        guard.ensureAvailable(new BigDecimal("6000"),start,start.plusMonths(11),null);
    }
}
