import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '@/api/client'
import type { CashShift, Invoice, Payment, PaymentMethod, TienDauCa } from '@/api/types-cde'
import type { Registration } from '@/api/types'

export function useCongNo() {
  return useQuery({
    queryKey: ['invoices', 'unpaid'],
    queryFn: () => api.get<Invoice[]>('/billing/invoices/unpaid'),
  })
}

export function useHoaDon(id: number | null) {
  return useQuery({
    queryKey: ['invoices', id],
    queryFn: () => api.get<Invoice>(`/billing/invoices/${id}`),
    enabled: id != null,
  })
}

export function useKhoanThu(invoiceId: number | null) {
  return useQuery({
    queryKey: ['payments', invoiceId],
    queryFn: () => api.get<Payment[]>(`/billing/invoices/${invoiceId}/payments`),
    enabled: invoiceId != null,
  })
}

/** Ca đang mở của người đang đăng nhập. Trả về null nếu chưa mở ca nào. */
export function useCaHienTai(enabled = true) {
  return useQuery({
    queryKey: ['cash-shift', 'current'],
    queryFn: () => api.get<CashShift | null>('/billing/cash-shifts/current'),
    enabled,
  })
}

/**
 * Tiền đầu ca do HỆ THỐNG tính (nối tiếp ca trước, hoặc 0 nếu kế toán đã nhận tiền).
 * Chỉ để hiển thị — lễ tân không nhập được, backend tự tính lại lúc mở ca.
 */
export function useTienDauCa(enabled = true) {
  return useQuery({
    queryKey: ['cash-shift', 'opening-balance'],
    queryFn: () => api.get<TienDauCa>('/billing/cash-shifts/opening-balance'),
    enabled,
  })
}

function useLamMoiBilling() {
  const qc = useQueryClient()
  return () => {
    qc.invalidateQueries({ queryKey: ['invoices'] })
    qc.invalidateQueries({ queryKey: ['payments'] })
    qc.invalidateQueries({ queryKey: ['cash-shift'] })
    qc.refetchQueries({ queryKey: ['cash-shift', 'current'] })
    // Thu đủ tiền thì hợp đồng kích hoạt và sổ cái được cấp buổi
    qc.invalidateQueries({ queryKey: ['registrations'] })
    qc.invalidateQueries({ queryKey: ['registrations', 'pending-payment'] })
    qc.invalidateQueries({ queryKey: ['so-cai'] })
  }
}

/**
 * Một lần bấm cho lễ tân: xác nhận đã thu tiền (mặt hoặc chuyển khoản). Gộp
 * xuất hóa đơn + thu tiền phía sau, lễ tân không cần biết tới khái niệm "hóa
 * đơn". Bỏ trống `amount` = thu ĐỦ, hợp đồng TỰ kích hoạt (mặc định thường
 * dùng). Nhập ít hơn giá trị hợp đồng = thu cọc trước — hợp đồng CHƯA kích
 * hoạt, chuyển sang hiện ở "Công nợ" để thu tiếp phần còn lại.
 */
export function useXacNhanGoiTap() {
  const lamMoi = useLamMoiBilling()
  return useMutation({
    mutationFn: ({ registrationId, method, amount }: {
      registrationId: number; method: PaymentMethod; amount?: number
    }) => api.post<Registration>(`/billing/registrations/${registrationId}/confirm`, { method, amount }),
    onSuccess: lamMoi,
  })
}

export function useXuatHoaDon() {
  const lamMoi = useLamMoiBilling()
  return useMutation({
    mutationFn: (registrationId: number) =>
      api.post<Invoice>('/billing/invoices', { registrationId }),
    onSuccess: lamMoi,
  })
}

export function useThuTien() {
  const lamMoi = useLamMoiBilling()
  return useMutation({
    mutationFn: (input: { invoiceId: number; amount: number; method: PaymentMethod }) =>
      api.post<Payment>('/billing/payments', input),
    onSuccess: lamMoi,
  })
}

export function useMoCa() {
  const lamMoi = useLamMoiBilling()
  return useMutation({
    mutationFn: () => api.post<CashShift>('/billing/cash-shifts/open'),
    onSuccess: lamMoi,
  })
}

export function useDongCa() {
  const lamMoi = useLamMoiBilling()
  return useMutation({
    mutationFn: ({ countedCash, reason }: { countedCash: number; reason?: string }) =>
      api.post<CashShift>('/billing/cash-shifts/close', { countedCash, reason }),
    onSuccess: lamMoi,
  })
}
