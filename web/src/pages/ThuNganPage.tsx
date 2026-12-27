import { useEffect, useState } from 'react'
import {
  useCaHienTai, useCongNo, useDongCa, useKhoanThu, useMoCa, useThuTien, useTienDauCa,
} from '@/hooks/useBilling'
import {
  useRevenueReport,
  usePayrollRuns, usePayrollDetail, useCalculatePayroll, useUpdatePayrollItem, useApprovePayroll, usePayPayroll,
  useExpenses, useCreateExpense, useUpdateExpense, useDeleteExpense, useProfitLossReport,
  useCaDoiSoat, useKhoanThuCuaCa, useXacNhanCa, useHuyXacNhanCa,
} from '@/hooks/useFinance'
import { ChoThanhToan } from '@/components/ChoThanhToan'
import { Card, CardBody, CardHeader } from '@/components/ui/Card'
import { Button } from '@/components/ui/Button'
import { Input } from '@/components/ui/Input'
import { Badge } from '@/components/ui/Badge'
import { Alert } from '@/components/ui/Alert'
import { Modal } from '@/components/ui/Modal'
import { EmptyState, Spinner } from '@/components/ui/Spinner'
import { ApiError } from '@/api/client'
import { tien } from '@/lib/format'
import { ngayGio, tenHinhThucThanhToan, tenTrangThaiHoaDon } from '@/lib/format-cde'
import { useAuth } from '@/stores/auth'
import type { PaymentMethod, ExpenseCategory, Expense, PayrollRun, CaDoiSoat } from '@/api/types-cde'

type TabType = 'THU_NGAN' | 'DOI_SOAT' | 'DOANH_THU' | 'BANG_LUONG' | 'CHI_PHI'

/** Danh sách năm cho các bộ lọc kỳ báo cáo/lương/chi phí. */
const CAC_NAM_CHON = [2025, 2026, 2027]

/** Màn hình Quản lý Tài chính & Thu ngân (Phân đoạn E1 - E5). */
export function ThuNganPage() {
  const { user } = useAuth()

  // Tab E1/E2 (quầy thu ngân, mở/đóng ca) gọi /billing/cash-shifts/* — backend
  // chỉ cho RECEPTIONIST/ADMIN (xem BillingController). Tab E3/E4/E5 gọi
  // /finance/* — backend chỉ cho ACCOUNTANT/ADMIN (xem FinanceController).
  // Kế toán không mở/đóng ca nên không thấy tab E1-E2; lễ tân không xem sổ kế
  // toán nên không thấy tab E3-E5 — bấm vào tab không có quyền là dính 403 vô nghĩa.
  const xemDuocQuayThuNgan = user?.role === 'RECEPTIONIST' || user?.role === 'ADMIN'
  const xemDuocSoKeToan = user?.role === 'ACCOUNTANT' || user?.role === 'ADMIN'

  const [tab, setTab] = useState<TabType>(xemDuocQuayThuNgan ? 'THU_NGAN' : 'DOI_SOAT')

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-slate-900">Tài chính & Thu ngân</h1>
          <p className="text-sm text-slate-500">Quản lý dòng tiền, doanh thu, bảng lương và chi phí</p>
        </div>

        {/* Tab Navigation */}
        <div className="flex items-center gap-1 rounded-xl bg-slate-100 p-1">
          {xemDuocQuayThuNgan && (
            <button
              onClick={() => setTab('THU_NGAN')}
              className={`rounded-lg px-3 py-1.5 text-xs font-semibold transition ${
                tab === 'THU_NGAN' ? 'bg-white text-brand-700 shadow-sm' : 'text-slate-600 hover:text-slate-900'
              }`}
            >
              Quầy thu ngân (E1-E2)
            </button>
          )}
          {xemDuocSoKeToan && (
            <>
              {/* E6 — Kế toán đối soát và xác nhận đã nhận đủ tiền của từng ca lễ tân */}
              <button
                onClick={() => setTab('DOI_SOAT')}
                className={`rounded-lg px-3 py-1.5 text-xs font-semibold transition ${
                  tab === 'DOI_SOAT' ? 'bg-white text-brand-700 shadow-sm' : 'text-slate-600 hover:text-slate-900'
                }`}
              >
                Đối soát ca (E6)
              </button>
              <button
                onClick={() => setTab('DOANH_THU')}
                className={`rounded-lg px-3 py-1.5 text-xs font-semibold transition ${
                  tab === 'DOANH_THU' ? 'bg-white text-brand-700 shadow-sm' : 'text-slate-600 hover:text-slate-900'
                }`}
              >
                Doanh thu (E3)
              </button>
              <button
                onClick={() => setTab('BANG_LUONG')}
                className={`rounded-lg px-3 py-1.5 text-xs font-semibold transition ${
                  tab === 'BANG_LUONG' ? 'bg-white text-brand-700 shadow-sm' : 'text-slate-600 hover:text-slate-900'
                }`}
              >
                Bảng lương (E4)
              </button>
              <button
                onClick={() => setTab('CHI_PHI')}
                className={`rounded-lg px-3 py-1.5 text-xs font-semibold transition ${
                  tab === 'CHI_PHI' ? 'bg-white text-brand-700 shadow-sm' : 'text-slate-600 hover:text-slate-900'
                }`}
              >
                Chi phí (E5)
              </button>
            </>
          )}
        </div>
      </div>

      {xemDuocQuayThuNgan && tab === 'THU_NGAN' && <TabThuNgan />}
      {xemDuocSoKeToan && tab === 'DOI_SOAT' && <TabDoiSoatCa />}
      {xemDuocSoKeToan && tab === 'DOANH_THU' && <TabDoanhThu />}
      {xemDuocSoKeToan && tab === 'BANG_LUONG' && <TabBangLuong />}
      {xemDuocSoKeToan && tab === 'CHI_PHI' && <TabChiPhiVaLoiNhuan />}
    </div>
  )
}

// =============================================================================
// TAB 1: Thu ngân & Ca làm việc (E1 + E2)
// =============================================================================

