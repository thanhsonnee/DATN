package com.gym.admin.api;

import com.gym.admin.api.dto.AdminCheckInReportResponse;
import com.gym.admin.service.AdminCheckInReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@Tag(name = "Quản trị — Báo cáo check-in",
        description = "Số lượt vào/bị từ chối và chi tiết từng lượt bị từ chối")
@RestController
@RequestMapping("/api/v1/admin/check-ins")
@RequiredArgsConstructor
public class AdminCheckInReportController {

    private final AdminCheckInReportService service;

    @Operation(summary = "Báo cáo check-in theo khoảng ngày",
            description = "Không truyền ngày thì lấy hôm nay. Trả số lượt cho vào, số lượt bị từ chối "
                        + "(theo từng lý do) và danh sách lượt bị từ chối kèm tên hội viên, lý do, "
                        + "lễ tân xử lý.")
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping
    public AdminCheckInReportResponse baoCao(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.baoCao(from, to);
    }
}
