import { useState } from 'react'
import { useBaoCaoCheckIn } from '@/hooks/useAdmin'
import { Card, CardBody, CardHeader } from '@/components/ui/Card'
import { Badge } from '@/components/ui/Badge'
import { Input } from '@/components/ui/Input'
import { EmptyState, Spinner } from '@/components/ui/Spinner'
import { ngay, tenVaiTro } from '@/lib/format'
import { tenKetQuaCheckIn } from '@/lib/format-cde'

/** Ngày local dạng YYYY-MM-DD (không dùng toISOString — quy đổi UTC làm lệch ngày ở múi giờ +7). */
function homNayIso(): string {
  const d = new Date()
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

function gio(iso: string): string {
  return new Date(iso).toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' })
}

/**
 * Admin xem kết quả kiểm soát ra vào: bao nhiêu lượt cho vào, bao nhiêu lượt bị từ chối,
 * và với từng lượt bị từ chối thì ai (hội viên), vì sao (lý do), lễ tân nào xử lý.
 */
export function BaoCaoCheckInPage() {
  const [tuNgay, setTuNgay] = useState(homNayIso)
  const [denNgay, setDenNgay] = useState(homNayIso)
  const { data, isLoading } = useBaoCaoCheckIn(tuNgay, denNgay)

  const khoangSai = !!tuNgay && !!denNgay && tuNgay > denNgay
  const tyLeTuChoi = data && data.totalCount > 0
    ? Math.round((data.deniedCount / data.totalCount) * 100)
    : 0

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-slate-900">Báo cáo check-in</h1>
        <p className="text-sm text-slate-500">
          Số lượt được vào, số lượt bị từ chối và chi tiết từng lượt bị từ chối
        </p>
      </div>

      <Card>
        <CardBody>
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-4">
            <Input label="Từ ngày" type="date" value={tuNgay} max={denNgay || undefined}
                   onChange={(e) => setTuNgay(e.target.value)} />
            <Input label="Đến ngày" type="date" value={denNgay} min={tuNgay || undefined}
                   onChange={(e) => setDenNgay(e.target.value)}
                   error={khoangSai ? 'Phải sau hoặc bằng ngày bắt đầu' : undefined} />
          </div>
        </CardBody>
      </Card>

      {isLoading ? (
        <Spinner />
      ) : !data ? null : (
        <>
          <Card>
            <CardHeader title="Tổng quan"
                        subtitle={`${ngay(data.from)} – ${ngay(data.to)}`} />
            <CardBody>
              <div className="grid grid-cols-2 gap-4 sm:grid-cols-4">
                <O nhan="Tổng lượt quét" giaTri={data.totalCount} />
                <O nhan="Cho vào" giaTri={data.allowedCount} mau="text-emerald-700" />
                <O nhan="Bị từ chối" giaTri={data.deniedCount}
                   mau={data.deniedCount > 0 ? 'text-red-700' : undefined} />
                <O nhan="Tỷ lệ bị từ chối" giaTri={`${tyLeTuChoi}%`} />
              </div>
              {data.deniedByResult.length > 0 && (
                <div className="mt-5 border-t border-slate-100 pt-4">
                  <p className="mb-2 text-xs text-slate-500">Bị từ chối theo lý do</p>
                  <div className="flex flex-wrap gap-2">
                    {data.deniedByResult.map((r) => (
                      <Badge key={r.result} tone="amber">
                        {tenKetQuaCheckIn(r.result)}: {r.count}
                      </Badge>
                    ))}
                  </div>
                </div>
              )}
            </CardBody>
          </Card>

          <Card>
            <CardHeader title="Các lượt bị từ chối"
                        subtitle="Mới nhất trước — gồm hội viên, lý do và lễ tân xử lý" />
            <CardBody>
              {data.deniedItems.length === 0 ? (
                <EmptyState title="Không có lượt nào bị từ chối trong khoảng này" />
              ) : (
                <div className="overflow-x-auto">
                  <table className="w-full text-left text-sm">
                    <thead>
                      <tr className="border-b border-slate-200 text-xs text-slate-500">
                        <th className="py-2 pr-4 font-medium">Thời gian</th>
                        <th className="py-2 pr-4 font-medium">Hội viên</th>
                        <th className="py-2 pr-4 font-medium">Lý do bị từ chối</th>
                        <th className="py-2 font-medium">Lễ tân xử lý</th>
                      </tr>
                    </thead>
                    <tbody>
                      {data.deniedItems.map((d) => (
                        <tr key={d.id} className="border-b border-slate-100 align-top">
                          <td className="whitespace-nowrap py-2 pr-4 text-slate-600">
                            {ngay(d.checkedInAt)} {gio(d.checkedInAt)}
                          </td>
                          <td className="py-2 pr-4">
                            <p className="font-medium text-slate-900">{d.memberName}</p>
                            <p className="font-mono text-xs text-slate-400">{d.memberCode}</p>
                          </td>
                          <td className="py-2 pr-4">
                            <Badge tone="red">{tenKetQuaCheckIn(d.result)}</Badge>
                            {d.incidentNote && (
                              <p className="mt-1 text-slate-600">{d.incidentNote}</p>
                            )}
                          </td>
                          <td className="py-2">
                            {d.handledByName ? (
                              <>
                                <p className="text-slate-900">{d.handledByName}</p>
                                {d.handledByRole && d.handledByRole !== 'RECEPTIONIST' && (
                                  <p className="text-xs text-slate-400">{tenVaiTro(d.handledByRole)}</p>
                                )}
                              </>
                            ) : (
                              <span className="text-slate-400">—</span>
                            )}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
              {data.deniedItemsTruncated && (
                <p className="mt-3 text-xs text-amber-700">
                  Chỉ hiển thị 500 lượt mới nhất — thu hẹp khoảng ngày để xem đủ.
                </p>
              )}
            </CardBody>
          </Card>
        </>
      )}
    </div>
  )
}

function O({ nhan, giaTri, mau = 'text-slate-900' }: {
  nhan: string; giaTri: number | string; mau?: string
}) {
  return (
    <div>
      <p className="text-xs text-slate-500">{nhan}</p>
      <p className={`mt-1 text-2xl font-bold ${mau}`}>{giaTri}</p>
    </div>
  )
}
