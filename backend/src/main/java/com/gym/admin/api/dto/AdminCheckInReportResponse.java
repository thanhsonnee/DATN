package com.gym.admin.api.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Báo cáo check-in cho Admin trong một khoảng ngày: bao nhiêu lượt vào được, bao nhiêu
 * lượt bị từ chối, và chi tiết từng lượt bị từ chối (hội viên nào, lý do gì, lễ tân nào xử lý).
 */
public record AdminCheckInReportResponse(
        LocalDate from,
        LocalDate to,
        long totalCount,
        long allowedCount,
        long deniedCount,
        /** Số lượt bị từ chối theo từng kết quả (DENIED_*), nhiều nhất trước. */
        List<ReasonCount> deniedByResult,
        /** Chi tiết lượt bị từ chối, mới nhất trước — cắt ở {@code maxDeniedItems}. */
        List<DeniedItem> deniedItems,
        /** true nếu còn lượt bị từ chối nhưng danh sách đã bị cắt bớt. */
        boolean deniedItemsTruncated
) {
    public record ReasonCount(String result, long count) {}

    public record DeniedItem(
            Long id,
            OffsetDateTime checkedInAt,
            Long memberId,
            String memberCode,
            String memberName,
            /** Mã kết quả DENIED_*; frontend đổi sang nhãn tiếng Việt. */
            String result,
            /** Ghi chú chi tiết (lý do lễ tân nhập, mã hợp đồng chưa thanh toán...). Có thể null. */
            String incidentNote,
            /** Lễ tân (hoặc Admin) đã xử lý lượt này; null nếu tài khoản không còn. */
            String handledByName,
            String handledByRole
    ) {}
}
