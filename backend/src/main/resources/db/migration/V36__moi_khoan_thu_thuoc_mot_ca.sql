-- =============================================================================
-- V36 — Mọi khoản thu thành công đều phải thuộc một ca thu ngân
--
-- Trước đây chỉ tiền mặt bắt buộc gắn ca (chk_pay_cash_shift ở V6); chuyển khoản
-- để trống cash_shift_id và việc đối soát phải suy ngược từ người thu + khoảng
-- giờ mở–đóng ca. Nay mọi khoản thu SUCCEEDED, bất kể hình thức, đều phải có
-- cash_shift_id: biết ngay lễ tân nào thu trong ca nào mà không phải suy diễn.
-- Phần tiền mặt kỳ vọng của ca vẫn chỉ cộng các khoản CASH.
--
-- Dữ liệu cũ: khoản thu chưa có ca (chuyển khoản...) được gắn vào ca GẦN NHẤT
-- của chính nhân viên đã nhận (payments.received_by), ưu tiên ca mở trước thời
-- điểm thu, nếu không có thì lấy ca gần nhất tính theo thời gian.
-- Khoản nào không gắn được (người nhận không có ca nào) thì migration dừng với
-- thông báo rõ ràng — xử lý dữ liệu đó trước rồi chạy lại.
-- =============================================================================

UPDATE payments p
SET cash_shift_id = (
    SELECT cs.id
    FROM cash_shifts cs
    JOIN employees e ON e.id = cs.employee_id
    JOIN users u     ON u.person_id = e.person_id
    WHERE u.id = p.received_by
    ORDER BY (cs.opened_at <= p.paid_at) DESC,
             abs(extract(epoch FROM (cs.opened_at - p.paid_at))) ASC,
             cs.id DESC
    LIMIT 1
)
WHERE p.cash_shift_id IS NULL
  AND p.status = 'SUCCEEDED';

DO $$
DECLARE
    so_khoan INTEGER;
BEGIN
    SELECT count(*) INTO so_khoan
    FROM payments
    WHERE status = 'SUCCEEDED' AND cash_shift_id IS NULL;
    IF so_khoan > 0 THEN
        RAISE EXCEPTION
            'V36: con % khoan thu SUCCEEDED khong gan duoc ca (nguoi nhan khong co ca nao). '
            'Xu ly du lieu nay truoc: SELECT id, payment_no, received_by, paid_at FROM payments '
            'WHERE status = ''SUCCEEDED'' AND cash_shift_id IS NULL;', so_khoan;
    END IF;
END $$;

ALTER TABLE payments DROP CONSTRAINT chk_pay_cash_shift;
ALTER TABLE payments ADD CONSTRAINT chk_pay_shift CHECK (
    status <> 'SUCCEEDED' OR cash_shift_id IS NOT NULL
);

COMMENT ON COLUMN payments.cash_shift_id IS
    'Ca thu ngan thu khoan nay. Bat buoc voi moi khoan SUCCEEDED (moi hinh thuc)';
