package com.gym.billing.api.dto;

import com.gym.billing.domain.PayrollItem;
import com.gym.billing.domain.PayrollRun;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public record PayrollRunResponse(
        Long id,
        String payrollCode,
        Integer periodMonth,
        Integer periodYear,
        BigDecimal totalBaseSalary,
        BigDecimal totalCommission,
        BigDecimal totalBonus,
        BigDecimal totalDeduction,
        BigDecimal totalNetSalary,
        String status,
        String createdByName,
        String approvedByName,
        OffsetDateTime approvedAt,
        String paidByName,
        OffsetDateTime paidAt,
        String note,
        boolean hasManualEdits,
        List<PayrollItemResponse> items
) {
    public static PayrollRunResponse from(PayrollRun pr) {
        List<PayrollItemResponse> items = pr.getItems() != null
                ? pr.getItems().stream().map(PayrollItemResponse::from).toList() : List.of();
        boolean hasManualEdits = pr.getItems() != null
                && pr.getItems().stream().anyMatch(PayrollRunResponse::daChinhTay);

        return new PayrollRunResponse(
                pr.getId(),
                pr.getPayrollCode(),
                pr.getPeriodMonth(),
                pr.getPeriodYear(),
                pr.getTotalBaseSalary(),
                pr.getTotalCommission(),
                pr.getTotalBonus(),
                pr.getTotalDeduction(),
                pr.getTotalNetSalary(),
                pr.getStatus().name(),
                pr.getCreatedBy() != null ? pr.getCreatedBy().getPerson().getFullName() : null,
                pr.getApprovedBy() != null ? pr.getApprovedBy().getPerson().getFullName() : null,
                pr.getApprovedAt(),
                pr.getPaidBy() != null ? pr.getPaidBy().getPerson().getFullName() : null,
                pr.getPaidAt(),
                pr.getNote(),
                hasManualEdits,
                items
        );
    }

    /**
     * Dòng lương đã được chỉnh tay — để cảnh báo trước khi tính lại đè mất. Lúc mới tính,
     * thưởng và phạt bằng 0, ghi chú trống, nên chỉ cần một trong ba có giá trị.
     */
    private static boolean daChinhTay(PayrollItem item) {
        return item.getBonusAmount().signum() != 0
                || item.getDeductionAmount().signum() != 0
                || (item.getNote() != null && !item.getNote().isBlank());
    }
}
