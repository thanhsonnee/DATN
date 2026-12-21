-- =============================================================================
-- V38 — Bỏ trạng thái CANCELLED của hợp đồng và của bảo lưu
--
-- registrations.status = 'CANCELLED' và registrations.freeze_status = 'CANCELLED'
-- chưa có luồng nghiệp vụ nào đặt (không có chức năng hủy hợp đồng; job đêm cũng
-- không tự hủy hợp đồng chờ thanh toán). Chỉ còn tồn tại trong enum và CHECK.
-- Không đụng tới CANCELLED của pt_sessions, invoices, payroll_runs — các bảng đó
-- đang dùng thật.
-- =============================================================================

ALTER TABLE registrations DROP CONSTRAINT chk_reg_status;
ALTER TABLE registrations ADD CONSTRAINT chk_reg_status CHECK (status IN
    ('PENDING_PAYMENT','ACTIVE','FROZEN','COMPLETED'));

ALTER TABLE registrations DROP CONSTRAINT chk_freeze_status;
ALTER TABLE registrations ADD CONSTRAINT chk_freeze_status CHECK (freeze_status IS NULL OR freeze_status IN
    ('PENDING','APPROVED','REJECTED','ACTIVE','ENDED'));
