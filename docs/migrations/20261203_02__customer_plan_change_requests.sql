-- Customer-requested mid-contract plan upgrades (no general audit log).
CREATE TABLE IF NOT EXISTS customer_plan_change_requests (
    id BIGINT NOT NULL AUTO_INCREMENT,
    customer_id BIGINT NOT NULL,
    requested_package VARCHAR(20) NOT NULL,
    previous_package VARCHAR(20) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    requested_by BIGINT NOT NULL,
    requested_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    effective_date DATE NULL,
    decided_by BIGINT NULL,
    decided_at DATETIME NULL,
    PRIMARY KEY (id),
    KEY ix_plan_change_status_date (status, effective_date),
    KEY ix_plan_change_customer_status (customer_id, status),
    CONSTRAINT fk_plan_change_customer FOREIGN KEY (customer_id) REFERENCES customers(id),
    CONSTRAINT fk_plan_change_requested_by FOREIGN KEY (requested_by) REFERENCES users(id),
    CONSTRAINT fk_plan_change_decided_by FOREIGN KEY (decided_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
