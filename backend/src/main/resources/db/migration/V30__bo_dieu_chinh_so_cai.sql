-- =============================================================================
-- V30 — BỎ BÚT TOÁN ĐIỀU CHỈNH THỦ CÔNG (ADJUST) CỦA SỔ CÁI BUỔI TẬP
--
-- Endpoint /credit-ledger/adjust chưa có màn hình nào gọi và không có luồng
-- nghiệp vụ nào sinh bút toán ADJUST. Bỏ để sổ cái chỉ còn 3 loại biến động:
--   GRANT   (cấp buổi khi kích hoạt hợp đồng)
--   CONSUME (trừ buổi khi buổi tập hoàn thành / hội viên vắng mặt)
--   EXPIRE  (thu hồi buổi còn dư khi hợp đồng hết hạn)
--
-- Điều kiện tiên quyết: không còn bút toán ADJUST. Kiểm tra trước khi chạy:
--   SELECT count(*) FROM session_credit_ledger WHERE entry_type = 'ADJUST';
-- Nếu có dòng nào thì migration dừng với lỗi ràng buộc — xử lý dữ liệu trước.
-- (Không thể DELETE: trigger của sổ cái chặn xóa.)
--
-- Cột reason và created_by được giữ nguyên (reason vẫn dùng để ghi chú nguồn
-- phát sinh; created_by hiện luôn NULL).
-- =============================================================================

ALTER TABLE session_credit_ledger DROP CONSTRAINT chk_scl_adjust;

ALTER TABLE session_credit_ledger DROP CONSTRAINT chk_scl_type;
ALTER TABLE session_credit_ledger ADD CONSTRAINT chk_scl_type CHECK (entry_type IN
    ('GRANT','CONSUME','EXPIRE'));

ALTER TABLE session_credit_ledger DROP CONSTRAINT chk_scl_delta_sign;
ALTER TABLE session_credit_ledger ADD CONSTRAINT chk_scl_delta_sign CHECK (
    (entry_type = 'GRANT'               AND delta > 0) OR
    (entry_type IN ('CONSUME','EXPIRE') AND delta < 0)
);
