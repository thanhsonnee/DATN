-- =============================================================================
-- V44 -- Cho phep bao luu co hieu luc ngay trong ngay (khong bat buoc bao truoc).
--
-- Truoc day 'membership.freeze.min-advance-days' = 3: hoi vien phai xin bao luu
-- truoc it nhat 3 ngay. Nay dat 0: yeu cau co ngay bat dau la hom nay van duoc
-- chap nhan, sau khi le tan duyet thi hop dong chuyen FROZEN ngay.
-- Admin van co the tang lai gia tri nay qua API /api/v1/settings.
-- =============================================================================

UPDATE system_settings
   SET setting_value = '0',
       description   = 'Phai bao truoc it nhat so ngay nay moi duoc bao luu goi tap (0 = duoc bao luu ngay trong ngay)',
       updated_at    = now()
 WHERE setting_key = 'membership.freeze.min-advance-days';
