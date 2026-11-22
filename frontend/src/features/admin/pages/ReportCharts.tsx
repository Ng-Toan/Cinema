import { useState, type CSSProperties } from 'react'
import {
  ArcElement, BarElement, CategoryScale, Chart as ChartJS, LinearScale, LineElement,
  PointElement, Tooltip, type ChartOptions,
} from 'chart.js'
import { Bar, Doughnut, Line } from 'react-chartjs-2'
import { count, money, type Cash, type Row } from './reporting'

ChartJS.register(ArcElement, BarElement, CategoryScale, LinearScale, LineElement, PointElement, Tooltip)

type Format = (value: number) => string
type Theme = 'light' | 'dark'
type Series = { key: string; label: string; color: string }
type Slice = { label: string; value: number; color: string }

const blue = '#a4c5dc'
const mint = '#a1e0cb'
const lavender = '#9da7f3'
const sky = '#a8ddf5'
const rose = '#d88da2'
const palette = [lavender, mint, sky, blue, '#b9eabd', '#c5b4eb']
const compact = new Intl.NumberFormat('vi-VN', { notation: 'compact', maximumFractionDigits: 1 })
const percent = (value: number) => count(value) + '%'
const font = { family: 'Inter, system-ui, sans-serif', size: 12 }

const income: Series[] = [
  { key: 'ticketSales', label: 'Vé', color: lavender },
  { key: 'foodSales', label: 'Bắp & nước', color: mint },
  { key: 'otherReceipts', label: 'Khoản thu khác', color: sky },
]
const refunds: Series[] = [
  { key: 'orderRefunds', label: 'Hoàn đơn', color: lavender },
  { key: 'otherRefunds', label: 'Hoàn khoản thu muộn/dư', color: rose },
]

function value(row: Row, key: string) {
  const number = Number(row[key] ?? 0)
  return Number.isFinite(number) ? number : 0
}

function periodLabel(period: string) {
  const [year, month, day] = period.split('-')
  return day ? day + '/' + month : month + '/' + year
}

function chartTheme(theme: Theme) {
  return theme === 'dark'
    ? { ink: '#ededed', muted: '#babcc1', grid: '#3b3b3e', card: '#282828' }
    : { ink: '#1c1c1c', muted: '#64666b', grid: '#e3e7ea', card: '#f4f6f8' }
}

function cartesianOptions(theme: Theme, format: Format, labelAt: (index: number) => string) {
  const { muted, grid } = chartTheme(theme)
  return {
    responsive: true,
    maintainAspectRatio: false,
    animation: false as const,
    font,
    interaction: { mode: 'index' as const, intersect: false },
    scales: {
      x: { grid: { display: false }, border: { color: grid }, ticks: { color: muted, font, padding: 9, maxRotation: 0, maxTicksLimit: 8 } },
      y: { beginAtZero: true, grid: { color: grid, drawTicks: false }, border: { display: false }, ticks: { color: muted, font, padding: 9, maxTicksLimit: 5, callback: (n: number | string) => compact.format(Number(n)) } },
    },
    plugins: {
      tooltip: {
        backgroundColor: '#28282c',
        titleFont: font,
        bodyFont: font,
        padding: 11,
        callbacks: {
          title: (items: { dataIndex: number }[]) => items.length ? labelAt(items[0].dataIndex) : '',
          label: ({ dataset, parsed }: { dataset: { label?: string }; parsed: { y: number | null } }) =>
            (dataset.label ? dataset.label + ': ' : '') + format(parsed.y ?? 0),
        },
      },
    },
  }
}

function Legend({ entries }: { entries: { label: string; color: string }[] }) {
  return <ul className="report-chart-legend" aria-label="Chú giải">{entries.map(entry =>
    <li key={entry.label}><span className="report-chart-dot" style={{ backgroundColor: entry.color }} />{entry.label}</li>,
  )}</ul>
}

