package com.gym.billing.api.dto;

import com.gym.billing.domain.Payment;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/** Một khoản thu trong chi tiết một ca ở màn Đối soát ca (E6). */
public record PaymentLineResponse(
        Long id,
        String paymentNo,
        String method,
        BigDecimal amount,
        String memberName,
        String registrationCode,
        /** Tên gói tập hội viên mua bằng khoản thu này. */
        String packageName,
        String invoiceNo,
        String receivedByName,
        OffsetDateTime paidAt
) {
    public static PaymentLineResponse from(Payment p) {
        var inv = p.getInvoice();
        return new PaymentLineResponse(
                p.getId(), p.getPaymentNo(), p.getMethod().name(), p.getAmount(),
                p.getMember().getPerson().getFullName(),
                inv.getRegistration().getRegistrationCode(),
                inv.getRegistration().getMembership().getName(),
                inv.getInvoiceNo(),
                p.getReceivedBy() != null ? p.getReceivedBy().getPerson().getFullName() : null,
                p.getPaidAt());
    }
}
