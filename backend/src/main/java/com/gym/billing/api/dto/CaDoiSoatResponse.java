package com.gym.billing.api.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Một ca làm việc ĐÃ ĐÓNG trong màn Đối soát ca của Kế toán: ca nào, lễ tân nào thu, thu bao
 * nhiêu (theo hình thức và theo gói tập), Kế toán đã nhận bao nhiêu và còn thiếu bao nhiêu.
 */
public record CaDoiSoatResponse(
        Long shiftId,
        Long employeeId,
        String employeeCode,
        String employeeName,
        OffsetDateTime openedAt,
        OffsetDateTime closedAt,
        /** Kết quả lễ tân tự đối soát tổng thu lúc đóng ca: CLOSED (khớp) hoặc DISCREPANCY (lệch). */
        String shiftStatus,
        BigDecimal openingBalance,
        BigDecimal expectedCash,
        BigDecimal countedCash,
        BigDecimal difference,
        String differenceReason,
        /** Tổng mọi khoản thu của lễ tân trong ca (mọi hình thức, không gồm tiền đầu ca). */
        BigDecimal totalCollected,
        int paymentCount,
        List<MethodTotal> byMethod,
        /** Thu theo từng gói tập. */
        List<PackageTotal> byPackage,
        /** Tổng số Kế toán đã nhận của ca (cộng mọi lần nhận). */
        BigDecimal totalReceived,
        /** Còn phải nhận = totalCollected - totalReceived. */
        BigDecimal outstanding,
        /** UNCONFIRMED (chưa nhận lần nào) · SHORT (đã nhận nhưng còn thiếu) · FULL (đã nhận đủ). */
        String receiptStatus,
        /** Đã nhận ĐỦ. Ca nhận thiếu vẫn là false — xem {@code receiptStatus}. */
        boolean confirmed,
        /** Thời điểm và người nhận đủ; null khi chưa nhận đủ. */
        OffsetDateTime confirmedAt,
        String confirmedByName,
        /** Mọi lần nhận tiền của ca, cũ trước mới sau, kèm lý do nếu thiếu. */
        List<Receipt> receipts
) {
    /** Tổng thu của một hình thức thanh toán trong ca. */
    public record MethodTotal(String method, BigDecimal amount, int count) {}

    /** Tổng thu của một gói tập trong ca. */
    public record PackageTotal(String packageName, BigDecimal amount, int count) {}

    /** Một lần Kế toán nhận tiền của ca. */
    public record Receipt(Long id, BigDecimal amount, BigDecimal outstandingAfter, String reason,
                          String receivedByName, OffsetDateTime receivedAt) {}
}
