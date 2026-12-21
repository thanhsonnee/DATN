-- =============================================================================
-- V40 — Bỏ hình thức thanh toán VIETQR và GATEWAY của payments.method
--
-- VIETQR chỉ là một cách chuyển khoản (hệ thống không sinh mã QR hay gọi dịch vụ
-- nào) nên gộp vào BANK_TRANSFER. GATEWAY chưa có màn hình hay luồng nào dùng
-- (không có cổng thanh toán).
--
-- Dữ liệu cũ: các khoản thu VIETQR đổi thành BANK_TRANSFER. Nếu còn dòng GATEWAY
-- thì ADD CONSTRAINT bên dưới sẽ dừng migration với lỗi — xử lý dữ liệu trước:
--   SELECT id, payment_no FROM payments WHERE method = 'GATEWAY';
-- Không đụng tới expenses.payment_method: chk_exp_method (V9) vốn không có 2 giá trị này.
-- =============================================================================

UPDATE payments SET method = 'BANK_TRANSFER' WHERE method = 'VIETQR';

ALTER TABLE payments DROP CONSTRAINT chk_pay_method;
ALTER TABLE payments ADD CONSTRAINT chk_pay_method CHECK (method IN
    ('CASH','BANK_TRANSFER','CARD_POS','E_WALLET'));