function TabThuNgan() {
  const { data: ca, isLoading } = useCaHienTai()
  const { data: congNo } = useCongNo()
  const [thuTienChoHoaDon, setThuTienChoHoaDon] = useState<number | null>(null)

  if (isLoading) return <Spinner />

  return (
    <div className="space-y-6">
      <div className="grid gap-6 lg:grid-cols-2">
        <CaLamViec />
        <ChoThanhToan />
      </div>

      <Card>
        <CardHeader
          title="Công nợ"
          subtitle="Hóa đơn chưa thu đủ"
          action={<Badge tone="amber">{congNo?.length ?? 0} hóa đơn</Badge>}
        />
        <CardBody className="p-0">
          {congNo?.length === 0 ? (
            <EmptyState title="Không còn hóa đơn nào chưa thu" />
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-sm">
                <thead className="border-b border-slate-100 bg-slate-50 text-left text-xs uppercase text-slate-500">
                  <tr>
                    <th className="px-5 py-3">Số hóa đơn</th>
                    <th className="px-5 py-3">Hội viên</th>
                    <th className="px-5 py-3 text-right">Tổng tiền</th>
                    <th className="px-5 py-3 text-right">Đã thu</th>
                    <th className="px-5 py-3 text-right">Còn nợ</th>
                    <th className="px-5 py-3">Trạng thái</th>
                    <th className="px-5 py-3"></th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {congNo?.map((hd) => (
                    <tr key={hd.id} className="hover:bg-slate-50">
                      <td className="px-5 py-3 font-mono text-xs">{hd.invoiceNo}</td>
                      <td className="px-5 py-3">
                        <div className="font-medium text-slate-800">{hd.memberName}</div>
                        <div className="font-mono text-xs text-slate-400">{hd.memberCode}</div>
                      </td>
                      <td className="px-5 py-3 text-right">{tien(hd.totalAmount)}</td>
                      <td className="px-5 py-3 text-right text-slate-500">{tien(hd.paidAmount)}</td>
                      <td className="px-5 py-3 text-right font-semibold text-amber-700">
                        {tien(hd.balanceDue)}
                      </td>
                      <td className="px-5 py-3">
                        <Badge tone="amber">{tenTrangThaiHoaDon(hd.status)}</Badge>
                      </td>
                      <td className="px-5 py-3 text-right">
                        <Button onClick={() => setThuTienChoHoaDon(hd.id)}>Thu tiền</Button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </CardBody>
      </Card>

      <HopThoaiThuTien
        invoiceId={thuTienChoHoaDon}
        conNo={congNo?.find((h) => h.id === thuTienChoHoaDon)?.balanceDue ?? 0}
        coCaDangMo={!!ca}
        onClose={() => setThuTienChoHoaDon(null)}
      />
    </div>
  )
}

/** Mở và đóng ca, kèm đối soát tổng thu (mọi hình thức thanh toán) cuối ca. */
function CaLamViec() {
  const { data: ca } = useCaHienTai()
  const moCa = useMoCa()
  const dongCa = useDongCa()

  // Tiền đầu ca do hệ thống tính (nối tiếp ca trước, hoặc 0 khi kế toán đã nhận tiền).
  // Chỉ hiển thị để lễ tân biết, không cho nhập: tự khai số đầu ca là cách che thất thoát.
  const { data: dauCa } = useTienDauCa(!ca)
  const [tienDemDuoc, setTienDemDuoc] = useState('')
  const [lyDoLech, setLyDoLech] = useState('')
  const [moHopThoaiDong, setMoHopThoaiDong] = useState(false)

  const moModalDong = () => {
    dongCa.reset()
    setTienDemDuoc(String(ca?.expectedCash ?? ca?.openingBalance ?? 0))
    setLyDoLech('')
    setMoHopThoaiDong(true)
  }

  if (!ca) {
    return (
      <Card>
        <CardHeader title="Ca làm việc" subtitle="Chưa mở ca" />
        <CardBody className="space-y-3">
          <Alert tone="info">
            Phải mở ca trước khi thu tiền (mọi hình thức). Không có ca thì khoản thu sẽ nằm ngoài
            mọi lần đối soát.
          </Alert>
          <div className="rounded-lg border border-slate-200 bg-slate-50 px-3 py-2">
            <div className="text-xs text-slate-500">Tiền đầu ca (hệ thống tính)</div>
            <div className="text-lg font-semibold text-slate-900">
              {dauCa ? tien(dauCa.openingBalance) : '—'}
            </div>
            <div className="mt-1 text-xs text-slate-500">
              {dauCa?.source === 'NOI_TIEP_CA_TRUOC' &&
                'Nối tiếp tổng thu thực nhận lúc đóng ca gần nhất, vì Kế toán chưa nhận số tiền đó.'}
              {dauCa?.source === 'KE_TOAN_DA_NHAN' &&
                'Kế toán đã xác nhận nhận tiền của ca gần nhất nên quầy bắt đầu từ 0.'}
              {dauCa?.source === 'CA_DAU_TIEN' &&
                'Chưa có ca nào đóng trước đó nên quầy bắt đầu từ 0.'}
            </div>
          </div>
          {moCa.error instanceof ApiError && <Alert tone="error">{moCa.error.message}</Alert>}
          <Button loading={moCa.isPending} onClick={() => moCa.mutate()}>
            Mở ca
          </Button>
        </CardBody>
      </Card>
    )
  }

  const tongThuTrongCa = (ca.expectedCash ?? ca.openingBalance) - ca.openingBalance

  return (
    <>
      <Card>
        <CardHeader
          title="Ca làm việc"
          subtitle={`Mở lúc ${ngayGio(ca.openedAt)}`}
          action={<Badge tone="green">Đang mở</Badge>}
        />
        <CardBody className="space-y-3">
          <dl className="space-y-1 text-sm">
            <div className="flex justify-between">
              <dt className="text-slate-500">Người trực</dt>
              <dd className="font-medium">{ca.employeeName}</dd>
            </div>
            <div className="flex justify-between">
              <dt className="text-slate-500">Tiền đầu ca</dt>
              <dd className="font-medium">{tien(ca.openingBalance)}</dd>
            </div>
            <div className="flex justify-between">
              <dt className="text-slate-500">Tổng thu trong ca (mọi hình thức)</dt>
              <dd className="font-medium text-emerald-700">+{tien(tongThuTrongCa)}</dd>
            </div>
            <div className="flex justify-between border-t border-slate-100 pt-1">
              <dt className="font-semibold text-slate-700">Tổng phải có theo sổ</dt>
              <dd className="font-bold text-slate-900">{tien(ca.expectedCash ?? ca.openingBalance)}</dd>
            </div>
          </dl>
          <Button variant="secondary" onClick={moModalDong}>
            Đóng ca và đối soát
          </Button>
        </CardBody>
      </Card>

      <Modal open={moHopThoaiDong} title="Đóng ca và đối soát tổng thu" onClose={() => setMoHopThoaiDong(false)}>
        <div className="space-y-4">
          <div className="rounded-lg bg-slate-50 p-3 space-y-1.5 text-sm">
            <div className="flex justify-between text-slate-600">
              <span>Tiền đầu ca:</span>
              <span>{tien(ca.openingBalance)}</span>
            </div>
            <div className="flex justify-between text-slate-600">
              <span>Tổng thu trong ca (mọi hình thức):</span>
              <span className="text-emerald-700 font-medium">+{tien(tongThuTrongCa)}</span>
            </div>
            <div className="flex justify-between border-t border-slate-200 pt-1.5 font-bold text-slate-900">
              <span>Tổng phải có hệ thống tính (theo sổ):</span>
              <span className="text-blue-700">{tien(ca.expectedCash ?? ca.openingBalance)}</span>
            </div>
          </div>

          <Alert tone="info">
            Hệ thống đã tính sẵn tổng tiền theo sổ sách bên trên, gồm cả tiền mặt, chuyển khoản và thẻ. Lễ tân đối chiếu số thực nhận (tiền mặt đếm được, các khoản chuyển khoản/thẻ đã kiểm tra): nếu khớp thì giữ nguyên bấm <b>Chốt ca</b>; nếu thiếu/thừa thì sửa lại số tiền và ghi lý do.
          </Alert>

          <Input
            label="Tổng tiền thực nhận trong ca (mọi hình thức)"
            type="number"
            value={tienDemDuoc}
            onChange={(e) => setTienDemDuoc(e.target.value)}
            autoFocus
          />

          <Input
            label="Lý do nếu lệch"
            value={lyDoLech}
            onChange={(e) => setLyDoLech(e.target.value)}
            placeholder="Trả thừa tiền khách lúc 15h, đã ghi sổ tay"
            hint="Bỏ trống nếu khớp sổ"
          />

          {dongCa.error instanceof ApiError && <Alert tone="error">{dongCa.error.message}</Alert>}

          {dongCa.isSuccess && (
            <Alert tone={dongCa.data.status === 'CLOSED' ? 'success' : 'error'}>
              Theo sổ: {tien(dongCa.data.expectedCash ?? 0)} · Thực nhận:{' '}
              {tien(dongCa.data.countedCash ?? 0)} · Chênh lệch:{' '}
              <b>{tien(dongCa.data.difference ?? 0)}</b>
            </Alert>
          )}

          <div className="flex justify-end gap-2">
            <Button variant="secondary" onClick={() => setMoHopThoaiDong(false)}>Đóng</Button>
            <Button
              loading={dongCa.isPending}
              disabled={!tienDemDuoc}
              onClick={() =>
                dongCa.mutate(
                  { countedCash: Number(tienDemDuoc), reason: lyDoLech || undefined },
                  { onSuccess: (kq) => { if (kq.status === 'CLOSED') setMoHopThoaiDong(false) } }
                )
              }
            >
              Chốt ca
            </Button>
          </div>
        </div>
      </Modal>
    </>
  )
}

function HopThoaiThuTien({
  invoiceId, conNo, coCaDangMo, onClose,
}: {
  invoiceId: number | null
  conNo: number
  coCaDangMo: boolean
  onClose: () => void
}) {
  const thuTien = useThuTien()
  const { data: khoanThu } = useKhoanThu(invoiceId)

  const [soTien, setSoTien] = useState('')
  const [hinhThuc, setHinhThuc] = useState<PaymentMethod>('CASH')

  const gui = () => {
    if (!invoiceId) return
    thuTien.mutate(
      { invoiceId, amount: Number(soTien), method: hinhThuc },
      { onSuccess: () => { setSoTien(''); onClose() } }
    )
  }

  return (
    <Modal open={invoiceId != null} title="Thu tiền" onClose={onClose}>
      <div className="space-y-4">
        <div className="rounded-lg bg-slate-50 p-3 text-sm">
          Còn nợ: <b className="text-amber-700">{tien(conNo)}</b>
        </div>

        {hinhThuc === 'CASH' && !coCaDangMo && (
          <Alert tone="error">
            Chưa mở ca làm việc — không thu được tiền mặt. Mở ca trước, hoặc chọn hình thức khác.
          </Alert>
        )}

        <Input
          label="Số tiền thu"
          type="number"
          value={soTien}
          autoFocus
          onChange={(e) => setSoTien(e.target.value)}
        />

        <div>
          <label className="mb-1 block text-sm font-medium text-slate-700">Hình thức</label>
          <select
            value={hinhThuc}
            onChange={(e) => setHinhThuc(e.target.value as PaymentMethod)}
            className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
          >
            {(['CASH', 'BANK_TRANSFER', 'CARD_POS', 'E_WALLET'] as PaymentMethod[])
              .map((m) => <option key={m} value={m}>{tenHinhThucThanhToan(m)}</option>)}
          </select>
        </div>

        <Alert tone="info">
          Thu đủ tiền thì hợp đồng <b>tự kích hoạt</b> và sổ cái <b>tự được cấp buổi</b>.
        </Alert>

        {thuTien.error instanceof ApiError && <Alert tone="error">{thuTien.error.message}</Alert>}

        {khoanThu && khoanThu.length > 0 && (
          <div className="text-xs text-slate-500">
            <p className="mb-1 font-medium">Đã thu trước đó:</p>
            <ul className="space-y-0.5">
              {khoanThu.map((p) => (
                <li key={p.id}>
                  {p.paymentNo} · {tenHinhThucThanhToan(p.method)} ·{' '}
                  <span className={p.amount < 0 ? 'text-red-600' : ''}>{tien(p.amount)}</span>
                </li>
              ))}
            </ul>
          </div>
        )}

        <div className="flex justify-end gap-2">
          <Button variant="secondary" onClick={onClose}>Hủy</Button>
          <Button onClick={gui} loading={thuTien.isPending} disabled={!soTien}>Thu tiền</Button>
        </div>
      </div>
    </Modal>
  )
}

// =============================================================================
// TAB E6: Đối soát ca — Kế toán xác nhận đã nhận đủ tiền của từng ca lễ tân
// =============================================================================

function ngayHomNayISO(): string {
  const d = new Date()
  const mm = String(d.getMonth() + 1).padStart(2, '0')
  const dd = String(d.getDate()).padStart(2, '0')
  return `${d.getFullYear()}-${mm}-${dd}`
}

function TabDoiSoatCa() {
  const [date, setDate] = useState(ngayHomNayISO())
  const [chiChuaNhanDu, setChiChuaNhanDu] = useState(false)
  const [dangMoChiTiet, setDangMoChiTiet] = useState<number | null>(null)
  const [dangMoLyDo, setDangMoLyDo] = useState<number | null>(null)
  const [caNhanTien, setCaNhanTien] = useState<CaDoiSoat | null>(null)

  // "Chỉ ca chưa nhận đủ" xem xuyên mọi ngày — để Kế toán không bỏ sót ca cũ.
  const { data: dsCa, isLoading } = useCaDoiSoat(chiChuaNhanDu ? null : date, chiChuaNhanDu)
  const xacNhan = useXacNhanCa()
  const huy = useHuyXacNhanCa()

  const tongThu = dsCa?.reduce((t, c) => t + c.totalCollected, 0) ?? 0
  const daNhan = dsCa?.reduce((t, c) => t + c.totalReceived, 0) ?? 0
  const chuaNhan = dsCa?.reduce((t, c) => t + c.outstanding, 0) ?? 0
  const soCaChuaXacNhan = dsCa?.filter((c) => c.receiptStatus === 'UNCONFIRMED').length ?? 0
  const soCaThieu = dsCa?.filter((c) => c.receiptStatus === 'SHORT').length ?? 0
  const soCaDu = dsCa?.filter((c) => c.receiptStatus === 'FULL').length ?? 0

  // Doanh thu gộp theo gói tập (qua mọi ca đang hiển thị)
  const theoGoi = new Map<string, { amount: number; count: number }>()
  dsCa?.forEach((c) => c.byPackage.forEach((g) => {
    const cu = theoGoi.get(g.packageName) ?? { amount: 0, count: 0 }
    theoGoi.set(g.packageName, { amount: cu.amount + g.amount, count: cu.count + g.count })
  }))

  const nhanDu = (ca: CaDoiSoat) => {
    const dongY = window.confirm(
      `Xác nhận ĐÃ NHẬN ĐỦ ${tien(ca.outstanding)} từ ${ca.employeeName} ` +
      `(ca ${ngayGio(ca.openedAt)} → ${ngayGio(ca.closedAt)})?\n\n` +
      'Chỉ bấm khi bạn đã nhận đủ tiền, gồm cả tiền mặt lẫn các khoản chuyển khoản/thẻ. ' +
      'Nhận thiếu thì bấm "Nhận thiếu" để ghi số thiếu và lý do.'
    )
    if (dongY) xacNhan.mutate({ shiftId: ca.shiftId })
  }

  const huyLanNhan = (ca: CaDoiSoat) => {
    if (window.confirm(`Hủy lần nhận tiền gần nhất của ca #${ca.shiftId} (${ca.employeeName})?`)) {
      huy.mutate(ca.shiftId)
    }
  }

  const loi = xacNhan.error ?? huy.error

  return (
    <div className="space-y-6">
      <Card>
        <CardHeader
          title="Đối soát tiền theo ca"
          subtitle="Lễ tân đóng ca thì tiền thu của ca hiện ở đây. Nhận đủ tiền thì bấm xác nhận; nhận thiếu thì ghi số thiếu và lý do."
        />
        <CardBody className="space-y-4">
          <div className="flex flex-col gap-3 sm:flex-row sm:items-end">
            <Input
              label="Ca đóng trong ngày"
              type="date"
              value={date}
              disabled={chiChuaNhanDu}
              onChange={(e) => setDate(e.target.value)}
            />
            <label className="flex items-center gap-2 pb-2 text-sm text-slate-700">
              <input
                type="checkbox"
                checked={chiChuaNhanDu}
                onChange={(e) => setChiChuaNhanDu(e.target.checked)}
              />
              Chỉ ca chưa nhận đủ (mọi ngày)
            </label>
          </div>

          {isLoading || !dsCa ? (
            <Spinner />
          ) : (
            <>
              {/* 1) Tổng doanh thu các ca: từ gói tập nào, ca của lễ tân nào */}
              <Card>
                <CardBody>
                  <div className="grid grid-cols-1 gap-6 lg:grid-cols-3">
                    <div>
                      <span className="text-xs font-semibold uppercase text-slate-500">Tổng doanh thu các ca</span>
                      <p className="mt-2 text-2xl font-bold text-slate-900">{tien(tongThu)}</p>
                      <p className="mt-1 text-xs text-slate-400">{dsCa.length} ca đã đóng</p>
                    </div>
                    <div>
                      <span className="text-xs font-semibold uppercase text-slate-500">Từ các gói tập</span>
                      {theoGoi.size === 0 ? (
                        <p className="mt-2 text-sm text-slate-400">Chưa có khoản thu</p>
                      ) : (
                        <ul className="mt-2 space-y-1 text-sm">
                          {[...theoGoi.entries()].map(([ten, g]) => (
                            <li key={ten} className="flex justify-between gap-4">
                              <span className="text-slate-600">{ten} ({g.count})</span>
                              <span className="font-medium text-slate-800">{tien(g.amount)}</span>
                            </li>
                          ))}
                        </ul>
                      )}
                    </div>
                    <div>
                      <span className="text-xs font-semibold uppercase text-slate-500">Từ ca của lễ tân</span>
                      {dsCa.length === 0 ? (
                        <p className="mt-2 text-sm text-slate-400">Chưa có ca nào</p>
                      ) : (
                        <ul className="mt-2 space-y-1 text-sm">
                          {dsCa.map((c) => (
                            <li key={c.shiftId} className="flex justify-between gap-4">
                              <span className="text-slate-600">
                                {c.employeeName}
                                <span className="text-xs text-slate-400"> · ca #{c.shiftId}</span>
                              </span>
                              <span className="font-medium text-slate-800">{tien(c.totalCollected)}</span>
                            </li>
                          ))}
                        </ul>
                      )}
                    </div>
                  </div>
                </CardBody>
              </Card>

              {/* 2) + 3) Kế toán đã nhận / chưa nhận được */}
              <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
                <Card>
                  <CardBody>
                    <span className="text-xs font-semibold uppercase text-slate-500">Đã nhận được</span>
                    <p className="mt-2 text-2xl font-bold text-emerald-700">{tien(daNhan)}</p>
                    <p className="mt-1 text-xs text-slate-400">{soCaDu} ca đã nhận đủ</p>
                  </CardBody>
                </Card>
                <Card>
                  <CardBody>
                    <span className="text-xs font-semibold uppercase text-slate-500">Chưa nhận được</span>
                    <p className={`mt-2 text-2xl font-bold ${chuaNhan > 0 ? 'text-red-600' : 'text-slate-400'}`}>
                      {tien(chuaNhan)}
                    </p>
                    <p className="mt-1 text-xs text-slate-400">
                      {soCaChuaXacNhan} ca chưa xác nhận · {soCaThieu} ca nhận thiếu
                    </p>
                  </CardBody>
                </Card>
              </div>

              {loi instanceof ApiError && <Alert tone="error">{loi.message}</Alert>}

              {dsCa.length === 0 ? (
                <EmptyState
                  title={chiChuaNhanDu ? 'Không còn ca nào chưa nhận đủ' : 'Không có ca nào đóng trong ngày này'}
                />
              ) : (
                <div className="overflow-x-auto">
                  <table className="w-full text-sm">
                    <thead className="border-b border-slate-100 bg-slate-50 text-left text-xs uppercase text-slate-500">
                      <tr>
                        <th className="px-5 py-3">Lễ tân</th>
                        <th className="px-5 py-3">Ca làm việc</th>
                        <th className="px-5 py-3">Thu theo gói tập</th>
                        <th className="px-5 py-3">Thu theo hình thức</th>
                        <th className="px-5 py-3 text-right">Tổng thu</th>
                        <th className="px-5 py-3">Đối soát tổng thu</th>
                        <th className="px-5 py-3">Trạng thái</th>
                        <th className="px-5 py-3"></th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100">
                      {dsCa.map((ca) => (
                        <DongCaDoiSoat
                          key={ca.shiftId}
                          ca={ca}
                          moChiTiet={dangMoChiTiet === ca.shiftId}
                          moLyDo={dangMoLyDo === ca.shiftId}
                          onToggleChiTiet={() => setDangMoChiTiet(dangMoChiTiet === ca.shiftId ? null : ca.shiftId)}
                          onToggleLyDo={() => setDangMoLyDo(dangMoLyDo === ca.shiftId ? null : ca.shiftId)}
                          onNhanDu={() => nhanDu(ca)}
                          onNhanThieu={() => setCaNhanTien(ca)}
                          onHuy={() => huyLanNhan(ca)}
                          dangXuLy={
                            (xacNhan.isPending && xacNhan.variables?.shiftId === ca.shiftId) ||
                            (huy.isPending && huy.variables === ca.shiftId)
                          }
                        />
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </>
          )}
        </CardBody>
      </Card>

      <HopThoaiNhanTien ca={caNhanTien} onClose={() => setCaNhanTien(null)} />
    </div>
  )
}

/**
 * Hộp thoại Kế toán nhận tiền của ca — giống hộp thoại thu tiền gói tập của lễ tân: nhập số
 * thực nhận (mặc định là đủ). Nhận đủ thì không cần lý do; nhận thiếu thì hệ thống tính số
 * thiếu và bắt buộc ghi lý do.
 */
function HopThoaiNhanTien({ ca, onClose }: { ca: CaDoiSoat | null; onClose: () => void }) {
  const xacNhan = useXacNhanCa()
  const [soTien, setSoTien] = useState('')
  const [lyDo, setLyDo] = useState('')

  // Mỗi lần mở cho một ca: điền sẵn số còn phải nhận, xóa lý do cũ
  useEffect(() => {
    if (ca) {
      setSoTien(String(ca.outstanding))
      setLyDo('')
      xacNhan.reset()
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [ca?.shiftId, ca?.outstanding])

  if (!ca) return <Modal open={false} title="" onClose={onClose}>{null}</Modal>

  const nhan = Number(soTien)
  const soHopLe = soTien !== '' && Number.isFinite(nhan) && nhan > 0 && nhan <= ca.outstanding
  const thieu = soHopLe ? ca.outstanding - nhan : 0
  const canLyDo = thieu > 0

  const gui = () => {
    xacNhan.mutate(
      { shiftId: ca.shiftId, receivedAmount: nhan, reason: canLyDo ? lyDo.trim() : undefined },
      { onSuccess: onClose },
    )
  }

  return (
    <Modal open title={`Nhận tiền ca #${ca.shiftId} — ${ca.employeeName}`} onClose={onClose}>
      <div className="space-y-4">
        <div className="space-y-1 rounded-lg bg-slate-50 p-3 text-sm">
          <div className="flex justify-between"><span>Lễ tân đã thu trong ca</span><b>{tien(ca.totalCollected)}</b></div>
          {ca.totalReceived > 0 && (
            <div className="flex justify-between"><span>Đã nhận trước đó</span><b>{tien(ca.totalReceived)}</b></div>
          )}
          <div className="flex justify-between"><span>Còn phải nhận</span><b className="text-amber-700">{tien(ca.outstanding)}</b></div>
        </div>

        <Input
          label="Số tiền thực nhận"
          type="number"
          value={soTien}
          autoFocus
          onChange={(e) => setSoTien(e.target.value)}
        />

        {soTien !== '' && !soHopLe && (
          <Alert tone="error">Số tiền phải lớn hơn 0 và không vượt quá {tien(ca.outstanding)}.</Alert>
        )}

        {soHopLe && (canLyDo ? (
          <>
            <Alert tone="error">Nhận thiếu <b>{tien(thieu)}</b> — bắt buộc ghi lý do.</Alert>
            <div>
              <label className="mb-1 block text-sm font-medium text-slate-700">Lý do nhận thiếu</label>
              <textarea
                value={lyDo}
                maxLength={255}
                rows={3}
                onChange={(e) => setLyDo(e.target.value)}
                className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm outline-none focus:border-brand-500 focus:ring-2 focus:ring-brand-500/30"
              />
            </div>
          </>
        ) : (
          <Alert tone="success">Nhận đủ — không còn thiếu.</Alert>
        ))}

        {xacNhan.error instanceof ApiError && <Alert tone="error">{xacNhan.error.message}</Alert>}

        <div className="flex justify-end gap-2">
          <Button variant="secondary" onClick={onClose}>Hủy</Button>
          <Button
            onClick={gui}
            loading={xacNhan.isPending}
            disabled={!soHopLe || (canLyDo && lyDo.trim() === '')}
          >
            Xác nhận
          </Button>
        </div>
      </div>
    </Modal>
  )
}

function DongCaDoiSoat({
  ca, moChiTiet, moLyDo, onToggleChiTiet, onToggleLyDo, onNhanDu, onNhanThieu, onHuy, dangXuLy,
}: {
  ca: CaDoiSoat
  moChiTiet: boolean
  moLyDo: boolean
  onToggleChiTiet: () => void
  onToggleLyDo: () => void
  onNhanDu: () => void
  onNhanThieu: () => void
  onHuy: () => void
  dangXuLy: boolean
}) {
  const soLyDo = ca.receipts.filter((r) => r.reason).length

  return (
    <>
      <tr className="hover:bg-slate-50">
        <td className="px-5 py-3">
          <div className="font-medium text-slate-800">{ca.employeeName}</div>
          <div className="font-mono text-xs text-slate-400">{ca.employeeCode}</div>
        </td>
        <td className="px-5 py-3 text-xs text-slate-600">
          <div>Mở: {ngayGio(ca.openedAt)}</div>
          <div>Đóng: {ngayGio(ca.closedAt)}</div>
          <div className="font-mono text-[11px] text-slate-400">Ca #{ca.shiftId}</div>
        </td>
        <td className="px-5 py-3">
          {ca.byPackage.length === 0 ? (
            <span className="text-xs text-slate-400">Không thu khoản nào</span>
          ) : (
            <ul className="space-y-0.5 text-xs">
              {ca.byPackage.map((g) => (
                <li key={g.packageName} className="flex justify-between gap-4">
                  <span className="text-slate-600">{g.packageName} ({g.count})</span>
                  <span className="font-medium text-slate-800">{tien(g.amount)}</span>
                </li>
              ))}
            </ul>
          )}
        </td>
        <td className="px-5 py-3">
          {ca.byMethod.length === 0 ? (
            <span className="text-xs text-slate-400">—</span>
          ) : (
            <ul className="space-y-0.5 text-xs">
              {ca.byMethod.map((m) => (
                <li key={m.method} className="flex justify-between gap-4">
                  <span className="text-slate-600">{tenHinhThucThanhToan(m.method)} ({m.count})</span>
                  <span className="font-medium text-slate-800">{tien(m.amount)}</span>
                </li>
              ))}
            </ul>
          )}
        </td>
        <td className="px-5 py-3 text-right font-bold text-emerald-700">{tien(ca.totalCollected)}</td>
        <td className="px-5 py-3 text-xs">
          {ca.shiftStatus === 'DISCREPANCY' ? (
            <>
              <Badge tone="red">Lệch {tien(ca.difference ?? 0)}</Badge>
              {ca.differenceReason && (
                <div className="mt-1 max-w-[16rem] text-slate-500">Lý do: {ca.differenceReason}</div>
              )}
            </>
          ) : (
            <Badge tone="green">Khớp sổ</Badge>
          )}
          <div className="mt-1 text-slate-400">Thực nhận: {tien(ca.countedCash ?? 0)}</div>
        </td>
        <td className="px-5 py-3">
          {ca.receiptStatus === 'FULL' ? (
            <>
              <Badge tone="green">Đã nhận đủ</Badge>
              <div className="mt-1 text-xs text-slate-500">
                {ca.confirmedByName} · {ngayGio(ca.confirmedAt)}
              </div>
            </>
          ) : ca.receiptStatus === 'SHORT' ? (
            <>
              <Badge tone="red">Nhận thiếu {tien(ca.outstanding)}</Badge>
              <div className="mt-1 text-xs text-slate-500">
                Đã nhận {tien(ca.totalReceived)} / {tien(ca.totalCollected)}
              </div>
            </>
          ) : (
            <Badge tone="amber">Chưa xác nhận</Badge>
          )}
        </td>
        <td className="whitespace-nowrap px-5 py-3 text-right">
          <div className="flex flex-wrap items-center justify-end gap-2">
            <button onClick={onToggleChiTiet} className="text-xs font-semibold text-slate-600 hover:text-slate-900">
              {moChiTiet ? 'Ẩn chi tiết' : 'Chi tiết'}
            </button>
            {soLyDo > 0 && (
              <button onClick={onToggleLyDo} className="text-xs font-semibold text-red-600 hover:text-red-800">
                {moLyDo ? 'Ẩn lý do' : `Lý do (${soLyDo})`}
              </button>
            )}
            {ca.receiptStatus === 'UNCONFIRMED' && (
              <>
                <Button loading={dangXuLy} onClick={onNhanDu}>✓ Nhận đủ</Button>
                <Button variant="secondary" disabled={dangXuLy} onClick={onNhanThieu}>Nhận thiếu</Button>
              </>
            )}
            {ca.receiptStatus === 'SHORT' && (
              <Button loading={dangXuLy} onClick={onNhanThieu}>Nhận bổ sung</Button>
            )}
            {ca.receiptStatus !== 'UNCONFIRMED' && (
              <Button variant="secondary" disabled={dangXuLy} onClick={onHuy}>Hủy lần nhận gần nhất</Button>
            )}
          </div>
        </td>
      </tr>
      {moLyDo && (
        <tr>
          <td colSpan={8} className="bg-red-50/50 px-5 py-3">
            <p className="mb-2 text-xs font-semibold uppercase text-slate-500">
              Các lần nhận tiền của ca #{ca.shiftId}
            </p>
            <ul className="space-y-1.5 text-xs">
              {ca.receipts.map((r) => (
                <li key={r.id} className="rounded border border-slate-200 bg-white px-3 py-2">
                  <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-slate-600">
                    <span>{ngayGio(r.receivedAt)}</span>
                    <span>{r.receivedByName} nhận <b className="text-slate-800">{tien(r.amount)}</b></span>
                    {r.outstandingAfter > 0 ? (
                      <Badge tone="red">Còn thiếu {tien(r.outstandingAfter)}</Badge>
                    ) : (
                      <Badge tone="green">Đủ</Badge>
                    )}
                  </div>
                  {r.reason && <p className="mt-1 text-slate-700"><b>Lý do:</b> {r.reason}</p>}
                </li>
              ))}
            </ul>
          </td>
        </tr>
      )}
      {moChiTiet && (
        <tr>
          <td colSpan={8} className="bg-slate-50 px-5 py-3">
            <ChiTietKhoanThuCa shiftId={ca.shiftId} />
          </td>
        </tr>
      )}
    </>
  )
}

function ChiTietKhoanThuCa({ shiftId }: { shiftId: number }) {
  const { data: khoanThu, isLoading } = useKhoanThuCuaCa(shiftId)

  if (isLoading || !khoanThu) return <Spinner />
  if (khoanThu.length === 0) {
    return <p className="text-xs text-slate-500">Lễ tân không thu khoản nào trong ca này.</p>
  }

  return (
    <table className="w-full text-xs">
      <thead className="text-left uppercase text-slate-500">
        <tr>
          <th className="px-3 py-2">Mã thu</th>
          <th className="px-3 py-2">Hợp đồng / Hóa đơn</th>
          <th className="px-3 py-2">Gói tập</th>
          <th className="px-3 py-2">Hội viên</th>
          <th className="px-3 py-2">Hình thức</th>
          <th className="px-3 py-2 text-right">Số tiền</th>
          <th className="px-3 py-2">Thời điểm</th>
        </tr>
      </thead>
      <tbody className="divide-y divide-slate-200">
        {khoanThu.map((l) => (
          <tr key={l.id}>
            <td className="px-3 py-2 font-mono">{l.paymentNo}</td>
            <td className="px-3 py-2">
              <div className="font-mono text-slate-700">{l.registrationCode}</div>
              <div className="font-mono text-[11px] text-slate-400">{l.invoiceNo}</div>
            </td>
            <td className="px-3 py-2 text-slate-700">{l.packageName}</td>
            <td className="px-3 py-2 font-medium text-slate-800">{l.memberName}</td>
            <td className="px-3 py-2 text-slate-600">{tenHinhThucThanhToan(l.method)}</td>
            <td className={`px-3 py-2 text-right font-bold ${l.amount < 0 ? 'text-red-600' : 'text-emerald-700'}`}>
              {l.amount < 0 ? '' : '+'}{tien(l.amount)}
            </td>
            <td className="px-3 py-2 text-slate-500">{ngayGio(l.paidAt)}</td>
          </tr>
        ))}
      </tbody>
    </table>
  )
}

// =============================================================================
// TAB 2: Doanh thu theo tháng (E3)
// =============================================================================

function TabDoanhThu() {
  const today = new Date()
  const [month, setMonth] = useState(today.getMonth() + 1)
  const [year, setYear] = useState(today.getFullYear())

  const { data: report, isLoading } = useRevenueReport(month, year)

  if (isLoading) return <Spinner />

  const theoPhuongThuc = Object.entries(report?.revenueByMethod ?? {})

  return (
    <div className="space-y-6">
      {/* Bộ lọc tháng/năm */}
      <div className="flex items-center gap-3">
        <label className="text-sm font-medium text-slate-700">Kỳ báo cáo:</label>
        <select
          value={month}
          onChange={(e) => setMonth(Number(e.target.value))}
          className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
        >
          {Array.from({ length: 12 }, (_, i) => i + 1).map((m) => (
            <option key={m} value={m}>Tháng {m}</option>
          ))}
        </select>
        <select
          value={year}
          onChange={(e) => setYear(Number(e.target.value))}
          className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
        >
          {CAC_NAM_CHON.map((y) => (
            <option key={y} value={y}>Năm {y}</option>
          ))}
        </select>
      </div>

      <Card>
        <CardBody>
          <p className="text-xs font-semibold uppercase tracking-wide text-slate-500">
            Doanh thu tháng {month}/{year}
          </p>
          <p className="mt-2 text-2xl font-bold text-emerald-700">
            {tien(report?.totalRevenue ?? 0)}
          </p>
          <p className="mt-1 text-xs text-slate-400">
            Tổng các khoản đã thu trong tháng (mọi hình thức). Gói tập thu tiền tháng nào được tính trọn vào tháng đó.
          </p>
        </CardBody>
      </Card>

      <Card>
        <CardHeader
          title="Doanh thu theo phương thức thanh toán"
          subtitle="Phân rã tổng doanh thu của tháng"
          action={<Badge tone="blue">{theoPhuongThuc.length} phương thức</Badge>}
        />
        <CardBody className="p-0">
          {theoPhuongThuc.length === 0 ? (
            <EmptyState title="Chưa có khoản thu nào trong tháng này" />
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-sm">
                <thead className="border-b border-slate-100 bg-slate-50 text-left text-xs uppercase text-slate-500">
                  <tr>
                    <th className="px-5 py-3">Phương thức</th>
                    <th className="px-5 py-3 text-right">Số tiền</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {theoPhuongThuc.map(([phuongThuc, soTien]) => (
                    <tr key={phuongThuc} className="hover:bg-slate-50">
                      <td className="px-5 py-3 font-medium text-slate-800">
                        {tenHinhThucThanhToan(phuongThuc)}
                      </td>
                      <td className="px-5 py-3 text-right font-semibold text-emerald-700">{tien(soTien)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </CardBody>
      </Card>
    </div>
  )
}

// =============================================================================
// TAB 3: Bảng lương (E4 - Payroll Runs)
// =============================================================================

function TabBangLuong() {
  const { user } = useAuth()
  // Duyệt bảng lương chỉ ADMIN được phép (xem FinanceController#approvePayroll,
  // @PreAuthorize("hasRole('ADMIN')")) — Kế toán chỉ tính nháp và chi trả sau khi
  // đã duyệt, không tự duyệt được. Ẩn nút đi để tránh bấm vào dính 403 vô nghĩa.
  const laAdmin = user?.role === 'ADMIN'

  const today = new Date()
  const [calcMonth, setCalcMonth] = useState(today.getMonth() + 1)
  const [calcYear, setCalcYear] = useState(today.getFullYear())
  const [selectedRunId, setSelectedRunId] = useState<number | null>(null)

  const { data: runs, isLoading } = usePayrollRuns()
  const { data: detail } = usePayrollDetail(selectedRunId ?? runs?.[0]?.id ?? null)
  const calculatePayroll = useCalculatePayroll()
  const approvePayroll = useApprovePayroll()
  const payPayroll = usePayPayroll()

  const [editItemId, setEditItemId] = useState<number | null>(null)

  if (isLoading) return <Spinner />

  const activeRun = detail ?? runs?.[0]

  return (
    <div className="space-y-6">
      {/* Action Bar: Tính lương tháng mới */}
      <Card>
        <CardBody className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
          <div className="flex items-center gap-3">
            <span className="text-sm font-semibold text-slate-800">Tính bảng lương mới:</span>
            <select
              value={calcMonth}
              onChange={(e) => setCalcMonth(Number(e.target.value))}
              className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
            >
              {Array.from({ length: 12 }, (_, i) => i + 1).map((m) => (
                <option key={m} value={m}>Tháng {m}</option>
              ))}
            </select>
            <select
              value={calcYear}
              onChange={(e) => setCalcYear(Number(e.target.value))}
              className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
            >
              {CAC_NAM_CHON.map((y) => (
                <option key={y} value={y}>Năm {y}</option>
              ))}
            </select>
          </div>

          <Button
            loading={calculatePayroll.isPending}
            onClick={() => {
              const runHienCo = runs?.find((r) => r.periodMonth === calcMonth && r.periodYear === calcYear)
              if (runHienCo?.hasManualEdits) {
                const dongY = window.confirm(
                  `Bảng lương tháng ${calcMonth}/${calcYear} đã có dòng được chỉnh thưởng/phạt thủ công. ` +
                  'Tính lại sẽ XÓA các chỉnh sửa đó. Bạn có chắc muốn tiếp tục?'
                )
                if (!dongY) return
              }
              calculatePayroll.mutate({ periodMonth: calcMonth, periodYear: calcYear })
            }}
          >
            📊 Tính lương tự động (DRAFT)
          </Button>
        </CardBody>
      </Card>

      {/* Danh sách các đợt lương */}
      <div className="grid gap-6 lg:grid-cols-3">
        <Card className="lg:col-span-1">
          <CardHeader title="Các kỳ lương" subtitle="Lịch sử đợt chạy lương" />
          <CardBody className="p-0">
            {!runs || runs.length === 0 ? (
              <p className="p-4 text-center text-sm text-slate-500">Chưa có bảng lương nào</p>
            ) : (
              <ul className="divide-y divide-slate-100">
                {runs.map((r) => {
                  const isSelected = r.id === (selectedRunId ?? runs[0]?.id)
                  return (
                    <li
                      key={r.id}
                      onClick={() => setSelectedRunId(r.id)}
                      className={`cursor-pointer p-4 transition hover:bg-slate-50 ${
                        isSelected ? 'bg-brand-50/60 border-l-4 border-brand-600' : ''
                      }`}
                    >
                      <div className="flex justify-between items-start">
                        <div>
                          <p className="font-semibold text-slate-900">
                            Tháng {r.periodMonth}/{r.periodYear}
                          </p>
                          <p className="font-mono text-xs text-slate-400">{r.payrollCode}</p>
                        </div>
                        <Badge
                          tone={
                            r.status === 'PAID'
                              ? 'green'
                              : r.status === 'APPROVED'
                              ? 'blue'
                              : 'amber'
                          }
                        >
                          {r.status === 'PAID' ? 'Đã chi trả' : r.status === 'APPROVED' ? 'Đã duyệt' : 'Dự thảo (Draft)'}
                        </Badge>
                      </div>
                      <div className="mt-2 flex justify-between text-xs text-slate-500">
                        <span>Tổng thực lĩnh:</span>
                        <span className="font-bold text-slate-800">{tien(r.totalNetSalary)}</span>
                      </div>
                    </li>
                  )
                })}
              </ul>
            )}
          </CardBody>
        </Card>

        {/* Chi tiết bảng lương đang chọn */}
        <div className="lg:col-span-2 space-y-6">
          {activeRun ? (
            <Card>
              <CardHeader
                title={`Bảng lương Tháng ${activeRun.periodMonth}/${activeRun.periodYear}`}
                subtitle={`Mã: ${activeRun.payrollCode} · Trạng thái: ${activeRun.status}`}
                action={
                  <div className="flex items-center gap-2">
                    {activeRun.status === 'DRAFT' && laAdmin && (
                      <Button
                        loading={approvePayroll.isPending}
                        onClick={() => approvePayroll.mutate(activeRun.id)}
                      >
                        ✓ Duyệt bảng lương
                      </Button>
                    )}
                    {activeRun.status === 'APPROVED' && (
                      <Button
                        variant="primary"
                        loading={payPayroll.isPending}
                        onClick={() => payPayroll.mutate(activeRun.id)}
                      >
                        💳 Xác nhận đã chi trả
                      </Button>
                    )}
                  </div>
                }
              />
              <CardBody className="space-y-4">
                {/* Tổng quan chỉ số */}
                <div className="grid grid-cols-2 sm:grid-cols-4 gap-3 bg-slate-50 p-3 rounded-lg text-sm">
                  <div>
                    <span className="text-xs text-slate-500">Lương cơ bản</span>
                    <p className="font-bold text-slate-800">{tien(activeRun.totalBaseSalary)}</p>
                  </div>
                  <div>
                    <span className="text-xs text-slate-500">Tổng hoa hồng</span>
                    <p className="font-bold text-blue-700">{tien(activeRun.totalCommission)}</p>
                  </div>
                  <div>
                    <span className="text-xs text-slate-500">Thưởng / Phạt</span>
                    <p className="font-bold text-slate-800">
                      +{tien(activeRun.totalBonus)} / -{tien(activeRun.totalDeduction)}
                    </p>
                  </div>
                  <div>
                    <span className="text-xs text-slate-500">Tổng chi trả</span>
                    <p className="font-bold text-emerald-700 text-base">{tien(activeRun.totalNetSalary)}</p>
                  </div>
                </div>

                {/* Bảng chi tiết nhân viên */}
                <div className="overflow-x-auto">
                  <table className="w-full text-xs">
                    <thead className="border-b border-slate-100 bg-slate-50 text-left uppercase text-slate-500">
                      <tr>
                        <th className="px-3 py-2">Nhân viên</th>
                        <th className="px-3 py-2">Phòng ban</th>
                        <th className="px-3 py-2 text-right">Lương cứng</th>
                        <th className="px-3 py-2 text-right">Hoa hồng PT</th>
                        <th className="px-3 py-2 text-right">Hoa hồng Sales</th>
                        <th className="px-3 py-2 text-right">Thưởng/Phạt</th>
                        <th className="px-3 py-2 text-right font-bold">Thực lĩnh</th>
                        <th className="px-3 py-2"></th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100">
                      {activeRun.items?.map((item) => (
                        <tr key={item.id} className="hover:bg-slate-50">
                          <td className="px-3 py-2.5 font-medium text-slate-800">
                            {item.employeeName}
                            <span className="block font-mono text-[10px] text-slate-400">{item.employeeCode}</span>
                          </td>
                          <td className="px-3 py-2.5 text-slate-600">{item.department}</td>
                          <td className="px-3 py-2.5 text-right text-slate-600">{tien(item.baseSalary)}</td>
                          <td className="px-3 py-2.5 text-right text-blue-700">
                            {item.ptSessionsCount > 0 && `${item.ptSessionsCount} buổi `}
                            {tien(item.ptCommission)}
                          </td>
                          <td className="px-3 py-2.5 text-right text-blue-700">{tien(item.salesCommission)}</td>
                          <td className="px-3 py-2.5 text-right text-slate-600">
                            +{tien(item.bonusAmount)} / -{tien(item.deductionAmount)}
                          </td>
                          <td className="px-3 py-2.5 text-right font-bold text-emerald-700">
                            {tien(item.netSalary)}
                          </td>
                          <td className="px-3 py-2.5 text-right">
                            {activeRun.status === 'DRAFT' && (
                              <button
                                onClick={() => setEditItemId(item.id)}
                                className="text-brand-600 hover:text-brand-800 font-semibold"
                              >
                                Sửa
                              </button>
                            )}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </CardBody>
            </Card>
          ) : (
            <Card>
              <CardBody>
                <EmptyState title="Chọn một bảng lương bên trái để xem chi tiết" />
              </CardBody>
            </Card>
          )}
        </div>
      </div>

      {editItemId && (
        <HopThoaiSuaLuong
          itemId={editItemId}
          item={activeRun?.items?.find((i) => i.id === editItemId)}
          onClose={() => setEditItemId(null)}
        />
      )}
    </div>
  )
}

function HopThoaiSuaLuong({
  itemId, item, onClose,
}: {
  itemId: number
  item?: PayrollRun['items'][0]
  onClose: () => void
}) {
  const updateItem = useUpdatePayrollItem()
  const [bonus, setBonus] = useState(String(item?.bonusAmount ?? 0))
  const [deduction, setDeduction] = useState(String(item?.deductionAmount ?? 0))
  const [note, setNote] = useState(item?.note ?? '')
  const [validationError, setValidationError] = useState<string | null>(null)

  const handleSave = () => {
    const bonusAmount = Number(bonus)
    const deductionAmount = Number(deduction)
    if (bonusAmount < 0 || deductionAmount < 0) {
      setValidationError('Tiền thưởng và khấu trừ không được âm')
      return
    }
    setValidationError(null)
    updateItem.mutate(
      { itemId, bonusAmount, deductionAmount, note: note || undefined },
      { onSuccess: onClose }
    )
  }

  return (
    <Modal open={true} title={`Điều chỉnh lương: ${item?.employeeName}`} onClose={onClose}>
      <div className="space-y-4">
        <Input
          label="Tiền thưởng thêm (VND)"
          type="number"
          value={bonus}
          onChange={(e) => setBonus(e.target.value)}
        />
        <Input
          label="Tiền khấu trừ / Phạt (VND)"
          type="number"
          value={deduction}
          onChange={(e) => setDeduction(e.target.value)}
        />
        <Input
          label="Ghi chú điều chỉnh"
          value={note}
          onChange={(e) => setNote(e.target.value)}
          placeholder="Thưởng chuyên cần / Phạt đi muộn..."
        />

        {validationError && <Alert tone="error">{validationError}</Alert>}
        {updateItem.error instanceof ApiError && <Alert tone="error">{updateItem.error.message}</Alert>}

        <div className="flex justify-end gap-2 pt-2">
          <Button variant="secondary" onClick={onClose}>Hủy</Button>
          <Button loading={updateItem.isPending} onClick={handleSave}>Lưu điều chỉnh</Button>
        </div>
      </div>
    </Modal>
  )
}

// =============================================================================
// TAB 4: Chi phí & Lợi nhuận (E5 - Expenses)
// =============================================================================

function TabChiPhiVaLoiNhuan() {
  const today = new Date()
  const [month, setMonth] = useState(today.getMonth() + 1)
  const [year, setYear] = useState(today.getFullYear())
  const [openCreate, setOpenCreate] = useState(false)

  const { data: pnl, isLoading: isPnlLoading } = useProfitLossReport(month, year)
  const { data: expenses, isLoading: isExpLoading } = useExpenses()
  const deleteExpense = useDeleteExpense()
  const [dangSuaChiPhi, setDangSuaChiPhi] = useState<Expense | null>(null)

  if (isPnlLoading || isExpLoading) return <Spinner />

  return (
    <div className="space-y-6">
      {/* Bộ lọc tháng & Nút thêm chi phí */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div className="flex items-center gap-3">
          <span className="text-sm font-semibold text-slate-800">Kỳ kinh doanh:</span>
          <select
            value={month}
            onChange={(e) => setMonth(Number(e.target.value))}
            className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
          >
            {Array.from({ length: 12 }, (_, i) => i + 1).map((m) => (
              <option key={m} value={m}>Tháng {m}</option>
            ))}
          </select>
          <select
            value={year}
            onChange={(e) => setYear(Number(e.target.value))}
            className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
          >
            {CAC_NAM_CHON.map((y) => (
              <option key={y} value={y}>Năm {y}</option>
            ))}
          </select>
        </div>

        <Button onClick={() => setOpenCreate(true)}>+ Ghi nhận khoản chi mới</Button>
      </div>

      {/* Báo cáo P&L (Profit & Loss) */}
      <div className="grid grid-cols-1 sm:grid-cols-4 gap-4">
        <Card>
          <CardBody>
            <span className="text-xs font-semibold uppercase text-slate-500">1. Tổng doanh thu</span>
            <p className="mt-2 text-2xl font-bold text-emerald-700">{tien(pnl?.revenue ?? 0)}</p>
            <p className="mt-1 text-xs text-slate-400">Các khoản đã thu trong kỳ</p>
          </CardBody>
        </Card>

        <Card>
          <CardBody>
            <span className="text-xs font-semibold uppercase text-slate-500">2. Chi phí vận hành</span>
            <p className="mt-2 text-2xl font-bold text-red-600">{tien(pnl?.operatingExpenses ?? 0)}</p>
            <p className="mt-1 text-xs text-slate-400">Điện, nước, mặt bằng, sửa máy</p>
          </CardBody>
        </Card>

        <Card>
          <CardBody>
            <span className="text-xs font-semibold uppercase text-slate-500">3. Chi phí lương nhân sự</span>
            <p className="mt-2 text-2xl font-bold text-amber-600">{tien(pnl?.salaryExpenses ?? 0)}</p>
            <p className="mt-1 text-xs text-slate-400">Bảng lương đã duyệt trong kỳ</p>
          </CardBody>
        </Card>

        <Card>
          <CardBody>
            <span className="text-xs font-semibold uppercase text-slate-500">4. Lợi nhuận ròng (P&L)</span>
            <p className={`mt-2 text-2xl font-bold ${(pnl?.netProfit ?? 0) >= 0 ? 'text-emerald-700' : 'text-red-700'}`}>
              {tien(pnl?.netProfit ?? 0)}
            </p>
            <p className="mt-1 text-xs text-slate-400">
              {(pnl?.netProfit ?? 0) >= 0 ? 'Lãi ròng' : 'Thâm hụt / Lỗ'}
            </p>
          </CardBody>
        </Card>
      </div>

      {/* Danh sách các khoản chi */}
      <Card>
        <CardHeader
          title="Sổ theo dõi chi phí phòng gym"
          subtitle="Các khoản chi mặt bằng, điện nước, vật tư và bảo trì thiết bị"
          action={<Badge tone="red">{expenses?.length ?? 0} khoản chi</Badge>}
        />
        <CardBody className="p-0">
          {deleteExpense.error instanceof ApiError && (
            <div className="p-4"><Alert tone="error">{deleteExpense.error.message}</Alert></div>
          )}
          {!expenses || expenses.length === 0 ? (
            <EmptyState title="Chưa có khoản chi nào được ghi nhận" />
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-sm">
                <thead className="border-b border-slate-100 bg-slate-50 text-left text-xs uppercase text-slate-500">
                  <tr>
                    <th className="px-5 py-3">Mã chi phí</th>
                    <th className="px-5 py-3">Danh mục</th>
                    <th className="px-5 py-3">Tiêu đề khoản chi</th>
                    <th className="px-5 py-3">Ngày chi</th>
                    <th className="px-5 py-3 text-right">Số tiền</th>
                    <th className="px-5 py-3">Hình thức</th>
                    <th className="px-5 py-3">Người ghi</th>
                    <th className="px-5 py-3"></th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {expenses.map((e) => (
                    <tr key={e.id} className="hover:bg-slate-50">
                      <td className="px-5 py-3 font-mono text-xs text-slate-600">{e.expenseNo}</td>
                      <td className="px-5 py-3">
                        <Badge tone="gray">{tenDanhMucChiPhi(e.category)}</Badge>
                      </td>
                      <td className="px-5 py-3 font-medium text-slate-800">{e.title}</td>
                      <td className="px-5 py-3 text-slate-600">{e.spentAt}</td>
                      <td className="px-5 py-3 text-right font-bold text-red-600">-{tien(e.amount)}</td>
                      <td className="px-5 py-3 text-xs text-slate-600">{tenHinhThucThanhToan(e.paymentMethod)}</td>
                      <td className="px-5 py-3 text-xs text-slate-500">{e.spentByName ?? '—'}</td>
                      <td className="px-5 py-3 text-right space-x-2 whitespace-nowrap">
                        <button
                          onClick={() => setDangSuaChiPhi(e)}
                          className="text-xs text-slate-600 hover:text-slate-900 font-semibold"
                        >
                          Sửa
                        </button>
                        <button
                          onClick={() => {
                            if (window.confirm(`Xóa khoản chi "${e.title}" (${tien(e.amount)})? Không thể hoàn tác.`)) {
                              deleteExpense.mutate(e.id)
                            }
                          }}
                          className="text-xs text-red-600 hover:text-red-800 font-semibold"
                        >
                          Xóa
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </CardBody>
      </Card>

      <HopThoaiThemChiPhi open={openCreate} onClose={() => setOpenCreate(false)} />

      {dangSuaChiPhi && (
        <HopThoaiSuaChiPhi expense={dangSuaChiPhi} onClose={() => setDangSuaChiPhi(null)} />
      )}
    </div>
  )
}

function HopThoaiThemChiPhi({ open, onClose }: { open: boolean; onClose: () => void }) {
  const createExp = useCreateExpense()

  const [category, setCategory] = useState<ExpenseCategory>('UTILITIES')
  const [title, setTitle] = useState('')
  const [amount, setAmount] = useState('')
  const [spentAt, setSpentAt] = useState(new Date().toISOString().slice(0, 10))
  const [paymentMethod, setPaymentMethod] = useState<PaymentMethod>('BANK_TRANSFER')
  const [note, setNote] = useState('')

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault()
    if (!title || !amount) return

    createExp.mutate(
      {
        category,
        title: title.trim(),
        amount: Number(amount),
        spentAt,
        paymentMethod,
        note: note.trim() || undefined,
      },
      {
        onSuccess: () => {
          setTitle('')
          setAmount('')
          setNote('')
          onClose()
        },
      }
    )
  }

  return (
    <Modal open={open} title="Ghi nhận khoản chi mới" onClose={onClose}>
      <form onSubmit={handleSubmit} className="space-y-4">
        <div>
          <label className="mb-1 block text-sm font-medium text-slate-700">Danh mục chi phí *</label>
          <select
            value={category}
            onChange={(e) => setCategory(e.target.value as ExpenseCategory)}
            className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
          >
            <option value="UTILITIES">Điện / Nước / Internet (UTILITIES)</option>
            <option value="RENT">Tiền thuê mặt bằng (RENT)</option>
            <option value="EQUIPMENT_MAINTENANCE">Bảo trì máy móc / Thiết bị (EQUIPMENT_MAINTENANCE)</option>
            <option value="MARKETING">Quảng cáo / Marketing (MARKETING)</option>
            <option value="SUPPLIES">Vật tư / Dụng cụ / Nước uống (SUPPLIES)</option>
            <option value="OTHER">Chi phí khác (OTHER)</option>
          </select>
        </div>

        <Input
          label="Tiêu đề khoản chi *"
          value={title}
          onChange={(e) => setTitle(e.target.value)}
          placeholder="VD: Hóa đơn tiền điện tháng 8/2026"
          required
        />

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <Input
            label="Số tiền (VND) *"
            type="number"
            value={amount}
            onChange={(e) => setAmount(e.target.value)}
            placeholder="15000000"
            required
          />
          <Input
            label="Ngày chi *"
            type="date"
            value={spentAt}
            onChange={(e) => setSpentAt(e.target.value)}
            required
          />
        </div>

        <div>
          <label className="mb-1 block text-sm font-medium text-slate-700">Hình thức thanh toán</label>
          <select
            value={paymentMethod}
            onChange={(e) => setPaymentMethod(e.target.value as PaymentMethod)}
            className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
          >
            <option value="BANK_TRANSFER">Chuyển khoản (BANK_TRANSFER)</option>
            <option value="CASH">Tiền mặt (CASH)</option>
            <option value="CARD_POS">Thẻ POS (CARD_POS)</option>
            <option value="E_WALLET">Ví điện tử (E_WALLET)</option>
          </select>
        </div>

        <Input
          label="Ghi chú"
          value={note}
          onChange={(e) => setNote(e.target.value)}
          placeholder="Mã hóa đơn EVN / Ghi chú thêm..."
        />

        {createExp.error instanceof ApiError && <Alert tone="error">{createExp.error.message}</Alert>}

        <div className="flex justify-end gap-2 pt-2">
          <Button variant="secondary" type="button" onClick={onClose}>Hủy</Button>
          <Button type="submit" loading={createExp.isPending}>Lưu khoản chi</Button>
        </div>
      </form>
    </Modal>
  )
}

/** Sửa khoản chi nhập sai (số tiền, tiêu đề, ngày chi...). */
function HopThoaiSuaChiPhi({ expense, onClose }: { expense: Expense; onClose: () => void }) {
  const updateExp = useUpdateExpense()

  const [category, setCategory] = useState<ExpenseCategory>(expense.category)
  const [title, setTitle] = useState(expense.title)
  const [amount, setAmount] = useState(String(expense.amount))
  const [spentAt, setSpentAt] = useState(expense.spentAt)
  const [paymentMethod, setPaymentMethod] = useState<PaymentMethod>(expense.paymentMethod)
  const [note, setNote] = useState(expense.note ?? '')

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault()
    if (!title || !amount) return

    updateExp.mutate(
      {
        id: expense.id,
        category,
        title: title.trim(),
        amount: Number(amount),
        spentAt,
        paymentMethod,
        note: note.trim() || undefined,
      },
      { onSuccess: onClose }
    )
  }

  return (
    <Modal open title={`Sửa khoản chi — ${expense.expenseNo}`} onClose={onClose}>
      <form onSubmit={handleSubmit} className="space-y-4">
        <div>
          <label className="mb-1 block text-sm font-medium text-slate-700">Danh mục chi phí *</label>
          <select
            value={category}
            onChange={(e) => setCategory(e.target.value as ExpenseCategory)}
            className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
          >
            <option value="UTILITIES">Điện / Nước / Internet (UTILITIES)</option>
            <option value="RENT">Tiền thuê mặt bằng (RENT)</option>
            <option value="EQUIPMENT_MAINTENANCE">Bảo trì máy móc / Thiết bị (EQUIPMENT_MAINTENANCE)</option>
            <option value="MARKETING">Quảng cáo / Marketing (MARKETING)</option>
            <option value="SUPPLIES">Vật tư / Dụng cụ / Nước uống (SUPPLIES)</option>
            <option value="OTHER">Chi phí khác (OTHER)</option>
          </select>
        </div>

        <Input
          label="Tiêu đề khoản chi *"
          value={title}
          onChange={(e) => setTitle(e.target.value)}
          required
        />

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <Input
            label="Số tiền (VND) *"
            type="number"
            value={amount}
            onChange={(e) => setAmount(e.target.value)}
            required
          />
          <Input
            label="Ngày chi *"
            type="date"
            value={spentAt}
            onChange={(e) => setSpentAt(e.target.value)}
            required
          />
        </div>

        <div>
          <label className="mb-1 block text-sm font-medium text-slate-700">Hình thức thanh toán</label>
          <select
            value={paymentMethod}
            onChange={(e) => setPaymentMethod(e.target.value as PaymentMethod)}
            className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
          >
            <option value="BANK_TRANSFER">Chuyển khoản (BANK_TRANSFER)</option>
            <option value="CASH">Tiền mặt (CASH)</option>
            <option value="CARD_POS">Thẻ POS (CARD_POS)</option>
            <option value="E_WALLET">Ví điện tử (E_WALLET)</option>
          </select>
        </div>

        <Input
          label="Ghi chú"
          value={note}
          onChange={(e) => setNote(e.target.value)}
        />

        {updateExp.error instanceof ApiError && <Alert tone="error">{updateExp.error.message}</Alert>}

        <div className="flex justify-end gap-2 pt-2">
          <Button variant="secondary" type="button" onClick={onClose}>Hủy</Button>
          <Button type="submit" loading={updateExp.isPending}>Lưu</Button>
        </div>
      </form>
    </Modal>
  )
}

function tenDanhMucChiPhi(cat: string) {
  switch (cat) {
    case 'RENT': return 'Mặt bằng'
    case 'UTILITIES': return 'Điện / Nước'
    case 'EQUIPMENT_MAINTENANCE': return 'Bảo trì máy'
    case 'SUPPLIES': return 'Vật tư'
    case 'MARKETING': return 'Marketing'
    default: return 'Khác'
  }
}
