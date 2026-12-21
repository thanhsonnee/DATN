package com.gym.billing.api.dto;

import com.gym.billing.domain.Payment;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record PaymentResponse(
        Long id,
        String paymentNo,
        Long invoiceId,
        String method,
        BigDecimal amount,
        String status,
        Long cashShiftId,
        OffsetDateTime paidAt
) {
    public static PaymentResponse from(Payment p) {
        return new PaymentResponse(
                p.getId(), p.getPaymentNo(), p.getInvoice().getId(),
                p.getMethod().name(), p.getAmount(),
                p.getStatus().name(),
                p.getCashShift() == null ? null : p.getCashShift().getId(),
                p.getPaidAt());
    }
}
