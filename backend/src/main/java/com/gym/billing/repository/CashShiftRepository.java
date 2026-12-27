package com.gym.billing.repository;

import com.gym.billing.domain.CashShift;
import com.gym.billing.domain.CashShiftStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

public interface CashShiftRepository extends JpaRepository<CashShift, Long> {

    /** Ca đang mở của một nhân viên. Cả quầy chỉ có tối đa một ca mở, nên mỗi người cũng tối đa một. */
    Optional<CashShift> findByEmployeeIdAndStatus(Long employeeId, CashShiftStatus status);

    /** Ca đang mở của CẢ quầy, bất kể ai mở (V32: tối đa một). */
    Optional<CashShift> findFirstByStatusOrderByOpenedAtAsc(CashShiftStatus status);

    List<CashShift> findByEmployeeIdOrderByOpenedAtDesc(Long employeeId);

    /** Ca đã đóng gần nhất của CẢ quầy (két chung), bất kể ai mở. */
    Optional<CashShift> findFirstByClosedAtIsNotNullOrderByClosedAtDescIdDesc();

    /**
     * Ca ĐÃ ĐÓNG có giờ đóng trong [tu, den) — màn Đối soát ca của Kế toán.
     * {@code chiChuaXacNhan} = true thì chỉ lấy ca Kế toán CHƯA NHẬN ĐỦ tiền: chưa xác nhận lần nào,
     * hoặc lần xác nhận mới nhất còn thiếu.
     */
    @Query("SELECT c FROM CashShift c WHERE c.closedAt IS NOT NULL "
         + "AND c.closedAt >= :tu AND c.closedAt < :den "
         + "AND (:chiChuaXacNhan = false OR c.verifiedAt IS NULL "
         + "     OR EXISTS (SELECT 1 FROM CashShiftReceipt r WHERE r.cashShift = c AND r.outstandingAfter > 0 "
         + "                AND NOT EXISTS (SELECT 1 FROM CashShiftReceipt r2 "
         + "                                WHERE r2.cashShift = c AND r2.id > r.id))) "
         + "ORDER BY c.closedAt DESC, c.id DESC")
    List<CashShift> locCaDaDong(@Param("tu") OffsetDateTime tu,
                                @Param("den") OffsetDateTime den,
                                @Param("chiChuaXacNhan") boolean chiChuaXacNhan);

    /** Khóa dòng ca: hai Kế toán cùng xác nhận một ca một lúc sẽ không cùng đọc số "còn phải nhận". */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM CashShift c WHERE c.id = :id")
    Optional<CashShift> khoaCa(@Param("id") Long id);

    /** Dashboard Admin: ca lệch quỹ có giờ đóng trong [tu, den), mới nhất trước. */
    List<CashShift> findByStatusAndClosedAtGreaterThanEqualAndClosedAtLessThanOrderByClosedAtDescIdDesc(
            CashShiftStatus status, OffsetDateTime tu, OffsetDateTime den);

    /** Dùng cho dashboard Admin: ca đang mở, ca lệch quỹ. */
    long countByStatus(CashShiftStatus status);
}
