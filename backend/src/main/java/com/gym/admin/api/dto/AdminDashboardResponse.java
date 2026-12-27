package com.gym.admin.api.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Tổng quan cho Admin: Hội viên, Doanh thu &amp; chi phí của một kỳ (tháng), Vận hành hôm nay
 * và các ca thu ngân bị thiếu tiền (phía lễ tân / phía Kế toán) của kỳ đó.
 * Nhóm PT &amp; CRM chưa làm, để dịp sau.
 */
public record AdminDashboardResponse(
        MembersOverview membersOverview,
        RevenueOverview revenueOverview,
        OperationsToday operationsToday,
        CashShiftIssues cashShiftIssues,
        List<MonthlyProfit> monthlyProfit
) {

    /** Hội viên đang hoạt động = có hợp đồng ACTIVE, KHÔNG phải COUNT(*) FROM members. */
    public record MembersOverview(
            long activeCount,
            long newThisMonthCount,
            long expiringSoonCount,
            long frozenCount
    ) {}

    /**
     * Doanh thu &amp; chi phí của tháng {@code month}/{@code year}.
     *
     * <p>Chi phí gồm: chi phí vận hành đã ghi sổ ({@code expenses}, trừ nhóm lương) và lương nhân
     * viên. Lương lấy từ bảng lương đã duyệt/đã trả của tháng; chưa có bảng lương như vậy thì lấy
     * các khoản chi nhóm lương đã ghi sổ — để một khoản lương không bị tính hai lần.
     */
    public record RevenueOverview(
            int month,
            int year,
            BigDecimal revenue,
            BigDecimal operatingExpenses,
            List<ExpenseLine> expensesByCategory,
            BigDecimal salaryCost,
            BigDecimal totalCost,
            BigDecimal balance
    ) {}

    public record ExpenseLine(String category, BigDecimal amount) {}

    /**
     * Lợi nhuận (doanh thu trừ tổng chi phí, cùng cách tính với {@link RevenueOverview}) của một
     * tháng trong năm đang xem. Tháng chưa tới thì 3 số tiền là null để biểu đồ để trống, không vẽ
     * thành 0.
     */
    public record MonthlyProfit(int month, BigDecimal revenue, BigDecimal totalCost, BigDecimal profit) {}

    public record OperationsToday(
            long checkInsToday,
            long deniedToday,
            long openCashShifts,
            long openFeedbacksCount,
            long equipmentNeedsRepairCount,
            long draftPayrollRunsCount
    ) {}

    /** Ca đóng trong kỳ đang xem mà tiền bị lệch / nhận thiếu, kèm lý do. */
    public record CashShiftIssues(
            List<ReceptionistShortfall> receptionist,
            List<AccountantShortfall> accountant
    ) {}

    /** Lễ tân đóng ca với số tiền đếm được lệch so với sổ ({@code difference} âm = thiếu). */
    public record ReceptionistShortfall(
            long shiftId,
            String employeeCode,
            String employeeName,
            OffsetDateTime openedAt,
            OffsetDateTime closedAt,
            BigDecimal expected,
            BigDecimal counted,
            BigDecimal difference,
            String reason
    ) {}

    /**
     * Một lần Kế toán nhận tiền của ca mà còn thiếu. {@code stillOutstanding} = đây là lần nhận
     * mới nhất của ca và ca vẫn chưa nhận đủ; false = sau đó đã nhận bổ sung đủ (hoặc bị hủy lần sau).
     */
    public record AccountantShortfall(
            long receiptId,
            long shiftId,
            String receptionistCode,
            String receptionistName,
            OffsetDateTime shiftClosedAt,
            String accountantName,
            OffsetDateTime receivedAt,
            BigDecimal received,
            BigDecimal outstandingAfter,
            String reason,
            boolean stillOutstanding
    ) {}
}
