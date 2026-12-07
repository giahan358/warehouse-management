package com.warehouse.payment.service;

/** Raised only on the first verified successful VNPay payment transition. */
public record InvoicePaidEvent(Long invoiceId) {}
