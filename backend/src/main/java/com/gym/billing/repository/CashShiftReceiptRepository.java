package com.gym.billing.repository;

import com.gym.billing.domain.CashShiftReceipt;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface CashShiftReceiptRepository extends JpaRepository<CashShiftReceipt, Long> {

    /** Các lần nhận tiền của một ca, cũ trước mới sau. */
    List<CashShiftReceipt> findByCashShiftIdOrderByIdAsc(Long cashShiftId);

    /** Như trên nhưng cho nhiều ca một lượt — màn danh sách, tránh gọi từng ca. */
    List<CashShiftReceipt> findByCashShiftIdInOrderByIdAsc(Collection<Long> cashShiftIds);
}
