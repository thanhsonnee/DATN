-- =============================================================================
-- V43 — Thêm số lượng cho thiết bị
--
-- equipment là bản rút gọn: 1 dòng = 1 loại/khu thiết bị (vd. "Máy chạy bộ" ở khu cardio), nên
-- cần cột số lượng để biết loại đó có bao nhiêu cái. Trạng thái (ACTIVE/NEEDS_REPAIR...) vẫn
-- áp dụng cho cả dòng, chưa theo dõi từng cái riêng lẻ. Dòng cũ mặc định 1 cái.
-- =============================================================================

ALTER TABLE equipment
    ADD COLUMN quantity INTEGER NOT NULL DEFAULT 1,
    ADD CONSTRAINT chk_equipment_quantity CHECK (quantity >= 1);
