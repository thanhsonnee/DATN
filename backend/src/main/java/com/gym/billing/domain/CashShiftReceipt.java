package com.gym.billing.domain;

import com.gym.identity.domain.User;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * Một lần Kế toán nhận tiền của một ca thu ngân: nhận bao nhiêu, còn thiếu bao nhiêu và lý do
 * nếu thiếu. Một ca có thể có nhiều lần (nhận thiếu trước, nhận bổ sung sau).
 */
@Entity
@Table(name = "cash_shift_receipts")
@Getter
@Setter
public class CashShiftReceipt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cash_shift_id", nullable = false)
    private CashShift cashShift;

    /** Số tiền nhận trong lần này. */
    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    /** Số còn thiếu của cả ca SAU lần nhận này; 0 là đã nhận đủ. */
    @Column(name = "outstanding_after", nullable = false, precision = 14, scale = 2)
    private BigDecimal outstandingAfter;

    @Column(length = 255)
    private String reason;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "received_by", nullable = false)
    private User receivedBy;

    @Column(name = "received_at", nullable = false)
    private OffsetDateTime receivedAt = OffsetDateTime.now();
}
