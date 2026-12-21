package com.gym.billing.api.dto;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Doanh thu một tháng: tổng các khoản thu thành công trong tháng, kèm phân rã theo
 * phương thức thanh toán (khóa là tên {@code PaymentMethod}).
 */
public record RevenueReportResponse(
        Integer month,
        Integer year,
        BigDecimal totalRevenue,
        Map<String, BigDecimal> revenueByMethod
) {}
