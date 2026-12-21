package com.gym.billing.api;

import com.gym.billing.api.dto.*;
import com.gym.billing.domain.ExpenseCategory;
import com.gym.billing.service.ExpenseService;
import com.gym.billing.service.PayrollService;
import com.gym.billing.service.DoiSoatCaService;
import com.gym.billing.service.RevenueReportService;
import com.gym.common.exception.ApiException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@Tag(name = "Tài chính & Kế toán", description = "Doanh thu (E3), Bảng lương (E4), Chi phí & Lợi nhuận (E5)")
@RestController
@RequestMapping("/api/v1/finance")
@RequiredArgsConstructor
public class FinanceController {

    private final RevenueReportService revenueService;
    private final PayrollService payrollService;
    private final ExpenseService expenseService;
    private final DoiSoatCaService doiSoatCaService;
    private final ObjectMapper objectMapper;

    // =========================================================================
    // E3: Báo cáo doanh thu theo tháng
    // =========================================================================

    @Operation(summary = "Báo cáo doanh thu tháng: tổng thu và phân rã theo phương thức thanh toán")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','ADMIN')")
    @GetMapping("/revenue/report")
    public RevenueReportResponse getRevenueReport(@RequestParam int month, @RequestParam int year) {
        return revenueService.getRevenueReport(month, year);
    }

    // =========================================================================
    // E4: Chạy bảng lương hàng tháng (Payroll Runs)
    // =========================================================================

    @Operation(summary = "Tính toán bảng lương nháp theo tháng")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','ADMIN')")
    @PostMapping("/payrolls/calculate")
    public ResponseEntity<PayrollRunResponse> calculatePayroll(@AuthenticationPrincipal Long userId,
                                                               @Valid @RequestBody CalculatePayrollRequest req) {
        var res = payrollService.calculatePayroll(req, userId);
        return ResponseEntity.status(HttpStatus.CREATED).body(res);
    }

    @Operation(summary = "Danh sách các đợt chạy lương")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','ADMIN')")
    @GetMapping("/payrolls")
    public List<PayrollRunResponse> getAllPayrollRuns() {
        return payrollService.getAllPayrollRuns();
    }

    @Operation(summary = "Chi tiết bảng lương và danh sách lương từng nhân viên")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','ADMIN')")
    @GetMapping("/payrolls/{id}")
    public PayrollRunResponse getPayrollDetail(@PathVariable Long id) {
        return payrollService.getPayrollDetail(id);
    }

    @Operation(summary = "Chỉnh sửa thưởng/phạt cho một nhân viên trong bảng lương DRAFT")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','ADMIN')")
    @PutMapping("/payrolls/items/{itemId}")
    public PayrollItemResponse updatePayrollItem(@PathVariable Long itemId,
                                                 @Valid @RequestBody UpdatePayrollItemRequest req) {
        return payrollService.updatePayrollItem(itemId, req);
    }

    @Operation(summary = "Duyệt bảng lương")
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/payrolls/{id}/approve")
    public PayrollRunResponse approvePayroll(@PathVariable Long id,
                                             @AuthenticationPrincipal Long userId) {
        return payrollService.approvePayroll(id, userId);
    }

    @Operation(summary = "Xác nhận chi trả bảng lương")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','ADMIN')")
    @PostMapping("/payrolls/{id}/pay")
    public PayrollRunResponse payPayroll(@PathVariable Long id,
                                         @AuthenticationPrincipal Long userId) {
        return payrollService.payPayroll(id, userId);
    }

    @Operation(summary = "Xem phiếu lương cá nhân của nhân viên/HLV")
    @GetMapping("/payrolls/my-payslip")
    public PayrollItemResponse getMyPayslip(@AuthenticationPrincipal Long userId,
                                            @RequestParam int month,
                                            @RequestParam int year) {
        return payrollService.getMyPayslip(userId, month, year);
    }

    // =========================================================================
    // E5: Quản lý Chi phí & Báo cáo Lợi nhuận (P&L)
    // =========================================================================

    @Operation(summary = "Ghi nhận khoản chi mới")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','ADMIN')")
    @PostMapping("/expenses")
    public ResponseEntity<ExpenseResponse> createExpense(@AuthenticationPrincipal Long userId,
                                                         @Valid @RequestBody CreateExpenseRequest req) {
        var res = expenseService.createExpense(req, userId);
        return ResponseEntity.status(HttpStatus.CREATED).body(res);
    }

