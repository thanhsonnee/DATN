import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api } from '@/api/client';
import type { PtSession, SoCai } from '@/api/types';

export function useMyPtSessions() {
  return useQuery({
    queryKey: ['pt-sessions', 'me'],
    queryFn: () => api.get<PtSession[]>('/pt-sessions/me'),
  });
}

export function useTrainerSchedule() {
  return useQuery({
    queryKey: ['pt-sessions', 'trainer'],
    queryFn: () => api.get<PtSession[]>('/pt-sessions/trainer/me'),
  });
}

export function useSoCai(registrationId: number | null) {
  return useQuery({
    queryKey: ['so-cai', registrationId],
    queryFn: () => api.get<SoCai>(`/registrations/${registrationId}/credit-ledger`),
    enabled: registrationId != null,
  });
}

export interface DatLichInput {
  registrationId: number;
  trainerId: number;
  scheduledStart: string;
  scheduledEnd: string;
  roomName?: string;
}

function useLamMoi() {
  const qc = useQueryClient();
  return () => {
    qc.invalidateQueries({ queryKey: ['pt-sessions'] });
    qc.invalidateQueries({ queryKey: ['so-cai'] });
  };
}

export function useDatLich() {
  const lamMoi = useLamMoi();
  return useMutation({
    mutationFn: (input: DatLichInput) => api.post<PtSession>('/pt-sessions', input),
    onSuccess: lamMoi,
  });
}

export function useDuyetLich() {
  const lamMoi = useLamMoi();
  return useMutation({
    mutationFn: (id: number) => api.post<PtSession>(`/pt-sessions/${id}/approve`),
    onSuccess: lamMoi,
  });
}

export function useTuChoiLich() {
  const lamMoi = useLamMoi();
  return useMutation({
    mutationFn: ({ id, reason }: { id: number; reason: string }) =>
      api.post<PtSession>(`/pt-sessions/${id}/reject`, { reason }),
    onSuccess: lamMoi,
  });
}

/** Bước MỘT của xác nhận hai chiều — điều kiện khởi động cả quy trình tính công. */
export function useHlvXacNhan() {
  const lamMoi = useLamMoi();
  return useMutation({
    mutationFn: (id: number) => api.post<PtSession>(`/pt-sessions/${id}/trainer-confirm`),
    onSuccess: lamMoi,
  });
}

export function useVangMat() {
  const lamMoi = useLamMoi();
  return useMutation({
    mutationFn: ({ id, noShowBy, note }: { id: number; noShowBy: 'MEMBER' | 'TRAINER'; note?: string }) =>
      api.post<PtSession>(`/pt-sessions/${id}/no-show`, { noShowBy, note }),
    onSuccess: lamMoi,
  });
}

/** Bước HAI của xác nhận hai chiều — đủ cả hai (HLV + hội viên) thì buổi hoàn thành. */
export function useHoiVienXacNhan() {
  const lamMoi = useLamMoi();
  return useMutation({
    mutationFn: (id: number) => api.post<PtSession>(`/pt-sessions/${id}/member-confirm`),
    onSuccess: lamMoi,
  });
}

export function useHuyBuoi() {
  const lamMoi = useLamMoi();
  return useMutation({
    // Bên hủy do backend suy ra từ tài khoản đăng nhập, không gửi từ client
    mutationFn: ({ id, reason }: { id: number; reason: string }) =>
      api.post<PtSession>(`/pt-sessions/${id}/cancel`, { reason }),
    onSuccess: lamMoi,
  });
}
