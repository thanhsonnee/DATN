-- =============================================================================
-- V29 — BỎ expenses.receipt_url
--
-- Cột link chứng từ không dùng trong đồ án: không có chức năng upload hóa đơn,
-- giao diện web cũng không có ô nhập. Bỏ cho schema gọn.
-- =============================================================================
ALTER TABLE expenses DROP COLUMN IF EXISTS receipt_url;
