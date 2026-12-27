import { useState, type ReactNode } from 'react'
import { useAdminDashboard } from '@/hooks/useAdmin'
import { Card, CardBody, CardHeader } from '@/components/ui/Card'
import { Badge } from '@/components/ui/Badge'
import { Button } from '@/components/ui/Button'
import { Spinner } from '@/components/ui/Spinner'
import { tien } from '@/lib/format'
import { ngayGio, tenNhomChiPhi } from '@/lib/format-cde'
import { BieuDoSoSanh } from '@/components/BieuDoSoSanh'
import { BieuDoLoiNhuan } from '@/components/BieuDoLoiNhuan'

/** 'YYYY-MM' của tháng hiện tại theo giờ máy người dùng. */
function kyHienTai() {
  const d = new Date()
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`
}

/**
 * Dashboard tổng quan cho Admin — Hội viên, Doanh thu & chi phí theo tháng, Vận hành
 * hôm nay, và hai danh sách ca thiếu tiền (lễ tân / Kế toán) mặc định ẩn. Nhóm PT & CRM
 * chưa làm, để dịp sau.
 */
export function AdminDashboardPage() {
  const [ky, setKy] = useState(kyHienTai)
  const { data, isLoading, isFetching } = useAdminDashboard(ky)

  if (isLoading) return <Spinner />
  if (!data) return null

  const { membersOverview: hv, revenueOverview: dt, operationsToday: vh, cashShiftIssues: ca, monthlyProfit } = data
  const nhanKy = `${String(dt.month).padStart(2, '0')}/${dt.year}`

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold text-slate-900">Dashboard Admin</h1>
          <p className="text-sm text-slate-500">Tổng quan hội viên, doanh thu, chi phí và vận hành</p>
        </div>
        <label className="text-sm text-slate-600">
          <span className="mb-1 block text-xs text-slate-500">
            Kỳ xem (doanh thu, chi phí){isFetching && ' · đang tải…'}
          </span>
          <input
            type="month"
            value={ky}
            max={kyHienTai()}
            onChange={(e) => e.target.value && setKy(e.target.value)}
            className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
          />
        </label>
      </div>

      <Card>
        <CardHeader title="Hội viên" />
        <CardBody>
          <div className="grid grid-cols-2 gap-4 sm:grid-cols-4">
            <O nhan="Đang hoạt động" giaTri={hv.activeCount} mau="text-emerald-700" />
            <O nhan="Mới trong tháng" giaTri={hv.newThisMonthCount} />
            <O nhan="Gói tập sắp hết hạn" giaTri={hv.expiringSoonCount}
               mau={hv.expiringSoonCount > 0 ? 'text-amber-700' : undefined} />
            <O nhan="Đang bảo lưu" giaTri={hv.frozenCount} />
          </div>
          <div className="mt-5 border-t border-slate-100 pt-4">
            <BieuDoSoSanh duLieu={[
              { nhan: 'Đang hoạt động', giaTri: hv.activeCount, mau: 'thanhcong' },
              { nhan: 'Mới trong tháng', giaTri: hv.newThisMonthCount },
              { nhan: 'Gói tập sắp hết hạn', giaTri: hv.expiringSoonCount,
                mau: hv.expiringSoonCount > 0 ? 'canhbao' : 'default' },
              { nhan: 'Đang bảo lưu', giaTri: hv.frozenCount },
            ]} />
          </div>
        </CardBody>
      </Card>

      <Card>
        <CardHeader
          title={`Doanh thu & chi phí tháng ${nhanKy}`}
          subtitle="Doanh thu = tổng khoản đã thu trong tháng. Chi phí = chi phí vận hành đã ghi sổ + lương nhân viên"
        />
        <CardBody>
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
            <O nhan="Doanh thu" giaTri={tien(dt.revenue)} mau="text-emerald-700" />
            <O nhan="Tổng chi phí" giaTri={tien(dt.totalCost)} mau="text-amber-700" />
            <O nhan="Doanh thu trừ chi phí" giaTri={tien(dt.balance)}
               mau={dt.balance < 0 ? 'text-red-700' : 'text-slate-900'} />
          </div>

          <div className="mt-5 border-t border-slate-100 pt-4">
            <p className="mb-2 text-sm font-medium text-slate-700">Chi phí gồm</p>
            <ul className="divide-y divide-slate-100 rounded-lg border border-slate-200 text-sm">
              {dt.expensesByCategory.map((c) => (
                <li key={c.category} className="flex justify-between px-3 py-2">
                  <span className="text-slate-600">{tenNhomChiPhi(c.category)}</span>
                  <span className="font-medium text-slate-900">{tien(c.amount)}</span>
                </li>
              ))}
              {dt.expensesByCategory.length === 0 && (
                <li className="px-3 py-2 text-slate-400">Chưa ghi chi phí vận hành nào trong tháng này</li>
              )}
              <li className="flex justify-between px-3 py-2">
                <span className="text-slate-600">
                  Lương nhân viên
                  {dt.salaryCost === 0 && (
                    <span className="ml-2 text-xs text-slate-400">(chưa có bảng lương được duyệt)</span>
                  )}
                </span>
                <span className="font-medium text-slate-900">{tien(dt.salaryCost)}</span>
              </li>
            </ul>
          </div>

          <div className="mt-5 border-t border-slate-100 pt-4">
            <BieuDoSoSanh
              dinhDangGiaTri={(v) => tien(v)}
              duLieu={[
                { nhan: 'Doanh thu', giaTri: dt.revenue, mau: 'thanhcong' },
                { nhan: 'Chi phí', giaTri: dt.totalCost, mau: 'canhbao' },
              ]}
            />
          </div>

          <div className="mt-5 border-t border-slate-100 pt-4">
            <p className="mb-2 text-sm font-medium text-slate-700">
              Lợi nhuận 12 tháng năm {dt.year}
              <span className="ml-2 text-xs font-normal text-slate-400">
                doanh thu trừ chi phí · xanh = lãi, đỏ = lỗ
              </span>
            </p>
            <BieuDoLoiNhuan duLieu={monthlyProfit} />
          </div>
        </CardBody>
      </Card>

      <Card>
        <CardHeader title="Vận hành hôm nay" subtitle="Việc đáng chú ý ngay lúc này" />
        <CardBody>
          <div className="grid grid-cols-2 gap-4 sm:grid-cols-4">
            <O nhan="Lượt check-in" giaTri={vh.checkInsToday} />
            <O nhan="Lượt bị chặn" giaTri={vh.deniedToday}
               mau={vh.deniedToday > 0 ? 'text-amber-700' : undefined} />
            <O nhan="Ca thu ngân đang mở" giaTri={vh.openCashShifts} />
            <O nhan="Phản hồi cần xử lý" giaTri={vh.openFeedbacksCount} />
            <O nhan="Thiết bị cần sửa" giaTri={vh.equipmentNeedsRepairCount}
               mau={vh.equipmentNeedsRepairCount > 0 ? 'text-amber-700' : undefined} />
            <O nhan="Bảng lương chờ Admin duyệt" giaTri={vh.draftPayrollRunsCount} />
          </div>
        </CardBody>
      </Card>

      <DanhSachAn
        tieuDe={`Lễ tân không thu đủ tiền — tháng ${nhanKy}`}
        moTa="Ca thu ngân mà tiền thực thu chưa khớp với số liệu ghi nhận (kèm lý do lễ tân ghi)."
        soMuc={ca.receptionist.length}
      >
        <Bang
          cot={['Ca', 'Lễ tân', 'Đóng ca', 'Theo sổ', 'Đếm được', 'Lệch', 'Lý do']}
          trong="Không có ca nào lệch tiền trong tháng này"
          dong={ca.receptionist.map((c) => [
            `#${c.shiftId}`,
            `${c.employeeName} (${c.employeeCode})`,
            ngayGio(c.closedAt),
            tien(c.expected),
            tien(c.counted),
            <span key="l" className={c.difference < 0 ? 'font-medium text-red-700' : 'font-medium text-amber-700'}>
              {c.difference < 0 ? 'Thiếu ' : 'Thừa '}{tien(Math.abs(c.difference))}
            </span>,
            c.reason ?? '—',
          ])}
        />
      </DanhSachAn>

      <DanhSachAn
        tieuDe={`Kế toán nhận thiếu tiền — tháng ${nhanKy}`}
        moTa="Các lần kế toán tiếp nhận tiền từ ca thu ngân trong tháng nhưng số tiền bàn giao chưa đầy đủ, kèm lý do kế toán ghi nhận."
        soMuc={ca.accountant.length}
      >
        <Bang
          cot={['Ca', 'Lễ tân', 'Đóng ca', 'Kế toán nhận', 'Đã nhận', 'Còn thiếu', 'Lý do', 'Tình trạng']}
          trong="Không có lần nhận thiếu nào trong tháng này"
          dong={ca.accountant.map((c) => [
            `#${c.shiftId}`,
            `${c.receptionistName} (${c.receptionistCode})`,
            ngayGio(c.shiftClosedAt),
            <span key="k">{c.accountantName}<br /><span className="text-xs text-slate-400">{ngayGio(c.receivedAt)}</span></span>,
            tien(c.received),
            <span key="t" className="font-medium text-red-700">{tien(c.outstandingAfter)}</span>,
            c.reason ?? '—',
            c.stillOutstanding
              ? <Badge key="s" tone="red">Còn thiếu</Badge>
              : <Badge key="s" tone="green">Đã bù đủ sau đó</Badge>,
          ])}
        />
      </DanhSachAn>
    </div>
  )
}