export function CashTrend({ cash, theme }: { cash: Cash; theme: Theme }) {
  const [net, setNet] = useState(false)
  const { ink, card, grid } = chartTheme(theme)
  const series = net ? [{ key: 'net', label: 'Thu ròng', color: ink }] : [
    { key: 'collected', label: 'Tổng thu', color: ink },
    { key: 'refunded', label: 'Hoàn thành công', color: blue },
  ]
  const periods = cash.rows.map(row => String(row.period))
  const base = cartesianOptions(theme, money, index => periods[index])
  const options: ChartOptions<'line'> = {
    ...base,
    scales: { ...base.scales, x: { ...base.scales.x, grid: { color: grid, drawTicks: false } } },
    plugins: { tooltip: { ...base.plugins.tooltip, usePointStyle: true } },
  }

  return <>
    <div className="report-chart-toolbar">
      <div className="report-chart-switch" role="group" aria-label="Chỉ số dòng tiền">
        <button type="button" aria-pressed={!net} onClick={() => setNet(false)}>Thu & hoàn</button>
        <button type="button" aria-pressed={net} onClick={() => setNet(true)}>Thu ròng</button>
      </div>
      <Legend entries={series} />
    </div>
    {periods.length ? <div className="report-plot report-plot-trend">
      <Line role="img" aria-label={(net ? 'Thu ròng theo kỳ' : 'Tổng thu và hoàn thành công theo kỳ') + ', đơn vị đồng'}
        options={options} data={{
          labels: periods.map(periodLabel),
          datasets: series.map(entry => ({
            label: entry.label, data: cash.rows.map(row => value(row, entry.key)),
            borderColor: entry.color, backgroundColor: entry.color, borderWidth: 3,
            tension: 0,
            pointStyle: 'circle',
            pointRadius: ({ chart }) => Math.min(6, Math.max(1, chart.width / (4 * periods.length))),
            pointBackgroundColor: entry.color + '66', pointBorderColor: entry.color,
            pointBorderWidth: ({ chart }) => chart.width < periods.length * 8 ? 0.5 : 1.5,
            pointHoverRadius: 8, pointHoverBackgroundColor: entry.color,
            pointHoverBorderWidth: 2, pointHoverBorderColor: card,
          })),
        }} />
    </div> : <p className="report-chart-empty">Chưa có kỳ để hiển thị.</p>}
  </>
}

function Columns({ rows, labels, series, theme, format, ariaLabel, stacked = false, showAllLabels = false }: {
  rows: Row[]; labels: string[]; series: Series[]; theme: Theme; format: Format; ariaLabel: string
  stacked?: boolean; showAllLabels?: boolean
}) {
  if (!rows.length) return <p className="report-chart-empty">Chưa có dữ liệu để vẽ biểu đồ.</p>
  const base = cartesianOptions(theme, format, index => labels[index])
  const options: ChartOptions<'bar'> = {
    ...base,
    scales: {
      x: { ...base.scales.x, stacked, ticks: {
        ...base.scales.x.ticks,
        autoSkip: !showAllLabels,
        callback(index) {
          const label = labels[Number(index)]
          if (!showAllLabels) return label
          const limit = Math.min(18, Math.max(5, Math.floor((this.width / labels.length - 8) / 6.5)))
          return label.length > limit ? label.slice(0, limit - 1) + '…' : label
        },
      } },
      y: { ...base.scales.y, stacked },
    },
  }
  return <>
    {series.length > 1 && <Legend entries={series} />}
    <div className="report-plot">
      <Bar role="img" aria-label={ariaLabel} options={options} data={{
        labels,
        datasets: series.map(entry => ({
          label: entry.label, data: rows.map(row => value(row, entry.key)),
          backgroundColor: series.length === 1 ? palette : entry.color,
          borderRadius: 5, maxBarThickness: 24,
        })),
      }} />
    </div>
  </>
}

function Ring({ slices, theme, format, ariaLabel, empty }: {
  slices: Slice[]; theme: Theme; format: Format; ariaLabel: string; empty: string
}) {
  const total = slices.reduce((sum, slice) => sum + slice.value, 0)
  const visible = slices.filter(slice => slice.value > 0)
  if (!total || !visible.length) return <p className="report-chart-empty">{empty}</p>
  const options: ChartOptions<'doughnut'> = {
    responsive: true, maintainAspectRatio: false, animation: false, cutout: '66%',
    plugins: { tooltip: {
      backgroundColor: '#28282c', bodyFont: font, padding: 10,
      callbacks: { label: ({ label, parsed }) => label + ': ' + format(parsed) },
    } },
  }
  return <div className="report-ring">
    <div className="report-plot report-plot-ring">
      <Doughnut role="img" aria-label={ariaLabel} options={options} data={{
        labels: visible.map(slice => slice.label),
        datasets: [{
          data: visible.map(slice => slice.value), backgroundColor: visible.map(slice => slice.color),
          borderColor: chartTheme(theme).card, borderWidth: 3, borderRadius: 16, spacing: 2,
        }],
      }} />
    </div>
    <ul className="report-ring-legend" aria-label="Tỷ trọng và giá trị">{slices.map(slice =>
      <li key={slice.label}>
        <span className="report-chart-dot" style={{ backgroundColor: slice.color }} />
        <span>{slice.label}<small>{format(slice.value)}</small></span>
        <strong>{percent(Math.round(slice.value / total * 1000) / 10)}</strong>
      </li>,
    )}</ul>
  </div>
}

