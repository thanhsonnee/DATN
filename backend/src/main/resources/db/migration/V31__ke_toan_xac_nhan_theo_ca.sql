-- =============================================================================
-- V31 — Kế toán xác nhận "đã nhận đủ tiền" theo TỪNG CA của lễ tân
--
-- Thay cho cơ chế xác nhận gộp theo ngày ở V25 (payments.reconciled_*): kế toán
-- cần biết ca nào do lễ tân nào thu và xác nhận riêng từng ca. Trạng thái xác
-- nhận nay nằm hoàn toàn ở cash_shifts; khoản thu thuộc ca nào được suy ra từ
-- người thu (payments.received_by) + khoảng thời gian mở–đóng ca.
--
-- `verified_by` đã có từ V6 nhưng chưa từng được ghi — chỉ thiếu thời điểm xác nhận.
-- =============================================================================

ALTER TABLE cash_shifts ADD COLUMN verified_at TIMESTAMPTZ;

-- Người xác nhận và thời điểm xác nhận luôn đi cùng nhau; chỉ ca đã đóng mới xác nhận được.
ALTER TABLE cash_shifts ADD CONSTRAINT chk_cs_verified CHECK (
    (verified_by IS NULL) = (verified_at IS NULL)
    AND (verified_by IS NULL OR closed_at IS NOT NULL)
);

-- Bỏ đối soát theo ngày ở mức khoản thu (V6 tạo reconciled_at, V25 thêm reconciled_by)
DROP INDEX IF EXISTS idx_payments_reconcile_lookup;
ALTER TABLE payments DROP COLUMN reconciled_by;
ALTER TABLE payments DROP COLUMN reconciled_at;

-- Tra cứu ca đã đóng theo ngày đóng / chưa xác nhận
CREATE INDEX idx_cs_closed_at ON cash_shifts (closed_at DESC) WHERE closed_at IS NOT NULL;
