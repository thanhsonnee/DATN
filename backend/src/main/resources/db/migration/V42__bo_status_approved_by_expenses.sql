-- =============================================================================
-- V42 — BỎ expenses.status và expenses.approved_by
--
-- Hệ thống không có luồng duyệt chi: ExpenseService luôn ghi khoản chi ở trạng
-- thái APPROVED và gán approved_by = chính người nhập. PENDING/REJECTED không có
-- code nào dùng, giao diện không hiển thị, không báo cáo nào lọc theo trạng thái.
-- Bỏ cho schema khớp với hành vi thật. DROP COLUMN kéo theo chk_exp_status.
-- =============================================================================
ALTER TABLE expenses
    DROP COLUMN IF EXISTS status,
    DROP COLUMN IF EXISTS approved_by;
