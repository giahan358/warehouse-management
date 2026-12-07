-- Normalize outbound collection instructions only; invoice payments are unchanged.
UPDATE outbound_orders
SET payment_method = 'NO_COLLECTION'
WHERE id > 0 AND cod_amount = 0
  AND (payment_method IN ('VNPAY', 'PAID_EXTERNALLY', 'NO_CHARGE')
       OR (carrier = 'SELF_PICKUP' AND payment_method IS NULL));
