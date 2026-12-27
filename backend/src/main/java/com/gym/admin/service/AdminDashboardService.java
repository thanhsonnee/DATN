package com.gym.admin.service;

import com.gym.admin.api.dto.AdminDashboardResponse;
import com.gym.billing.domain.CashShift;
import com.gym.billing.domain.CashShiftReceipt;
import com.gym.billing.domain.CashShiftStatus;
import com.gym.billing.domain.ExpenseCategory;
import com.gym.billing.domain.PayrollRun;
import com.gym.billing.domain.PayrollStatus;
import com.gym.billing.repository.CashShiftReceiptRepository;
import com.gym.billing.repository.CashShiftRepository;
import com.gym.billing.repository.ExpenseRepository;
import com.gym.billing.repository.PayrollRunRepository;
import com.gym.billing.service.RevenueReportService;
import com.gym.common.exception.ApiException;
import com.gym.checkin.repository.CheckInRepository;
import com.gym.feedback.domain.EquipmentStatus;
import com.gym.feedback.domain.FeedbackStatus;
import com.gym.feedback.repository.EquipmentRepository;
import com.gym.feedback.repository.FeedbackRepository;
import com.gym.identity.repository.MemberRepository;
import com.gym.membership.domain.RegistrationStatus;
import com.gym.membership.repository.RegistrationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tổng hợp số liệu cho dashboard Admin — hai nhóm ưu tiên đã chốt: Hội viên &amp;
 * Doanh thu, Vận hành hôm nay. Chỉ ĐỌC, không ghi gì — mọi số liệu tính lại
 * mỗi lần gọi, không cache (quy mô một phòng gym, không cần tối ưu sớm).
 */
@Service
@RequiredArgsConstructor
public class AdminDashboardService {

    private static final ZoneOffset GIO_VN = ZoneOffset.ofHours(7);

    private final MemberRepository memberRepo;
    private final RegistrationRepository registrationRepo;
    private final RevenueReportService revenueService;
    private final CheckInRepository checkInRepo;
    private final CashShiftRepository cashShiftRepo;
    private final FeedbackRepository feedbackRepo;
    private final EquipmentRepository equipmentRepo;
    private final PayrollRunRepository payrollRunRepo;
    private final ExpenseRepository expenseRepo;
    private final CashShiftReceiptRepository receiptRepo;

    /**
     * @param thang kỳ xem doanh thu / chi phí / ca thiếu tiền; null = tháng hiện tại.
     *              Hội viên, công nợ và "vận hành hôm nay" luôn là số tại thời điểm gọi.
     */
    @Transactional(readOnly = true)
    public AdminDashboardResponse tongQuan(Integer thang, Integer nam) {
        LocalDate homNay = LocalDate.now();
        if ((thang == null) != (nam == null)) {
            throw ApiException.badRequest("INVALID_PERIOD", "Phải truyền cả tháng và năm");
        }
        int m = thang != null ? thang : homNay.getMonthValue();
        int y = nam != null ? nam : homNay.getYear();
        if (m < 1 || m > 12 || y < 2000 || y > 2100) {
            throw ApiException.badRequest("INVALID_PERIOD", "Tháng/năm không hợp lệ");
        }
        LocalDate dauKy = LocalDate.of(y, m, 1);
        return new AdminDashboardResponse(
                tinhMembersOverview(homNay),
                tinhRevenueOverview(homNay, dauKy),
                tinhOperationsToday(homNay),
                tinhCaThieuTien(dauKy),
                tinhLoiNhuan12Thang(homNay, dauKy.getYear()));
    }

