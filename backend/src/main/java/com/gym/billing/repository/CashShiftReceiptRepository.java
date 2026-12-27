package com.gym.billing.repository;

import com.gym.billing.domain.CashShiftReceipt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;

public interface CashShiftReceiptRepository extends JpaRepository<CashShiftReceipt, Long> {

    /** Các lần nhận tiền của một ca, cũ trước mới sau. */
    List<CashShiftReceipt> findByCashShiftIdOrderByIdAsc(Long cashShiftId);

    /** Như trên nhưng cho nhiều ca một lượt — màn danh sách, tránh gọi từng ca. */
    List<CashShiftReceipt> findByCashShiftIdInOrderByIdAsc(Collection<Long> cashShiftIds);

    /**
     * Các lần Kế toán nhận THIẾU (còn thiếu > 0) của ca có giờ đóng trong [tu, den) — dashboard Admin.
     * Mới nhất trước.
     */
    @Query("SELECT r FROM CashShiftReceipt r WHERE r.outstandingAfter > 0 "
         + "AND r.cashShift.closedAt >= :tu AND r.cashShift.closedAt < :den "
         + "ORDER BY r.cashShift.closedAt DESC, r.id DESC")
    List<CashShiftReceipt> findNhanThieuTrongKy(@Param("tu") OffsetDateTime tu,
                                                @Param("den") OffsetDateTime den);
}
