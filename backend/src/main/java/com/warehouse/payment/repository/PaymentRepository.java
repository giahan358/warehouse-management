package com.warehouse.payment.repository;

import com.warehouse.common.enums.PaymentMethod;
import com.warehouse.common.enums.PaymentStatus;
import com.warehouse.payment.model.Payment;
import java.time.LocalDateTime;
import java.math.BigDecimal;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentRepository extends JpaRepository<Payment, Long> {
    Optional<Payment> findByVnpTxnRef(String vnpTxnRef);

    @Query(value = "SELECT * FROM payments WHERE id = :id FOR UPDATE", nativeQuery = true)
    Optional<Payment> findLockedById(@Param("id") Long id);

    @Query(value = "SELECT * FROM payments WHERE vnp_txn_ref = :txnRef FOR UPDATE", nativeQuery = true)
    Optional<Payment> findLockedByVnpTxnRef(@Param("txnRef") String txnRef);

    java.util.List<Payment> findByInvoiceIdOrderByIdDesc(Long invoiceId);

    boolean existsByInvoiceIdAndPaymentMethodAndStatus(Long invoiceId, PaymentMethod method, PaymentStatus status);

    boolean existsByInvoiceIdAndStatus(Long invoiceId, PaymentStatus status);

    @Query(value = """
            SELECT * FROM payments
            WHERE invoice_id = :invoiceId
              AND payment_method = :method
              AND status = :status
            ORDER BY id
            FOR UPDATE
            """, nativeQuery = true)
    java.util.List<Payment> findLockedByInvoiceIdAndPaymentMethodAndStatus(
            @Param("invoiceId") Long invoiceId,
            @Param("method") String method,
            @Param("status") String status);

    @Query("select coalesce(sum(p.amount), 0) from Payment p where p.transactionRef = :transactionRef "
            + "and p.paymentMethod = :method and p.status = :status")
    BigDecimal sumByTransactionRefAndPaymentMethodAndStatus(
            @Param("transactionRef") String transactionRef,
            @Param("method") PaymentMethod method,
            @Param("status") PaymentStatus status);

    @Query("select p from Payment p join Invoice i on i.id = p.invoiceId "
            + "where (:method is null or p.paymentMethod = :method) "
            + "and (:status is null or p.status = :status) "
            + "and (:invoiceId is null or p.invoiceId = :invoiceId) "
            + "and (:fromDate is null or p.paidAt >= :fromDate) "
            + "and (:toDate is null or p.paidAt < :toDate) "
            + "and (:customerId is null or i.customerId = :customerId) "
            + "order by p.id desc")
    Page<Payment> searchPayments(@Param("method") PaymentMethod method,
            @Param("status") PaymentStatus status, @Param("invoiceId") Long invoiceId,
            @Param("fromDate") LocalDateTime fromDate, @Param("toDate") LocalDateTime toDate,
            @Param("customerId") Long customerId, Pageable pageable);
}
