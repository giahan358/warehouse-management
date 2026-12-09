package com.warehouse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import com.warehouse.customer.repository.CustomerRepository;
import com.warehouse.inventory.repository.InventoryRepository;
import com.warehouse.outbound.repository.OutboundOrderRepository;
import com.warehouse.product.repository.ProductRepository;
import com.warehouse.user.repository.UserRepository;
import java.util.List;
import java.util.function.IntFunction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties={"app.jwt.secret=test-secret-that-is-long-enough-for-hs256","app.google.oauth-enabled=false"})
@EnabledIfSystemProperty(named="mysql.integration.url",matches="jdbc:mysql:.*warehouse_db_test.*")
@Transactional
class NewestFirstListsIntegrationTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired UserRepository users;
    @Autowired CustomerRepository customers;
    @Autowired ProductRepository products;
    @Autowired InventoryRepository inventory;
    @Autowired OutboundOrderRepository orders;

    // Deliberately make the smallest ID newest. Other records share a timestamp,
    // so pagination must also apply the descending ID tie-breaker consistently.
    private void verifyDates(String table, IntFunction<Long> idAtPage) {
        jdbc.update("UPDATE " + table + " SET created_at='2000-01-01 00:00:00'");
        Long newest=jdbc.queryForObject("SELECT MIN(id) FROM " + table,Long.class);
        jdbc.update("UPDATE " + table + " SET created_at='2099-01-01 00:00:00' WHERE id=?",newest);
        List<Long> expected=jdbc.queryForList("SELECT id FROM " + table + " ORDER BY created_at DESC,id DESC",Long.class);
        for (int page=0;page<expected.size();page++) assertEquals(expected.get(page),idAtPage.apply(page));
    }

    @Test void userPagesKeepNewestFirstIncludingTimestampTies() {
        verifyDates("users",p -> users.searchUsers(null,null,null,null,null,PageRequest.of(p,1)).getContent().getFirst().getId());
    }
    @Test void customerPagesKeepNewestFirst() {
        verifyDates("customers",p -> customers.searchCustomers(null,null,null,null,PageRequest.of(p,1)).getContent().getFirst().getId());
    }
    @Test void productPagesKeepNewestFirst() {
        verifyDates("products",p -> products.searchProducts(null,null,null,null,null,PageRequest.of(p,1)).getContent().getFirst().getId());
    }
    @Test void outboundPagesKeepNewestFirstForAllRolesSharingTheRepository() {
        verifyDates("outbound_orders",p -> orders.searchOrders(null,null,null,null,null,null,PageRequest.of(p,1)).getContent().getFirst().getId());
    }
    @Test void inventoryPagesKeepNewRowsBeforeOlderRows() {
        List<Long> expected=jdbc.queryForList("SELECT id FROM inventory ORDER BY id DESC",Long.class);
        for (int p=0;p<expected.size();p++) assertEquals(expected.get(p),inventory.searchInventory(null,null,null,null,PageRequest.of(p,1)).getContent().getFirst().getInventoryId());
    }
}
