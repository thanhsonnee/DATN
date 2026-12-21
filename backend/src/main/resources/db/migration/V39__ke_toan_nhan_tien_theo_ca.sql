-- =============================================================================
-- V39 — Kế toán ghi nhận số tiền THỰC NHẬN của từng ca (nhận đủ / nhận thiếu + lý do)
--
-- Trước đây Kế toán chỉ bấm "đã nhận đủ" cho cả ca (cash_shifts.verified_*). Nay mỗi lần
-- Kế toán nhận tiền của một ca là một dòng ở đây: nhận bao nhiêu, còn thiếu bao nhiêu và
-- lý do nếu thiếu. Một ca có thể có nhiều dòng (nhận thiếu trước, nhận bổ sung sau), nên
-- lý do thiếu được giữ lại theo từng lần để Admin xem lại.
--
--   · Chưa có dòng nào           → ca chưa xác nhận
--   · Dòng mới nhất còn thiếu > 0 → nhận thiếu
--   · Dòng mới nhất thiếu = 0     → đã nhận đủ
-- cash_shifts.verified_by/verified_at vẫn giữ: "đã có ít nhất một lần xác nhận" (BillingService
-- dùng nó để đưa tiền đầu ca về 0) và trỏ tới lần xác nhận mới nhất.
-- =============================================================================

CREATE TABLE cash_shift_receipts (
    id                BIGSERIAL PRIMARY KEY,
    cash_shift_id     BIGINT        NOT NULL REFERENCES cash_shifts(id),
    -- Số tiền Kế toán nhận trong lần này
    amount            NUMERIC(14,2) NOT NULL,
    -- Số còn thiếu của cả ca SAU lần nhận này (0 = đã nhận đủ)
    outstanding_after NUMERIC(14,2) NOT NULL,
    reason            VARCHAR(255),
    received_by       BIGINT        NOT NULL REFERENCES users(id),
    received_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),

    CONSTRAINT chk_csr_amount      CHECK (amount >= 0),
    CONSTRAINT chk_csr_outstanding CHECK (outstanding_after >= 0),
    -- Còn thiếu thì bắt buộc có lý do
    CONSTRAINT chk_csr_reason      CHECK (
        outstanding_after = 0 OR (reason IS NOT NULL AND btrim(reason) <> ''))
);

CREATE INDEX idx_csr_shift ON cash_shift_receipts (cash_shift_id, id);

-- Ca đã được xác nhận theo cách cũ = đã nhận đủ toàn bộ tiền thu của ca
INSERT INTO cash_shift_receipts (cash_shift_id, amount, outstanding_after, received_by, received_at)
SELECT cs.id,
       COALESCE((SELECT SUM(p.amount) FROM payments p
                 WHERE p.cash_shift_id = cs.id AND p.status = 'SUCCEEDED'), 0),
       0, cs.verified_by, cs.verified_at
FROM cash_shifts cs
WHERE cs.verified_at IS NOT NULL;
