-- =============================================================================
-- V47 -- Bo cac trang thai va cot khong con dung
--
--   · invoices.status     : bo OVERDUE, CANCELLED (khong co luong nghiep vu nao gan)
--   · payroll_runs.status : bo CANCELLED (khong co luong nghiep vu nao gan)
--   · payroll_items       : bo manually_edited, suy ra duoc tu thuong/phat/ghi chu
--                           (luc moi tinh luong ca ba deu trong)
-- =============================================================================

-- ---- invoices ---------------------------------------------------------------
-- Dua du lieu cu ve trang thai dung voi so tien da thu TRUOC khi siet rang buoc.
UPDATE invoices
   SET status = CASE
                    WHEN paid_amount >= total_amount THEN 'PAID'
                    WHEN paid_amount > 0             THEN 'PARTIALLY_PAID'
                    ELSE 'UNPAID'
                END,
       updated_at = now()
 WHERE status IN ('OVERDUE', 'CANCELLED');

ALTER TABLE invoices DROP CONSTRAINT chk_inv_status;
ALTER TABLE invoices ADD CONSTRAINT chk_inv_status CHECK (status IN
    ('UNPAID', 'PARTIALLY_PAID', 'PAID'));

DROP INDEX idx_inv_unpaid;
CREATE INDEX idx_inv_unpaid ON invoices (due_date)
    WHERE status IN ('UNPAID', 'PARTIALLY_PAID');

-- ---- payroll_runs -----------------------------------------------------------
ALTER TABLE payroll_runs DROP CONSTRAINT chk_pr_status;
ALTER TABLE payroll_runs ADD CONSTRAINT chk_pr_status CHECK (status IN
    ('DRAFT', 'APPROVED', 'PAID'));

-- Moi thang chi mot bang luong, khong con ngoai le cho bang luong da huy
DROP INDEX uq_pr_period;
CREATE UNIQUE INDEX uq_pr_period ON payroll_runs (period_month, period_year);

-- ---- payroll_items ----------------------------------------------------------
ALTER TABLE payroll_items DROP COLUMN manually_edited;
