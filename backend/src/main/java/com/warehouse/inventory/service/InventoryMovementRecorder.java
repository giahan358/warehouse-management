package com.warehouse.inventory.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class InventoryMovementRecorder {
    private final JdbcTemplate jdbc;
    public InventoryMovementRecorder(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public void record(Long customerId, Long productId, Long inventoryId, String type,
            BigDecimal delta, BigDecimal before, BigDecimal after, String from, String to,
            String referenceType, Long referenceId, Long actorUserId, String note) {
        jdbc.update("""
                INSERT INTO inventory_movements
                  (customer_id,product_id,inventory_id,movement_type,quantity_delta,quantity_before,quantity_after,
                   location_from,location_to,reference_type,reference_id,actor_user_id,note,occurred_at)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """, customerId,productId,inventoryId,type,delta,before,after,from,to,referenceType,referenceId,
                actorUserId,note,LocalDateTime.now());
    }
}
