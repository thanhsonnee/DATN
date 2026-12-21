package com.gym.membership.domain;

import com.gym.common.domain.BaseEntity;
import com.gym.identity.domain.Employee;
import com.gym.identity.domain.Member;
import com.gym.identity.domain.User;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;

/**
 * HỢP ĐỒNG — bảng trung tâm của hệ thống.
 *
 * <p>Gánh thêm hai vai trò: khuyến mãi (qua {@code discountAmount}/{@code discountReason})
 * và bảo lưu (nhóm trường {@code freeze*}, mỗi hợp đồng tối đa một lần).
 */
@Entity
@Table(name = "registrations")
@Getter
@Setter
public class Registration extends BaseEntity {

    @Column(name = "registration_code", nullable = false, length = 30)
    private String registrationCode;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id", nullable = false)
    private Member member;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "membership_id", nullable = false)
    private Membership membership;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sold_by")
    private Employee soldBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_trainer_id")
    private Employee assignedTrainer;

    /** Hợp đồng được gia hạn tiếp nối — quyết định ngày bắt đầu lúc kích hoạt, xem {@code activate()}. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "renew_from_id")
    private Registration renewFrom;

    // ---- Snapshot điều khoản: sao chép lúc ký, KHÔNG đọc ngược từ memberships ----

    @Enumerated(EnumType.STRING)
    @Column(name = "package_type", nullable = false, length = 20)
    private PackageType packageType;

    @Column(name = "duration_days")
    private Integer durationDays;

    @Column(name = "sessions_total")
    private Integer sessionsTotal;

    @Column(name = "list_price", nullable = false, precision = 14, scale = 2)
    private BigDecimal listPrice;

    @Column(name = "discount_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal discountAmount = BigDecimal.ZERO;

    @Column(name = "discount_reason", length = 255)
    private String discountReason;

    @Column(name = "final_price", nullable = false, precision = 14, scale = 2)
    private BigDecimal finalPrice;

    // ---- Thời gian ----

    @Column(name = "contract_date", nullable = false)
    private LocalDate contractDate;

    @Column(name = "start_date")
    private LocalDate startDate;

    /** Bị ĐẨY LÙI thêm {@code freezeDays} khi kỳ bảo lưu được duyệt. */
    @Column(name = "end_date")
    private LocalDate endDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RegistrationStatus status = RegistrationStatus.PENDING_PAYMENT;

    @Column(columnDefinition = "text")
    private String note;

    // ---- Bảo lưu (thay bảng registration_freezes) ----

    @Column(name = "freeze_from_date")
    private LocalDate freezeFromDate;

    @Column(name = "freeze_to_date")
    private LocalDate freezeToDate;

    /** CSDL TỰ TÍNH, không nhập tay được nên không thể lệch với hai mốc ngày. */
    @Column(name = "freeze_days", insertable = false, updatable = false)
    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    private Integer freezeDays;

    @Column(name = "freeze_reason", length = 255)
    private String freezeReason;

    @Enumerated(EnumType.STRING)
    @Column(name = "freeze_reason_type", length = 20)
    private FreezeReasonType freezeReasonType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "freeze_requested_by")
    private User freezeRequestedBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "freeze_approved_by")
    private User freezeApprovedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "freeze_status", length = 20)
    private FreezeStatus freezeStatus;


    /** Hợp đồng có cho phép check-in vào phòng tập không. */
    public boolean allowsCheckIn() {
        return status == RegistrationStatus.ACTIVE;
    }

    /**
     * Ngày {@code ngay} có nằm trong một kỳ bảo lưu đã duyệt không.
     *
     * <p>Xét theo NGÀY chứ không chỉ theo {@code status}: trạng thái FROZEN do job đêm
     * đặt nên có thể trễ tới một ngày, trong khi hội viên không được tập trong kỳ bảo lưu.
     */
    public boolean dangTrongKyBaoLuu(LocalDate ngay) {
        return (freezeStatus == FreezeStatus.APPROVED || freezeStatus == FreezeStatus.ACTIVE)
                && freezeFromDate != null && freezeToDate != null
                && !ngay.isBefore(freezeFromDate) && !ngay.isAfter(freezeToDate);
    }

    /**
     * Hợp đồng đang ở trạng thái bảo lưu vào ngày {@code ngay}: hoặc đã bị job đêm chuyển
     * sang FROZEN, hoặc còn ACTIVE nhưng ngày đó nằm trong kỳ bảo lưu đã duyệt (job chưa chạy).
     */
    public boolean dangBaoLuu(LocalDate ngay) {
        return status == RegistrationStatus.FROZEN
                || (allowsCheckIn() && dangTrongKyBaoLuu(ngay));
    }

    /**
     * Hội viên đang bảo lưu mà đến tập: kết thúc bảo lưu từ hôm nay, hợp đồng chạy lại.
     *
     * <p>Lúc duyệt bảo lưu, {@code endDate} đã bị đẩy lùi đủ số ngày xin. Hội viên đến tập
     * thì những ngày bảo lưu chưa dùng phải trả lại, nếu không họ vừa tập vừa được cộng
     * thêm hạn. Ngày hôm nay là ngày tập nên không tính là ngày bảo lưu; ngày bảo lưu đã
     * dùng là từ đầu kỳ tới hôm qua. Nếu đến tập ngay ngày đầu kỳ thì vẫn tính tối thiểu
     * một ngày (ràng buộc {@code chk_freeze_range} không cho kỳ rỗng), và lượt bảo lưu
     * duy nhất của hợp đồng coi như đã dùng.
     *
     * <p>Kỳ bảo lưu đã qua mà job đêm chưa kịp mở lại (status còn FROZEN) thì chỉ mở lại
     * trạng thái, không đụng tới hạn hợp đồng.
     */
    public void ketThucBaoLuuSom(LocalDate homNay) {
        if (freezeFromDate != null && freezeToDate != null && !homNay.isAfter(freezeToDate)) {
            LocalDate ngayCuoiDaDung = homNay.isAfter(freezeFromDate) ? homNay.minusDays(1) : freezeFromDate;
            long ngayTraLai = ChronoUnit.DAYS.between(ngayCuoiDaDung, freezeToDate);
            if (endDate != null) {
                endDate = endDate.minusDays(ngayTraLai);
            }
            freezeToDate = ngayCuoiDaDung;
        }
        status = RegistrationStatus.ACTIVE;
        freezeStatus = FreezeStatus.ENDED;
    }
}
