-- =============================================================================
-- V37 — Bỏ khái niệm "hủy muộn"
--
-- pt_sessions.is_late_cancel chỉ là cờ đánh dấu, không gắn với phạt, trừ buổi hay
-- tính công nào — chỉ hiện thêm chữ "(hủy muộn)" trên giao diện. Quy tắc nghiệp vụ
-- thật là: hủy buổi chỉ được TRƯỚC giờ hẹn bắt đầu (cố định trong code), nên khóa
-- cấu hình ngưỡng giờ cũng không còn dùng.
-- =============================================================================

ALTER TABLE pt_sessions DROP COLUMN is_late_cancel;

DELETE FROM system_settings WHERE setting_key = 'pt.cancel.min-hours-before';
