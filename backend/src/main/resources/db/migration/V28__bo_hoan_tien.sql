-- =============================================================================
-- V28 — BỎ HOÀN TIỀN (refund)
--
-- Chức năng hoàn tiền không dùng trong đồ án: endpoint /refund chưa có màn hình
-- nào gọi, và hoàn tiền cũng không đảo lịch doanh thu nên chưa hoàn chỉnh.
-- Bỏ toàn bộ dấu vết ở DB để schema gọn:
--   · payments: payment_type, refund_of_payment_id, refund_reason,
--               refund_penalty, approved_by (chỉ dùng cho hoàn tiền)
--   · memberships.is_refundable (chỉ lưu/hiển thị, không chặn gì)
--   · giá trị REFUNDED của invoices.status và registrations.status
--   · giá trị REFUND của session_credit_ledger.entry_type
--
-- LƯU Ý: DROP COLUMN trong Postgres tự xóa mọi CHECK có nhắc tới cột đó, nên
-- các ràng buộc còn giá trị nghiệp vụ được tạo lại ở dưới (chk_pay_amount_positive).
--
-- Điều kiện tiên quyết: không còn dữ liệu hoàn tiền. Kiểm tra trước khi chạy:
--   SELECT count(*) FROM payments WHERE payment_type = 'REFUND';
--   SELECT count(*) FROM invoices WHERE status = 'REFUNDED';
--   SELECT count(*) FROM registrations WHERE status = 'REFUNDED';
--   SELECT count(*) FROM session_credit_ledger WHERE entry_type = 'REFUND';
-- Nếu có dòng nào thì migration dừng với lỗi ràng buộc — xử lý dữ liệu trước.
-- =============================================================================

-- ---- payments ---------------------------------------------------------------
-- Xóa cột kéo theo chk_pay_type, chk_pay_amount_sign, chk_pay_refund.
ALTER TABLE payments
    DROP COLUMN payment_type,
    DROP COLUMN refund_of_payment_id,
    DROP COLUMN refund_reason,
    DROP COLUMN refund_penalty,
    DROP COLUMN approved_by;

-- Khi không còn hoàn tiền (bút toán âm), mọi khoản thu đều dương.
ALTER TABLE payments
    ADD CONSTRAINT chk_pay_amount_positive CHECK (amount > 0);

-- ---- memberships ------------------------------------------------------------
ALTER TABLE memberships DROP COLUMN is_refundable;

-- ---- invoices.status: bỏ REFUNDED -------------------------------------------
ALTER TABLE invoices DROP CONSTRAINT chk_inv_status;
ALTER TABLE invoices ADD CONSTRAINT chk_inv_status CHECK (status IN
    ('UNPAID','PARTIALLY_PAID','PAID','OVERDUE','CANCELLED'));

-- ---- registrations.status: bỏ REFUNDED --------------------------------------
ALTER TABLE registrations DROP CONSTRAINT chk_reg_status;
ALTER TABLE registrations ADD CONSTRAINT chk_reg_status CHECK (status IN
    ('PENDING_PAYMENT','ACTIVE','FROZEN','COMPLETED','CANCELLED'));

-- ---- session_credit_ledger.entry_type: bỏ REFUND ----------------------------
ALTER TABLE session_credit_ledger DROP CONSTRAINT chk_scl_type;
ALTER TABLE session_credit_ledger ADD CONSTRAINT chk_scl_type CHECK (entry_type IN
    ('GRANT','CONSUME','EXPIRE','ADJUST'));

ALTER TABLE session_credit_ledger DROP CONSTRAINT chk_scl_delta_sign;
ALTER TABLE session_credit_ledger ADD CONSTRAINT chk_scl_delta_sign CHECK (
    (entry_type = 'GRANT'               AND delta > 0) OR
    (entry_type IN ('CONSUME','EXPIRE') AND delta < 0) OR
    (entry_type = 'ADJUST'              AND delta <> 0)
);
