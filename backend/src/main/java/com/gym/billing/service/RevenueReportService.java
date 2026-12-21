package com.gym.billing.service;

import com.gym.billing.api.dto.RevenueReportResponse;
import com.gym.billing.domain.PaymentStatus;
import com.gym.billing.repository.PaymentRepository;
import com.gym.common.exception.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Báo cáo doanh thu theo tháng.
 *
 * <p>Doanh thu của một tháng là tổng các khoản thu thành công ({@code SUCCEEDED})
 * có thời điểm thu rơi vào tháng đó. Gói tập thu tiền tháng nào thì tính trọn vào
 * doanh thu tháng đó, không phân bổ đều ra các tháng của thời hạn hợp đồng.
 */
@Service
@RequiredArgsConstructor
public class RevenueReportService {

    private static final ZoneOffset GIO_VN = ZoneOffset.ofHours(7);

    private final PaymentRepository paymentRepo;

    @Transactional(readOnly = true)
    public RevenueReportResponse getRevenueReport(int month, int year) {
        if (month < 1 || month > 12 || year < 2000 || year > 2100) {
            throw ApiException.badRequest("INVALID_PERIOD", "Tháng/năm không hợp lệ");
        }
        LocalDate dauThang = LocalDate.of(year, month, 1);
        OffsetDateTime tu = dauThang.atStartOfDay().atOffset(GIO_VN);
        OffsetDateTime den = dauThang.plusMonths(1).atStartOfDay().atOffset(GIO_VN).minusNanos(1);

        BigDecimal tong = paymentRepo.sumCollectedBetween(PaymentStatus.SUCCEEDED, tu, den);

        Map<String, BigDecimal> theoPhuongThuc = new LinkedHashMap<>();
        for (Object[] dong : paymentRepo.sumCollectedByMethodBetween(PaymentStatus.SUCCEEDED, tu, den)) {
            theoPhuongThuc.put(dong[0].toString(), (BigDecimal) dong[1]);
        }

        return new RevenueReportResponse(month, year,
                tong != null ? tong : BigDecimal.ZERO, theoPhuongThuc);
    }
}
