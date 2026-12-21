import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '@/api/client'
import type {
  RevenueReport,
  PayrollRun,
  PayrollItem,
  Expense,
  ExpenseCategory,
  ProfitLossReport,
  PaymentMethod,
  PaymentLine,
  CaDoiSoat,
} from '@/api/types-cde'

// =============================================================================
// E3: Doanh thu theo tháng
// =============================================================================

export function useRevenueReport(month: number, year: number) {
  return useQuery({
    queryKey: ['finance', 'revenue-report', month, year],
    queryFn: () =>
      api.get<RevenueReport>(`/finance/revenue/report?month=${month}&year=${year}`),
  })
}

// =============================================================================
// E4: Bảng lương (Payroll Runs)
// =============================================================================

export function usePayrollRuns() {
  return useQuery({
    queryKey: ['finance', 'payrolls'],
    queryFn: () => api.get<PayrollRun[]>('/finance/payrolls'),
  })
}

export function usePayrollDetail(id: number | null) {
  return useQuery({
    queryKey: ['finance', 'payrolls', id],
    queryFn: () => api.get<PayrollRun>(`/finance/payrolls/${id}`),
    enabled: !!id,
  })
}

export function useCalculatePayroll() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (body: { periodMonth: number; periodYear: number }) =>
      api.post<PayrollRun>('/finance/payrolls/calculate', body),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['finance', 'payrolls'] })
    },
  })
}

export function useUpdatePayrollItem() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: ({
      itemId,
      ...body
    }: {
      itemId: number
      bonusAmount?: number
      deductionAmount?: number
      note?: string
    }) => api.put<PayrollItem>(`/finance/payrolls/items/${itemId}`, body),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['finance', 'payrolls'] })
    },
  })
}

export function useApprovePayroll() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (id: number) =>
      api.post<PayrollRun>(`/finance/payrolls/${id}/approve`, {}),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['finance', 'payrolls'] })
    },
  })
}

export function usePayPayroll() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (id: number) =>
      api.post<PayrollRun>(`/finance/payrolls/${id}/pay`, {}),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['finance', 'payrolls'] })
    },
  })
}

export function useMyPayslip(month: number, year: number) {
  return useQuery({
    queryKey: ['finance', 'my-payslip', month, year],
    queryFn: () =>
      api.get<PayrollItem>(`/finance/payrolls/my-payslip?month=${month}&year=${year}`),
  })
}

// =============================================================================
// E5: Chi phí & Lợi nhuận (P&L)
// =============================================================================

export function useExpenses(from?: string, to?: string, category?: ExpenseCategory) {
  const params = new URLSearchParams()
  if (from) params.set('from', from)
  if (to) params.set('to', to)
  if (category) params.set('category', category)
  const qs = params.toString() ? `?${params.toString()}` : ''

  return useQuery({
    queryKey: ['finance', 'expenses', from, to, category],
    queryFn: () => api.get<Expense[]>(`/finance/expenses${qs}`),
  })
}

export function useCreateExpense() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (body: {
      category: ExpenseCategory
      title: string
      amount: number
      spentAt: string
      paymentMethod: PaymentMethod
      note?: string
    }) => api.post<Expense>('/finance/expenses', body),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['finance', 'expenses'] })
      qc.invalidateQueries({ queryKey: ['finance', 'profit-loss'] })
    },
  })
}

export function useUpdateExpense() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: ({
      id,
      ...body
    }: {
      id: number
      category: ExpenseCategory
      title: string
      amount: number
      spentAt: string
      paymentMethod: PaymentMethod
      note?: string
    }) => api.put<Expense>(`/finance/expenses/${id}`, body),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['finance', 'expenses'] })
      qc.invalidateQueries({ queryKey: ['finance', 'profit-loss'] })
    },
  })
}

export function useDeleteExpense() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (id: number) => api.delete(`/finance/expenses/${id}`),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['finance', 'expenses'] })
      qc.invalidateQueries({ queryKey: ['finance', 'profit-loss'] })
    },
  })
}

export function useProfitLossReport(month: number, year: number) {
  return useQuery({
    queryKey: ['finance', 'profit-loss', month, year],
    queryFn: () =>
      api.get<ProfitLossReport>(`/finance/profit-loss?month=${month}&year=${year}`),
  })
}

// =============================================================================
// E6: Đối soát tiền theo ca — Kế toán xác nhận đã nhận đủ tiền của từng ca lễ tân
// =============================================================================

/**
 * Ca đã đóng. `date` (YYYY-MM-DD) = chỉ ca đóng trong ngày đó; `unconfirmedOnly` =
 * chỉ ca chưa xác nhận. Cả hai trống = backend mặc định hôm nay.
 */
export function useCaDoiSoat(date: string | null, unconfirmedOnly: boolean) {
  const params = new URLSearchParams()
  if (date) params.set('date', date)
  if (unconfirmedOnly) params.set('unconfirmedOnly', 'true')
  return useQuery({
    queryKey: ['finance', 'cash-shifts', date, unconfirmedOnly],
    queryFn: () => api.get<CaDoiSoat[]>(`/finance/cash-shifts?${params}`),
  })
}

/** Từng khoản thu của một ca — chỉ tải khi mở rộng dòng. */
export function useKhoanThuCuaCa(shiftId: number | null) {
  return useQuery({
    queryKey: ['finance', 'cash-shifts', shiftId, 'payments'],
    queryFn: () => api.get<PaymentLine[]>(`/finance/cash-shifts/${shiftId}/payments`),
    enabled: shiftId != null,
  })
}

/**
 * Kế toán ghi nhận nhận tiền của ca. Bỏ trống `receivedAmount` = nhận đủ phần còn lại;
 * nhận thiếu thì gửi số thực nhận kèm `reason` (bắt buộc khi còn thiếu).
 */
export function useXacNhanCa() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: ({ shiftId, receivedAmount, reason }: {
      shiftId: number
      receivedAmount?: number
      reason?: string
    }) => api.post<CaDoiSoat>(
      `/finance/cash-shifts/${shiftId}/confirm`,
      receivedAmount == null ? undefined : { receivedAmount, reason },
    ),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['finance', 'cash-shifts'] }),
  })
}

/** Hủy lần nhận tiền gần nhất (bấm nhầm / nhập sai). */
export function useHuyXacNhanCa() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (shiftId: number) => api.post<CaDoiSoat>(`/finance/cash-shifts/${shiftId}/unconfirm`),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['finance', 'cash-shifts'] }),
  })
}