function O({ nhan, giaTri, mau = 'text-slate-900', goiY }: {
  nhan: string; giaTri: number | string; mau?: string; goiY?: string
}) {
  return (
    <div>
      <p className="text-xs text-slate-500">{nhan}</p>
      <p className={`mt-1 text-2xl font-bold ${mau}`}>{giaTri}</p>
      {goiY && <p className="mt-1 text-xs text-slate-400">{goiY}</p>}
    </div>
  )
}

/** Khối mặc định ẩn: chỉ thấy tiêu đề + số mục, bấm nút mới mở danh sách. */
function DanhSachAn({ tieuDe, moTa, soMuc, children }: {
  tieuDe: string; moTa: string; soMuc: number; children: ReactNode
}) {
  const [mo, setMo] = useState(false)
  return (
    <Card>
      <CardHeader
        title={
          <span className="flex items-center gap-2">
            {tieuDe}
            <Badge tone={soMuc > 0 ? 'red' : 'gray'}>{soMuc}</Badge>
          </span>
        }
        subtitle={moTa}
        action={
          <Button variant="secondary" onClick={() => setMo((v) => !v)} aria-expanded={mo}>
            {mo ? 'Ẩn' : 'Xem chi tiết'}
          </Button>
        }
      />
      {mo && <CardBody>{children}</CardBody>}
    </Card>
  )
}

function Bang({ cot, dong, trong }: { cot: string[]; dong: ReactNode[][]; trong: string }) {
  if (dong.length === 0) return <p className="text-sm text-slate-400">{trong}</p>
  return (
    <div className="overflow-x-auto">
      <table className="w-full text-left text-sm">
        <thead>
          <tr className="border-b border-slate-200 text-xs uppercase text-slate-500">
            {cot.map((c) => <th key={c} className="whitespace-nowrap px-2 py-2 font-medium">{c}</th>)}
          </tr>
        </thead>
        <tbody>
          {dong.map((d, i) => (
            <tr key={i} className="border-b border-slate-100 align-top">
              {d.map((o, j) => <td key={j} className="px-2 py-2 text-slate-700">{o}</td>)}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