    private AdminDashboardResponse.MembersOverview tinhMembersOverview(LocalDate homNay) {
        long dangHoatDong = registrationRepo.countDistinctActiveMembers();

        LocalDate dauThang = homNay.withDayOfMonth(1);
        LocalDate cuoiThang = dauThang.plusMonths(1).minusDays(1);
        long moiTrongThang = memberRepo.countByJoinDateBetweenAndDeletedAtIsNull(dauThang, cuoiThang);

        long sapHetHan = registrationRepo.findExpiringBetween(homNay, homNay.plusDays(7)).size();
        long dangBaoLuu = registrationRepo.countByStatusAndDeletedAtIsNull(RegistrationStatus.FROZEN);

        return new AdminDashboardResponse.MembersOverview(dangHoatDong, moiTrongThang, sapHetHan, dangBaoLuu);
    }

    private AdminDashboardResponse.RevenueOverview tinhRevenueOverview(LocalDate homNay, LocalDate dauKy) {
        var baoCao = revenueService.getRevenueReport(dauKy.getMonthValue(), dauKy.getYear());
        ChiPhiThang cp = tinhChiPhi(dauKy);
        return new AdminDashboardResponse.RevenueOverview(
                dauKy.getMonthValue(), dauKy.getYear(),
                baoCao.totalRevenue(),
                cp.vanHanh(), cp.theoNhom(), cp.luong(), cp.tong(),
                baoCao.totalRevenue().subtract(cp.tong()));
    }

    /** Chi phí một tháng: vận hành đã ghi sổ (theo nhóm) + lương. */
    private record ChiPhiThang(BigDecimal vanHanh, List<AdminDashboardResponse.ExpenseLine> theoNhom,
                               BigDecimal luong) {
        BigDecimal tong() {
            return vanHanh.add(luong);
        }
    }

    private ChiPhiThang tinhChiPhi(LocalDate dauKy) {
        LocalDate cuoiKy = dauKy.plusMonths(1).minusDays(1);

        // Chi phí vận hành đã ghi sổ trong kỳ (nhóm lương không nằm trong expenses, lấy từ bảng lương)
        List<AdminDashboardResponse.ExpenseLine> theoNhom = new ArrayList<>();
        BigDecimal vanHanh = BigDecimal.ZERO;
        for (Object[] dong : expenseRepo.sumByCategoryBetween(dauKy, cuoiKy)) {
            ExpenseCategory nhom = (ExpenseCategory) dong[0];
            BigDecimal tien = (BigDecimal) dong[1];
            theoNhom.add(new AdminDashboardResponse.ExpenseLine(nhom.name(), tien));
            vanHanh = vanHanh.add(tien);
        }
        BigDecimal luong = payrollRunRepo
                .findByPeriodMonthAndPeriodYear(dauKy.getMonthValue(), dauKy.getYear())
                .filter(r -> r.getStatus() == PayrollStatus.APPROVED || r.getStatus() == PayrollStatus.PAID)
                .map(PayrollRun::getTotalNetSalary)
                .orElse(BigDecimal.ZERO);
        return new ChiPhiThang(vanHanh, theoNhom, luong);
    }

    /** Lợi nhuận từng tháng của cả năm {@code nam}; tháng chưa tới để null. */
    private List<AdminDashboardResponse.MonthlyProfit> tinhLoiNhuan12Thang(LocalDate homNay, int nam) {
        LocalDate thangHienTai = homNay.withDayOfMonth(1);
        List<AdminDashboardResponse.MonthlyProfit> ketQua = new ArrayList<>();
        for (int thang = 1; thang <= 12; thang++) {
            LocalDate dauThang = LocalDate.of(nam, thang, 1);
            if (dauThang.isAfter(thangHienTai)) {
                ketQua.add(new AdminDashboardResponse.MonthlyProfit(thang, null, null, null));
                continue;
            }
            BigDecimal doanhThu = revenueService.getRevenueReport(thang, nam).totalRevenue();
            BigDecimal chiPhi = tinhChiPhi(dauThang).tong();
            ketQua.add(new AdminDashboardResponse.MonthlyProfit(
                    thang, doanhThu, chiPhi, doanhThu.subtract(chiPhi)));
        }
        return ketQua;
    }

