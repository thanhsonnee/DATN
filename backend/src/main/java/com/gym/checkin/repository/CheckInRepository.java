package com.gym.checkin.repository;

import com.gym.checkin.domain.CheckIn;
import com.gym.checkin.domain.CheckInResult;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

public interface CheckInRepository extends JpaRepository<CheckIn, Long> {

    List<CheckIn> findByMemberIdOrderByCheckedInAtDesc(Long memberId);

    /**
     * Lượt ĐANG THỰC SỰ MỞ của hội viên (đã được CHO VÀO — ALLOWED —
     * và chưa Checkout) — dùng để chặn quét vào lần hai khi chưa ra.
     *
     * <p>Cố ý lọc theo {@code result}: lượt bị TỪ CHỐI (DENIED_*) cũng có
     * {@code checkedOutAt = null} (đơn giản vì cột đó không áp dụng cho lượt không được
     * vào), nhưng KHÔNG có nghĩa là hội viên "đang ở trong phòng". Nếu không lọc, lượt bị
     * từ chối gần nhất sẽ bị hiểu nhầm thành "đang mở", khiến lượt hợp lệ ngay sau đó (vd.
     * vừa nộp tiền xong quét lại) bị chặn oan thành DENIED_ALREADY_INSIDE.
     */
    @Query("SELECT c FROM CheckIn c WHERE c.member.id = :memberId AND c.checkedOutAt IS NULL "
         + "  AND c.result = com.gym.checkin.domain.CheckInResult.ALLOWED "
         + "ORDER BY c.checkedInAt DESC")
    List<CheckIn> timCacLuotDangMoThucSu(@Param("memberId") Long memberId);

    /** Lượt gần nhất, kể cả đã ra — dùng để phát hiện quét lại quá nhanh. */
    Optional<CheckIn> findFirstByMemberIdOrderByCheckedInAtDesc(Long memberId);

    /** Ai đang ở trong phòng tập ngay lúc này. */
    @Query("SELECT c FROM CheckIn c "
         + "WHERE c.checkedOutAt IS NULL "
         + "  AND c.result = com.gym.checkin.domain.CheckInResult.ALLOWED "
         + "ORDER BY c.checkedInAt DESC")
    List<CheckIn> dangTrongPhongTap();

    /** Lượt quên quét lúc về, để job đêm tự đóng. */
    @Query("SELECT c FROM CheckIn c "
         + "WHERE c.checkedOutAt IS NULL AND c.checkedInAt < :truoc "
         + "  AND c.result = com.gym.checkin.domain.CheckInResult.ALLOWED")
    List<CheckIn> timLuotQuenCheckOut(@Param("truoc") OffsetDateTime truoc);

    long countByResultAndCheckedInAtAfter(CheckInResult result, OffsetDateTime tuNgay);

    /** Tổng lượt quét (cho vào lẫn bị chặn) từ một mốc thời gian — dùng cho dashboard Admin. */
    long countByCheckedInAtAfter(OffsetDateTime tuNgay);

    /** Lượt bị chặn (mọi lý do DENIED_*) từ một mốc thời gian. */
    @Query("SELECT COUNT(c) FROM CheckIn c WHERE c.checkedInAt >= :tuNgay "
         + "  AND c.result <> com.gym.checkin.domain.CheckInResult.ALLOWED")
    long countBiTuChoiAfter(@Param("tuNgay") OffsetDateTime tuNgay);

    /** Số lượt theo từng kết quả trong khoảng [tu, den) — cho báo cáo check-in của Admin. */
    @Query("SELECT c.result, COUNT(c) FROM CheckIn c "
         + "WHERE c.checkedInAt >= :tu AND c.checkedInAt < :den GROUP BY c.result")
    List<Object[]> demTheoKetQua(@Param("tu") OffsetDateTime tu, @Param("den") OffsetDateTime den);

    /**
     * Các lượt bị từ chối trong khoảng [tu, den), mới nhất trước. Nạp sẵn hội viên và
     * người xử lý (lễ tân) để dựng danh sách mà không phát sinh N+1 truy vấn.
     */
    @Query("SELECT c FROM CheckIn c "
         + "JOIN FETCH c.member m JOIN FETCH m.person "
         + "LEFT JOIN FETCH c.verifiedBy v LEFT JOIN FETCH v.person "
         + "WHERE c.checkedInAt >= :tu AND c.checkedInAt < :den "
         + "  AND c.result <> com.gym.checkin.domain.CheckInResult.ALLOWED "
         + "ORDER BY c.checkedInAt DESC")
    List<CheckIn> timLuotBiTuChoi(@Param("tu") OffsetDateTime tu, @Param("den") OffsetDateTime den,
                                  Pageable pageable);
}