export function CashSources({ cash, theme }: { cash: Cash; theme: Theme }) {
  return <Columns rows={cash.rows} labels={cash.rows.map(row => periodLabel(String(row.period)))}
    series={income} theme={theme} format={money} ariaLabel="Các nguồn thu theo kỳ, đơn vị đồng" stacked />
}

export function CashShare({ cash, theme, kind = 'income' }: { cash: Cash; theme: Theme; kind?: 'income' | 'refunds' }) {
  const isIncome = kind === 'income'
  return <Ring slices={(isIncome ? income : refunds).map(entry => ({
    ...entry, value: value(cash.totals, entry.key),
  }))} theme={theme} format={money}
    ariaLabel={isIncome ? 'Tỷ trọng các nguồn thu' : 'Tỷ trọng các khoản hoàn'}
    empty={isIncome ? 'Chưa ghi nhận khoản thu trong kỳ.' : 'Chưa ghi nhận khoản hoàn thành công trong kỳ.'} />
}

export function CapacityShare({ summary, theme }: { summary: Row; theme: Theme }) {
  const sold = value(summary, 'knownSold')
  const capacity = value(summary, 'knownCapacity')
  if (capacity > 0 && sold > capacity) return <p className="report-chart-empty">
    {count(sold)} chỗ bán hợp lệ / {count(capacity)} sức chứa ghi nhận.
  </p>
  return <Ring slices={[
    { label: 'Chỗ bán hợp lệ', value: sold, color: lavender },
    { label: 'Chỗ còn lại theo sức chứa ghi nhận', value: capacity - sold, color: mint },
  ]} theme={theme} format={count} ariaLabel="Tỷ trọng chỗ bán hợp lệ trên các suất có sức chứa ghi nhận"
    empty="Chưa có sức chứa ghi nhận để tính tỷ lệ." />
}

export function RankedBars({ rows, valueKey, nameKey = 'name', format, scale = 1 }: {
  rows: Row[]; valueKey: string; nameKey?: string; format: Format; scale?: number
}) {
  const ranked = rows.filter(row => row[valueKey] != null)
    .sort((a, b) => value(b, valueKey) - value(a, valueKey)).slice(0, 6)
  if (!ranked.length) return <p className="report-chart-empty">Chưa có giá trị để xếp hạng trên trang này.</p>
  const max = Math.max(scale, value(ranked[0], valueKey))
  return <ul className="report-ranked-bars">{ranked.map((row, index) => {
    const label = String(row[nameKey])
    const amount = value(row, valueKey)
    return <li key={row.id ?? index} style={{ '--report-rank-color': palette[index] } as CSSProperties}>
      <div><span>{label}</span><strong>{format(amount)}</strong></div>
      <meter aria-hidden="true" value={amount} max={max} />
    </li>
  })}</ul>
}

export function SalesColumns({ rows, theme, kind }: { rows: Row[]; theme: Theme; kind: 'movies' | 'foods' }) {
  const movie = kind === 'movies'
  const visible = rows.slice(0, 6)
  return <Columns rows={visible} labels={visible.map(row => String(row.name))}
    series={movie ? [{ key: 'tickets', label: 'Vé thương mại', color: lavender }] : [
      { key: 'quantity', label: 'Số lượng bán', color: lavender },
      { key: 'cancelledQuantity', label: 'Thuộc đơn hiện hủy', color: rose },
    ]} theme={theme} format={count} showAllLabels
    ariaLabel={movie ? 'Vé thương mại đã phát hành theo phim' : 'Số lượng món bán và số lượng thuộc đơn hiện hủy'} />
}
