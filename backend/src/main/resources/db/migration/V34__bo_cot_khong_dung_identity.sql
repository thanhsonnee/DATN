-- V34 — bo 5 cot identity khong con dung den (khong code nao doc/ghi)
--   persons: card_uid, card_issued_at, qr_secret_enc (RFID da bo; QR dong khong dung khoa rieng tung nguoi)
--   users:   locked_until, email_verified_at
-- DROP COLUMN tu xoa index uq_persons_card_uid. users.locked_reason GIU LAI vi
-- AuthService dung no trong thong bao khi status = LOCKED va chk_users_locked can no.
ALTER TABLE persons
    DROP COLUMN card_uid,
    DROP COLUMN card_issued_at,
    DROP COLUMN qr_secret_enc;

ALTER TABLE users
    DROP COLUMN locked_until,
    DROP COLUMN email_verified_at;

-- users.last_login_at: chi duoc ghi, khong man hinh/API nao doc
ALTER TABLE users DROP COLUMN last_login_at;

-- members.referred_by (khong code nao dung) va members.status (chi con ACTIVE tu V33)
ALTER TABLE members
    DROP COLUMN referred_by,
    DROP COLUMN status;

-- employees: employment_type (chi ghi, khong doc), status (chi co ACTIVE, khong chuc nang
-- nghi viec), specialties (khong code nao ghi). DROP COLUMN tu xoa chk_emp_type, chk_emp_status.
ALTER TABLE employees
    DROP COLUMN employment_type,
    DROP COLUMN status,
    DROP COLUMN specialties;

-- memberships.pt_value_ratio: chi duoc nhap + validate, khong code doanh thu nao doc.
-- DROP COLUMN tu xoa chk_ms_pt_ratio.
ALTER TABLE memberships DROP COLUMN pt_value_ratio;

-- registrations.discount_approved_by: khong code nao ghi/doc (chua co luong duyet giam gia)
ALTER TABLE registrations DROP COLUMN discount_approved_by;

-- registrations.closed_at, close_reason: chi ghi (EXPIRED) o job het han, khong noi nao doc;
-- thong tin suy ra duoc tu status = COMPLETED va end_date.
ALTER TABLE registrations
    DROP COLUMN closed_at,
    DROP COLUMN close_reason;

-- registrations.activated_at: chi ghi, khong noi nao doc (thoi diem thanh toan tra cuu o payments)
ALTER TABLE registrations DROP COLUMN activated_at;

-- registrations.freeze_attachment_key, freeze_ended_early_at: khong co luong upload minh chung
-- va khong co chuc nang ket thuc bao luu som, nen khong code nao ghi/doc.
ALTER TABLE registrations
    DROP COLUMN freeze_attachment_key,
    DROP COLUMN freeze_ended_early_at;

-- check_ins.method: code chi ghi QR_DYNAMIC, khong bao gio DAY_PASS, khong noi nao doc.
-- DROP COLUMN tu xoa chk_ci_method va chk_ci_registration (co nhac toi method) nen tao lai
-- chk_ci_registration: luot ALLOWED bat buoc gan voi mot hop dong.
ALTER TABLE check_ins DROP COLUMN method;
ALTER TABLE check_ins DROP CONSTRAINT IF EXISTS chk_ci_registration;
ALTER TABLE check_ins ADD CONSTRAINT chk_ci_registration CHECK (
    result <> 'ALLOWED' OR registration_id IS NOT NULL
);

-- check_ins.auto_closed: chi ghi, chua co thong ke nao doc (thong ke thoi luong tap chua ton tai)
ALTER TABLE check_ins DROP COLUMN auto_closed;

-- pt_sessions.session_type: UI khong cho chon loai buoi, thuc te luon PAID_PT; moi buoi hoan thanh
-- deu tru buoi cua hoi vien. DROP COLUMN tu xoa chk_pts_type.
ALTER TABLE pt_sessions DROP COLUMN session_type;

-- session_credit_ledger.created_by: luon NULL tu khi bo ADJUST (V30), khong code nao ghi/doc.
-- Trigger cua so cai chi chan UPDATE/DELETE dong, khong chan DROP COLUMN.
ALTER TABLE session_credit_ledger DROP COLUMN created_by;

-- invoices.issued_by (chi ghi), invoices.paid_at (chi ghi, trung payments.paid_at).
-- DROP COLUMN paid_at tu xoa chk_inv_paid_at.
ALTER TABLE invoices
    DROP COLUMN issued_by,
    DROP COLUMN paid_at;
