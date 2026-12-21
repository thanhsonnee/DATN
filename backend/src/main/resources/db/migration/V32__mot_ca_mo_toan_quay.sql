-- =============================================================================
-- V32 — Toàn phòng gym chỉ có MỘT ca thu ngân đang mở tại một thời điểm
--
-- Phòng gym chỉ có một quầy thu ngân, tại mỗi thời điểm do một lễ tân phụ trách.
-- Số tiền bàn giao giữa các ca là một con số duy nhất của quầy (ca mới được điền
-- sẵn tiền đầu ca bằng số đếm được lúc đóng ca gần nhất, bất kể ai đóng), nên hai
-- ca mở song song sẽ làm chuỗi bàn giao này mất nghĩa.
--
-- Ràng buộc cũ (V6) chỉ chặn MỖI NHÂN VIÊN có hai ca mở. Ràng buộc mới chặn ở mức
-- toàn quầy, bao hàm luôn ràng buộc cũ nên bỏ chỉ mục theo nhân viên.
--
-- Lưu ý: nếu CSDL đang có nhiều hơn một ca OPEN thì lệnh tạo chỉ mục sẽ lỗi.
-- Khi đó phải đóng các ca thừa trước (đếm tiền, đóng ca trên giao diện Thu ngân)
-- rồi chạy lại.
-- =============================================================================

-- Biểu thức hằng (1) cùng điều kiện WHERE: mọi dòng OPEN đều rơi vào cùng một khóa,
-- nên tối đa một dòng OPEN trong cả bảng.
CREATE UNIQUE INDEX uq_cs_one_open_per_counter ON cash_shifts ((1))
    WHERE status = 'OPEN';

DROP INDEX IF EXISTS uq_cs_open_per_employee;
