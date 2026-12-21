package com.gym.billing.api.dto;

import java.math.BigDecimal;

/**
 * Kế toán xác nhận nhận tiền của một ca. Body có thể bỏ trống: coi như nhận ĐỦ phần còn lại.
 * Nhận thiếu thì {@code receivedAmount} nhỏ hơn số còn phải nhận và {@code reason} bắt buộc (tối đa 255 ký tự, kiểm tra ở service).
 */
public record XacNhanCaRequest(
        BigDecimal receivedAmount,
        String reason
) {}
