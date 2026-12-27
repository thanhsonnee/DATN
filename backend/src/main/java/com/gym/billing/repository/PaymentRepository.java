package com.gym.billing.repository;

import com.gym.billing.domain.Payment;
import com.gym.billing.domain.PaymentStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    List<Payment> findByInvoiceIdOrderByIdAsc(Long invoiceId);

    /**
     * Tổng tiền đã thu trong một ca, cộng MỌI hình thức thanh toán (tiền mặt, chuyển
     * khoản, thẻ...). Dùng để tính số phải có khi đóng ca.
     */
    @Query("SELECT COALESCE(SUM(p.amount), 0) FROM Payment p "
         + "WHERE p.cashShift.id = :shiftId AND p.status = :status")
    BigDecimal tongThuTrongCa(@Param("shiftId") Long shiftId, @Param("status") PaymentStatus status);

    /** Tổng đã thu của một hóa đơn, dùng để cập nhật lại số đã trả. */
    @Query("SELECT COALESCE(SUM(p.amount), 0) FROM Payment p "
         + "WHERE p.invoice.id = :invoiceId AND p.status = :status")
    BigDecimal tongDaThu(@Param("invoiceId") Long invoiceId, @Param("status") PaymentStatus status);

    /** Tổng tiền thực thu giữa 2 mốc thời gian. */
    @Query("SELECT COALESCE(SUM(p.amount), 0) FROM Payment p "
         + "WHERE p.status = :status "
         + "  AND p.paidAt >= :from AND p.paidAt <= :to")
    BigDecimal sumCollectedBetween(@Param("status") PaymentStatus status,
                                    @Param("from") java.time.OffsetDateTime from,
                                    @Param("to") java.time.OffsetDateTime to);

    /** Tổng tiền thực thu giữa 2 mốc thời gian, tách theo phương thức thanh toán. */
    @Query("SELECT p.method, COALESCE(SUM(p.amount), 0) FROM Payment p "
         + "WHERE p.status = :status "
         + "  AND p.paidAt >= :from AND p.paidAt <= :to "
         + "GROUP BY p.method ORDER BY p.method")
    List<Object[]> sumCollectedByMethodBetween(@Param("status") PaymentStatus status,
                                               @Param("from") java.time.OffsetDateTime from,
                                               @Param("to") java.time.OffsetDateTime to);

    /** Tổng doanh số do nhân viên thu/chốt trong khoảng thời gian. */
    @Query("SELECT COALESCE(SUM(p.amount), 0) FROM Payment p "
         + "WHERE p.status = :status "
         + "  AND p.receivedBy.id = :userId "
         + "  AND p.paidAt >= :from AND p.paidAt <= :to")
    BigDecimal sumCollectedByUserBetween(@Param("userId") Long userId,
                                         @Param("status") PaymentStatus status,
                                         @Param("from") java.time.OffsetDateTime from,
                                         @Param("to") java.time.OffsetDateTime to);

    /** Mọi khoản thu (MỌI hình thức) thành công của một ca, theo thứ tự thời gian. */
    @Query("SELECT p FROM Payment p "
         + "WHERE p.cashShift.id = :shiftId AND p.status = :status "
         + "ORDER BY p.paidAt ASC, p.id ASC")
    List<Payment> layKhoanThuCuaCa(@Param("shiftId") Long shiftId,
                                   @Param("status") PaymentStatus status);
}
