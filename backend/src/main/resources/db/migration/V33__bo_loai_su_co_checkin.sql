-- V33 — bo "loai su co" khoi check-in. Chi giu ghi chu ly do (incident_note) cho luot bi tu choi.
-- incident_handled_by chua tung duoc dung o dau, bo cung.
DROP INDEX IF EXISTS idx_ci_incident;
ALTER TABLE check_ins DROP CONSTRAINT IF EXISTS chk_ci_incident;
ALTER TABLE check_ins DROP COLUMN incident_type;
ALTER TABLE check_ins DROP COLUMN incident_handled_by;

-- Het phat hien "quet lai qua nhanh" nen khong con tham so cua no
DELETE FROM system_settings WHERE setting_key = 'checkin.duplicate-scan-window-minutes';

-- ---- Bo ket qua ALLOWED_OVERRIDE (le tan khong con quyen cho vao khi con no) ----
-- Luot da ghi truoc day coi nhu ALLOWED de khong mat lich su.
UPDATE check_ins SET result = 'ALLOWED' WHERE result = 'ALLOWED_OVERRIDE';
ALTER TABLE check_ins DROP CONSTRAINT IF EXISTS chk_ci_override;

-- ---- Bo danh sach han che (BLACKLISTED / DENIED_SUSPECT): khong co chuc nang nao dat trang thai nay ----
-- Luot DENIED_SUSPECT cu giu lai duoi dang bi tu choi thu cong (ly do van nam trong incident_note).
UPDATE check_ins SET result = 'DENIED_MANUAL' WHERE result = 'DENIED_SUSPECT';
UPDATE members   SET status = 'ACTIVE'        WHERE status = 'BLACKLISTED';

ALTER TABLE check_ins DROP CONSTRAINT chk_ci_result;
ALTER TABLE check_ins ADD CONSTRAINT chk_ci_result CHECK (result IN
    ('ALLOWED','DENIED_EXPIRED','DENIED_FROZEN','DENIED_UNPAID',
     'DENIED_NOT_FOUND','DENIED_ALREADY_INSIDE','DENIED_MANUAL'));

ALTER TABLE check_ins DROP CONSTRAINT chk_ci_registration;
ALTER TABLE check_ins ADD CONSTRAINT chk_ci_registration CHECK (
    result <> 'ALLOWED' OR method = 'DAY_PASS' OR registration_id IS NOT NULL
);

ALTER TABLE members DROP CONSTRAINT chk_members_status;
ALTER TABLE members ADD CONSTRAINT chk_members_status CHECK (status IN ('ACTIVE'));
