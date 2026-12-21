-- =============================================================================
-- V35 -- bo bang revenue_schedules
-- =============================================================================
-- Bo cach chia doanh thu goi tap ra tung thang (ke toan don tich).
-- Doanh thu thang nay = tong payments SUCCEEDED co paid_at trong thang.
-- Bao luu chi con keo dai registrations.end_date, khong con lich doanh thu de doi theo.
-- DROP TABLE tu xoa cac chi muc idx_rs_* va trigger trg_revenue_schedules_updated_at.
DROP TABLE revenue_schedules;