    @Operation(summary = "Tra cứu danh sách chi phí")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','ADMIN')")
    @GetMapping("/expenses")
    public List<ExpenseResponse> getExpenses(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) ExpenseCategory category) {
        return expenseService.getExpenses(from, to, category);
    }

    @Operation(summary = "Sửa khoản chi", description = "Sửa khoản chi nhập sai (số tiền, tiêu đề, ngày chi...).")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','ADMIN')")
    @PutMapping("/expenses/{id}")
    public ExpenseResponse updateExpense(@PathVariable Long id, @Valid @RequestBody UpdateExpenseRequest req) {
        return expenseService.updateExpense(id, req);
    }

    @Operation(summary = "Xóa khoản chi")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','ADMIN')")
    @DeleteMapping("/expenses/{id}")
    public ResponseEntity<Void> deleteExpense(@PathVariable Long id) {
        expenseService.deleteExpense(id);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Báo cáo Kết quả Kinh doanh (P&L: Thu - Chi - Lợi nhuận)")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','ADMIN')")
    @GetMapping("/profit-loss")
    public ProfitLossReportResponse getProfitLossReport(@RequestParam int month, @RequestParam int year) {
        return expenseService.getProfitLossReport(month, year);
    }

    // =========================================================================
    // E6: Đối soát tiền theo ca — minh bạch dòng tiền Lễ tân ↔ Kế toán
    // =========================================================================

    @Operation(summary = "Danh sách ca đã đóng để Kế toán đối soát",
            description = "Mỗi ca cho biết lễ tân nào thu, thu bao nhiêu theo từng hình thức "
                        + "(tiền mặt, chuyển khoản...) và từng gói tập, Kế toán đã nhận bao nhiêu / còn thiếu bao nhiêu "
                        + "và các lý do nhận thiếu. "
                        + "`date` = chỉ ca đóng trong ngày đó; `unconfirmedOnly=true` = chỉ ca chưa nhận đủ. "
                        + "Bỏ trống cả hai = ca đóng hôm nay.")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','ADMIN')")
    @GetMapping("/cash-shifts")
    public List<CaDoiSoatResponse> getCaDoiSoat(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(defaultValue = "false") boolean unconfirmedOnly) {
        LocalDate ngay = (date == null && !unconfirmedOnly) ? LocalDate.now() : date;
        return doiSoatCaService.danhSachCa(ngay, unconfirmedOnly);
    }

    @Operation(summary = "Các khoản thu của một ca",
            description = "Chi tiết từng khoản (mọi hình thức) lễ tân đã thu trong ca, để đối chiếu trước khi xác nhận.")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','ADMIN')")
    @GetMapping("/cash-shifts/{id}/payments")
    public List<PaymentLineResponse> getKhoanThuCuaCa(@PathVariable Long id) {
        return doiSoatCaService.khoanThuCuaCa(id);
    }

    @Operation(summary = "Kế toán xác nhận nhận tiền của ca",
            description = "Chỉ ca đã đóng. Không gửi body = nhận ĐỦ phần còn lại. Nhận thiếu thì gửi "
                        + "`receivedAmount` (số thực nhận) và `reason` (bắt buộc khi còn thiếu); "
                        + "phần thiếu nhận bổ sung được ở lần sau.")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','ADMIN')")
    @PostMapping("/cash-shifts/{id}/confirm")
    public CaDoiSoatResponse xacNhanCa(@PathVariable Long id, @AuthenticationPrincipal Long userId,
                                       @RequestBody(required = false) String body) {
        // Đọc body dạng chuỗi để client cũ không gửi body (hoặc gửi Content-Type khác JSON) vẫn gọi
        // được như trước: body rỗng = nhận đủ phần còn lại.
        XacNhanCaRequest req = null;
        if (body != null && !body.isBlank()) {
            try {
                req = objectMapper.readValue(body, XacNhanCaRequest.class);
            } catch (JsonProcessingException e) {
                throw ApiException.badRequest("INVALID_BODY", "Dữ liệu xác nhận không hợp lệ");
            }
        }
        return doiSoatCaService.xacNhan(id, userId,
                req == null ? null : req.receivedAmount(), req == null ? null : req.reason());
    }

    @Operation(summary = "Hủy lần xác nhận gần nhất của ca", description = "Dùng khi bấm nhầm hoặc nhập sai số tiền nhận.")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','ADMIN')")
    @PostMapping("/cash-shifts/{id}/unconfirm")
    public CaDoiSoatResponse huyXacNhanCa(@PathVariable Long id, @AuthenticationPrincipal Long userId) {
        return doiSoatCaService.huyXacNhan(id, userId);
    }
}
