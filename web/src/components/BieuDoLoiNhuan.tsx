import { Bar, BarChart, CartesianGrid, Cell, ReferenceLine, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import type { AdminMonthlyProfit } from '@/api/types-cde'
import { tien } from '@/lib/format'

const XANH = '#047857' // emerald-700 — lãi
const DO = '#b91c1c' // red-700 — lỗ

/** Rút gọn số tiền trên trục: 12.500.000 → "12,5 tr", 1.200.000.000 → "1,2 tỷ". */
function rutGon(v: number): string {
  const a = Math.abs(v)
  const dau = v < 0 ? '-' : ''
  const so = (x: number) => x.toLocaleString('vi-VN', { maximumFractionDigits: 1 })
  if (a >= 1e9) return `${dau}${so(a / 1e9)} tỷ`
  if (a >= 1e6) return `${dau}${so(a / 1e6)} tr`
  if (a >= 1e3) return `${dau}${so(a / 1e3)} k`
  return `${v}`
}

/**
 * Biểu đồ cột lợi nhuận (doanh thu trừ chi phí) 12 tháng. Cột xanh = lãi, đỏ = lỗ, đường 0 làm
 * mốc. Tháng chưa tới có giá trị null nên không có cột.
 */
export function BieuDoLoiNhuan({ duLieu }: { duLieu: AdminMonthlyProfit[] }) {
  const data = duLieu.map((m) => ({ ...m, nhan: `T${m.month}` }))
  return (
    <ResponsiveContainer width="100%" height={280}>
      <BarChart data={data} margin={{ top: 8, right: 12, bottom: 4, left: 4 }}>
        <CartesianGrid vertical={false} stroke="#e2e8f0" />
        <XAxis dataKey="nhan" axisLine={false} tickLine={false} tick={{ fontSize: 12, fill: '#52514e' }} />
        <YAxis
          width={64} axisLine={false} tickLine={false}
          tick={{ fontSize: 12, fill: '#52514e' }} tickFormatter={rutGon}
        />
        <ReferenceLine y={0} stroke="#94a3b8" />
        <Tooltip
          cursor={{ fill: '#f1f5f9' }}
          contentStyle={{ borderRadius: 8, borderColor: '#e2e8f0', fontSize: 13 }}
          labelFormatter={(_, p) => (p?.[0] ? `Tháng ${p[0].payload.month}` : '')}
          formatter={(_v, _n, item) => {
            const m = item.payload as AdminMonthlyProfit
            return [
              `${tien(m.profit ?? 0)}  (thu ${tien(m.revenue ?? 0)} − chi ${tien(m.totalCost ?? 0)})`,
              'Lợi nhuận',
            ]
          }}
        />
        <Bar dataKey="profit" radius={[3, 3, 0, 0]} maxBarSize={32} isAnimationActive={false}>
          {data.map((m) => (
            <Cell key={m.month} fill={(m.profit ?? 0) < 0 ? DO : XANH} />
          ))}
        </Bar>
      </BarChart>
    </ResponsiveContainer>
  )
}
