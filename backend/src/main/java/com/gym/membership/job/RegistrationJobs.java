package com.gym.membership.job;

import com.gym.membership.service.RegistrationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Việc chạy tự động theo lịch của module hợp đồng & gói tập (A5). */
@Slf4j
@Component
@RequiredArgsConstructor
public class RegistrationJobs {

    private final RegistrationService registrationService;

    /**
     * Tự động quét và đóng các hợp đồng hết hạn (A5). Hợp đồng chờ thanh toán KHÔNG bị
     * tự hủy: phòng gym giữ khách chờ trả tiền chứ không bỏ họ.
     */
    @Scheduled(cron = "0 0 1 * * *", zone = "Asia/Ho_Chi_Minh")
    public void xuLyHopDongJob() {
        try {
            // Đóng/mở bảo lưu trước, để hợp đồng vừa hết bảo lưu không bị xét hết hạn khi còn FROZEN
            int soBaoLuu = registrationService.capNhatTrangThaiBaoLuu();
            if (soBaoLuu > 0) {
                log.info("Job đêm đã đổi trạng thái bảo lưu của {} hợp đồng", soBaoLuu);
            }
            int soLuong = registrationService.xuLyHetHan();
            if (soLuong > 0) {
                log.info("Job đêm đã đóng {} hợp đồng hết hạn", soLuong);
            }
        } catch (Exception ex) {
            log.error("Job xử lý hợp đồng hết hạn gặp lỗi", ex);
        }
    }
}
