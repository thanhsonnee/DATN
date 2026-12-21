-- =============================================================================
-- V41 — Bỏ 5 cột "cổng thanh toán" của payments
--
--   provider, provider_txn_id, transfer_content, bank_account, raw_payload
--
-- Thiết kế ban đầu dành cho tích hợp cổng thanh toán/webhook (chống ghi trùng khi
-- webhook gửi lại, lưu nguyên payload để tra soát). Hệ thống không có cổng nào:
-- thu ngân tự ghi nhận từng khoản (BillingService.thuTien) nên không code nào
-- ghi/đọc các cột này; transfer_content chỉ được ghi nếu gọi API trực tiếp và
-- không màn hình nào gửi hay hiển thị.
--
-- DROP COLUMN xóa luôn dữ liệu trong cột. Kiểm tra trước khi chạy nếu cần giữ:
--   SELECT id, payment_no FROM payments
--    WHERE provider IS NOT NULL OR provider_txn_id IS NOT NULL
--       OR transfer_content IS NOT NULL OR bank_account IS NOT NULL
--       OR raw_payload IS NOT NULL;
-- =============================================================================

DROP INDEX IF EXISTS uq_pay_provider_txn;

ALTER TABLE payments
    DROP COLUMN provider,
    DROP COLUMN provider_txn_id,
    DROP COLUMN transfer_content,
    DROP COLUMN bank_account,
    DROP COLUMN raw_payload;
