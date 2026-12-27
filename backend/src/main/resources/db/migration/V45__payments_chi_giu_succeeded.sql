-- =============================================================================
-- V45 — payments.status chỉ còn giá trị SUCCEEDED
--
-- Mọi khoản thu đều được ghi nhận khi tiền đã vào quỹ (BillingService luôn gán
-- SUCCEEDED); INITIATED/PENDING/FAILED/EXPIRED là dấu vết của luồng cổng thanh
-- toán đã bỏ ở V40/V41, không code nào còn đặt. Giữ cột status để các truy vấn
-- doanh thu vẫn lọc tường minh, nhưng ràng buộc lại chỉ cho phép SUCCEEDED.
--
-- Nếu migration dừng ở bước kiểm tra, xử lý các dòng này trước:
--   SELECT id, payment_no, status FROM payments WHERE status <> 'SUCCEEDED';
-- =============================================================================
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM payments WHERE status <> 'SUCCEEDED') THEN
        RAISE EXCEPTION 'V45: con payments co status khac SUCCEEDED, xu ly truoc khi migrate';
    END IF;
END $$;

ALTER TABLE payments DROP CONSTRAINT chk_pay_status;
ALTER TABLE payments ADD CONSTRAINT chk_pay_status CHECK (status = 'SUCCEEDED');
ALTER TABLE payments ALTER COLUMN status SET DEFAULT 'SUCCEEDED';
