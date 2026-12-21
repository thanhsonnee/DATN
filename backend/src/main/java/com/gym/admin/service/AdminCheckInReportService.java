package com.gym.admin.service;

import com.gym.admin.api.dto.AdminCheckInReportResponse;
import com.gym.admin.api.dto.AdminCheckInReportResponse.DeniedItem;
import com.gym.admin.api.dto.AdminCheckInReportResponse.ReasonCount;
import com.gym.checkin.domain.CheckIn;
import com.gym.checkin.domain.CheckInResult;
import com.gym.checkin.repository.CheckInRepository;
import com.gym.common.exception.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;

/**
 * Báo cáo check-in cho Admin. Chỉ ĐỌC. Mọi lượt (kể cả bị từ chối) đã được
 * {@code CheckInService} ghi sẵn vào {@code check_ins}; service này chỉ tổng hợp lại để
 * Admin thấy được hiệu quả kiểm soát ra vào.
 */
@Service
@RequiredArgsConstructor
public class AdminCheckInReportService {

    private static final ZoneOffset GIO_VN = ZoneOffset.ofHours(7);
    private static final int TOI_DA_SO_NGAY = 366;
    static final int TOI_DA_DONG_TU_CHOI = 500;

    private final CheckInRepository checkInRepo;

    @Transactional(readOnly = true)
    public AdminCheckInReportResponse baoCao(LocalDate tuNgay, LocalDate denNgay) {
        LocalDate homNay = LocalDate.now();
        LocalDate from = tuNgay != null ? tuNgay : homNay;
        LocalDate to = denNgay != null ? denNgay : from;

        if (to.isBefore(from)) {
            throw ApiException.badRequest("INVALID_RANGE", "Ngày kết thúc phải sau hoặc bằng ngày bắt đầu");
        }
        if (from.plusDays(TOI_DA_SO_NGAY).isBefore(to)) {
            throw ApiException.badRequest("RANGE_TOO_LONG",
                    "Chỉ xem được tối đa " + TOI_DA_SO_NGAY + " ngày một lần");
        }

        OffsetDateTime tu = from.atStartOfDay().atOffset(GIO_VN);
        OffsetDateTime den = to.plusDays(1).atStartOfDay().atOffset(GIO_VN);

        long allowed = 0;
        long denied = 0;
        List<ReasonCount> theoKetQua = new java.util.ArrayList<>();
        for (Object[] dong : checkInRepo.demTheoKetQua(tu, den)) {
            CheckInResult kq = (CheckInResult) dong[0];
            long soLuot = ((Number) dong[1]).longValue();
            if (kq == CheckInResult.ALLOWED) {
                allowed += soLuot;
            } else {
                denied += soLuot;
                theoKetQua.add(new ReasonCount(kq.name(), soLuot));
            }
        }
        theoKetQua.sort(Comparator.comparingLong(ReasonCount::count).reversed());

        // Lấy dư 1 dòng để biết có bị cắt hay không.
        List<CheckIn> luot = checkInRepo.timLuotBiTuChoi(tu, den, PageRequest.of(0, TOI_DA_DONG_TU_CHOI + 1));
        boolean biCat = luot.size() > TOI_DA_DONG_TU_CHOI;
        List<DeniedItem> items = luot.stream()
                .limit(TOI_DA_DONG_TU_CHOI)
                .map(AdminCheckInReportService::toItem)
                .toList();

        return new AdminCheckInReportResponse(from, to, allowed + denied, allowed, denied,
                theoKetQua, items, biCat);
    }

    private static DeniedItem toItem(CheckIn c) {
        var nguoiXuLy = c.getVerifiedBy();
        return new DeniedItem(
                c.getId(), c.getCheckedInAt(),
                c.getMember().getId(), c.getMember().getMemberCode(),
                c.getMember().getPerson().getFullName(),
                c.getResult().name(), c.getIncidentNote(),
                nguoiXuLy == null ? null : nguoiXuLy.getPerson().getFullName(),
                nguoiXuLy == null ? null : nguoiXuLy.getPrimaryRole().name());
    }
}
