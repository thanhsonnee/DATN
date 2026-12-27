-- =============================================================================
-- V46 — BỎ nhóm SALARY khỏi expenses.category
--
-- Không giao diện hay code nào tạo khoản chi nhóm SALARY: lương được tính từ
-- bảng lương (payroll_runs) và cộng riêng vào báo cáo lãi lỗ/dashboard. Giữ
-- SALARY trong expenses chỉ mở đường cho việc tính lương hai lần.
--
-- Nếu migration dừng ở bước kiểm tra, xử lý các dòng này trước (đổi sang OTHER
-- hoặc xóa nếu trùng với bảng lương):
--   SELECT id, title, amount, spent_at FROM expenses WHERE category = 'SALARY';
-- =============================================================================
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM expenses WHERE category = 'SALARY') THEN
        RAISE EXCEPTION 'V46: con expenses nhom SALARY, xu ly truoc khi migrate';
    END IF;
END $$;

ALTER TABLE expenses DROP CONSTRAINT chk_exp_category;
ALTER TABLE expenses ADD CONSTRAINT chk_exp_category CHECK (category IN
    ('RENT','UTILITIES','EQUIPMENT_MAINTENANCE','SUPPLIES','MARKETING','OTHER'));