    /** Ca đóng trong kỳ mà lễ tân đếm lệch quỹ, và các lần Kế toán nhận thiếu, kèm lý do. */
    private AdminDashboardResponse.CashShiftIssues tinhCaThieuTien(LocalDate dauKy) {
        OffsetDateTime tu = dauKy.atStartOfDay().atOffset(GIO_VN);
        OffsetDateTime den = dauKy.plusMonths(1).atStartOfDay().atOffset(GIO_VN);

        List<AdminDashboardResponse.ReceptionistShortfall> leTan = cashShiftRepo
                .findByStatusAndClosedAtGreaterThanEqualAndClosedAtLessThanOrderByClosedAtDescIdDesc(
                        CashShiftStatus.DISCREPANCY, tu, den)
                .stream()
                .map(ca -> new AdminDashboardResponse.ReceptionistShortfall(
                        ca.getId(),
                        ca.getEmployee().getEmployeeCode(),
                        ca.getEmployee().getPerson().getFullName(),
                        ca.getOpenedAt(), ca.getClosedAt(),
                        ca.getExpectedCash(), ca.getCountedCash(),
                        ca.getDifference(), ca.getDifferenceReason()))
                .toList();

        List<CashShiftReceipt> nhanThieu = receiptRepo.findNhanThieuTrongKy(tu, den);
        // Lần nhận mới nhất của từng ca: chỉ lần đó mới còn "đang thiếu"; các lần trước đã được bù hoặc thay thế
        Set<Long> idCa = new java.util.HashSet<>();
        nhanThieu.forEach(r -> idCa.add(r.getCashShift().getId()));
        Map<Long, Long> lanCuoiCuaCa = new HashMap<>();
        if (!idCa.isEmpty()) {
            receiptRepo.findByCashShiftIdInOrderByIdAsc(idCa)
                    .forEach(r -> lanCuoiCuaCa.put(r.getCashShift().getId(), r.getId()));
        }
        List<AdminDashboardResponse.AccountantShortfall> keToan = nhanThieu.stream()
                .map(r -> {
                    CashShift ca = r.getCashShift();
                    return new AdminDashboardResponse.AccountantShortfall(
                            r.getId(), ca.getId(),
                            ca.getEmployee().getEmployeeCode(),
                            ca.getEmployee().getPerson().getFullName(),
                            ca.getClosedAt(),
                            r.getReceivedBy().getPerson().getFullName(),
                            r.getReceivedAt(),
                            r.getAmount(), r.getOutstandingAfter(), r.getReason(),
                            r.getId().equals(lanCuoiCuaCa.get(ca.getId())));
                })
                .toList();

        return new AdminDashboardResponse.CashShiftIssues(leTan, keToan);
    }

    private AdminDashboardResponse.OperationsToday tinhOperationsToday(LocalDate homNay) {
        OffsetDateTime dauNgay = homNay.atStartOfDay().atOffset(GIO_VN);

        long checkInHomNay = checkInRepo.countByCheckedInAtAfter(dauNgay);
        long biTuChoiHomNay = checkInRepo.countBiTuChoiAfter(dauNgay);

        long caDangMo = cashShiftRepo.countByStatus(CashShiftStatus.OPEN);

        List<FeedbackStatus> dangMo = List.of(
                FeedbackStatus.OPEN, FeedbackStatus.IN_PROGRESS, FeedbackStatus.WAITING_PARTS);
        long phanHoiDangMo = feedbackRepo.countByStatusIn(dangMo);

        long thietBiCanSua = equipmentRepo.countByStatusAndDeletedAtIsNull(EquipmentStatus.NEEDS_REPAIR);
        long luongChuaDuyet = payrollRunRepo.countByStatus(PayrollStatus.DRAFT);

        return new AdminDashboardResponse.OperationsToday(
                checkInHomNay, biTuChoiHomNay, caDangMo,
                phanHoiDangMo, thietBiCanSua, luongChuaDuyet);
    }
}
