package com.gym.common.config;

import com.gym.feedback.domain.Equipment;
import com.gym.feedback.domain.EquipmentStatus;
import com.gym.feedback.repository.EquipmentRepository;
import com.gym.membership.domain.Membership;
import com.gym.membership.domain.PackageType;
import com.gym.membership.repository.MembershipRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.math.BigDecimal;

/**
 * Nạp bảng giá mẫu khi CSDL còn trống, để chạy lên là demo được ngay.
 *
 * <p>Không dùng migration Flyway vì đây là dữ liệu minh họa, không phải cấu trúc.
 * Chỉ chạy khi bảng gói tập rỗng nên không bao giờ ghi đè dữ liệu thật.
 */
@Slf4j
@Configuration
@RequiredArgsConstructor
public class DemoDataSeeder {

    private final MembershipRepository membershipRepo;
    private final EquipmentRepository equipmentRepo;

    @Bean
    public ApplicationRunner seedMemberships() {
        return args -> {
            if (membershipRepo.count() > 0) return;

            membershipRepo.saveAll(java.util.List.of(
                    pkg("DAY-01", "Vé tập 1 ngày", PackageType.DAY_PASS, 1, null, 80_000, 0, 1),
                    pkg("FIT-01M", "Gói Fitness 1 tháng", PackageType.TIME_BASED, 30, null, 700_000, 0, 2),
                    pkg("FIT-03M", "Gói Fitness 3 tháng", PackageType.TIME_BASED, 90, null, 1_800_000, 14, 3),
                    pkg("FIT-06M", "Gói Fitness 6 tháng", PackageType.TIME_BASED, 180, null, 3_000_000, 30, 4),
                    pkg("FIT-12M", "Gói Fitness 12 tháng", PackageType.TIME_BASED, 365, null, 4_800_000, 30, 5),
                    ptPkg("PT-12", "Gói PT 12 buổi", 90, 12, 4_200_000, 0, 6),
                    ptPkg("PT-24", "Gói PT 24 buổi", 180, 24, 7_680_000, 30, 7),
                    combo()));

            log.info("Đã nạp {} gói tập mẫu", membershipRepo.count());
        };
    }

    /**
     * Thiết bị mẫu để hội viên có gì mà chọn khi báo hỏng. Chỉ nạp khi bảng rỗng (kể cả dòng đã
     * xóa mềm), nên không bao giờ ghi đè dữ liệu Admin đã nhập. Một dòng là một loại thiết bị
     * kèm số lượng; hai dòng cố ý đang hỏng/đang sửa để dashboard "Thiết bị cần sửa" có số liệu.
     */
    @Bean
    public ApplicationRunner seedEquipment() {
        return args -> {
            if (equipmentRepo.count() > 0) return;

            equipmentRepo.saveAll(java.util.List.of(
                    tb("Máy chạy bộ", "Khu cardio", 8, EquipmentStatus.ACTIVE, null),
                    tb("Xe đạp tập", "Khu cardio", 6, EquipmentStatus.ACTIVE, null),
                    tb("Máy elliptical", "Khu cardio", 4, EquipmentStatus.NEEDS_REPAIR,
                            "Kêu to khi đạp, chờ kỹ thuật kiểm tra"),
                    tb("Máy chèo thuyền", "Khu cardio", 2, EquipmentStatus.UNDER_REPAIR,
                            "Đang thay dây kéo"),
                    tb("Tạ tay (bộ 2–30kg)", "Khu tạ tự do", 12, EquipmentStatus.ACTIVE, null),
                    tb("Tạ đòn Olympic", "Khu tạ tự do", 6, EquipmentStatus.ACTIVE, null),
                    tb("Ghế tập tạ đa năng", "Khu tạ tự do", 8, EquipmentStatus.ACTIVE, null),
                    tb("Giá tập squat", "Khu tạ tự do", 3, EquipmentStatus.ACTIVE, null),
                    tb("Khung xà đơn / xà kép", "Khu tạ tự do", 2, EquipmentStatus.ACTIVE, null),
                    tb("Máy ép ngực", "Khu máy tập", 2, EquipmentStatus.ACTIVE, null),
                    tb("Máy kéo xô", "Khu máy tập", 2, EquipmentStatus.ACTIVE, null),
                    tb("Máy ép đùi (leg press)", "Khu máy tập", 2, EquipmentStatus.ACTIVE, null),
                    tb("Máy tập vai", "Khu máy tập", 2, EquipmentStatus.ACTIVE, null),
                    tb("Thảm tập yoga", "Khu yoga & giãn cơ", 30, EquipmentStatus.ACTIVE, null),
                    tb("Bóng tập Swiss ball", "Khu yoga & giãn cơ", 10, EquipmentStatus.ACTIVE, null)));

            log.info("Đã nạp {} thiết bị mẫu", equipmentRepo.count());
        };
    }

    private Equipment tb(String name, String roomName, int quantity, EquipmentStatus status, String note) {
        Equipment e = new Equipment();
        e.setName(name);
        e.setRoomName(roomName);
        e.setQuantity(quantity);
        e.setStatus(status);
        e.setNote(note);
        return e;
    }

    private Membership pkg(String code, String name, PackageType type, Integer days,
                           Integer sessions, long price, int freezeDays, int order) {
        Membership m = new Membership();
        m.setCode(code);
        m.setName(name);
        m.setPackageType(type);
        m.setDurationDays(days);
        m.setSessionCount(sessions);
        m.setPrice(BigDecimal.valueOf(price));
        m.setMaxFreezeDays(freezeDays);
        m.setDisplayOrder(order);
        return m;
    }

    private Membership ptPkg(String code, String name, int days, int sessions, long price,
                             int freezeDays, int order) {
        Membership m = pkg(code, name, PackageType.SESSION_BASED, days, sessions, price, freezeDays, order);
        m.setIncludesTrainer(true);
        return m;
    }

    /** Gói kết hợp: vừa có thời hạn vừa có số buổi PT. */
    private Membership combo() {
        Membership m = pkg("COMBO-12M-PT24", "Combo 12 tháng + PT 24 buổi",
                PackageType.HYBRID, 365, 24, 11_500_000, 30, 8);
        m.setIncludesTrainer(true);
        return m;
    }
}
