package com.gym.billing.api.dto;

import java.math.BigDecimal;
import java.util.Map;

public record ProfitLossReportResponse(
        Integer month,
        Integer year,
        BigDecimal revenue,
        BigDecimal operatingExpenses,
        BigDecimal salaryExpenses,
        BigDecimal totalExpenses,
        BigDecimal netProfit,
        Map<String, BigDecimal> expensesByCategory
) {}
