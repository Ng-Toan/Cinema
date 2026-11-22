import { useEffect, useRef, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import axios from 'axios'
import { apiClient } from '../../../shared/api/client'
import { confirmAction } from '../../../shared/ui/alerts'
import { authenticatedPost } from '../../auth/realSession'
import { Badge, DataTable, RefreshButton, KV, Sheet } from '../components/AdminUi.jsx'
import { transactionCode, friendly } from '../services/adminFormatting.js'
import { dateVN, money, timeVN } from '../services/mockAdminData.js'

const statuses = ['SUCCEEDED', 'PENDING', 'UNKNOWN', 'PROCESSING', 'FAILED']
const allowVnpayActions = import.meta.env.VITE_CINEMA_VNPAY_REFUND_ACTIONS_ENABLED === 'true'
function checkReason(code) {
  const reasons = {
    UNVERIFIED_RESPONSE: 'VNPAY chưa trả phản hồi có chữ ký hợp lệ để xác nhận hoàn tiền.',
    ORIGINAL_PAYMENT_ONLY: 'VNPAY chỉ trả trạng thái thanh toán gốc, chưa xác nhận khoản hoàn.',
    RESPONSE_MISMATCH: 'Phản hồi VNPAY chưa khớp thông tin khoản hoàn.',
    RESPONSE_INCOMPLETE: 'Phản hồi VNPAY chưa đủ thông tin để xác nhận khoản hoàn.',
    RESPONSE_UNREADABLE: 'Không đọc được định dạng phản hồi từ VNPAY.',
    PAY_REQUEST_UNVERIFIED: 'Cần xác minh giao dịch gốc trước khi gửi yêu cầu hoàn.',
    PAY_MERCHANT_MISMATCH: 'Merchant đang cấu hình khác merchant đã dùng trong PAY. Cần kiểm tra cấu hình trước khi xử lý.',
    PROVIDER_UNREACHABLE: 'Không kết nối được VNPAY hoặc đã quá thời gian chờ.',
    REFUND_STATUS_05: 'VNPAY đang xử lý yêu cầu hoàn.',
    REFUND_STATUS_06: 'VNPAY đã chuyển yêu cầu hoàn sang ngân hàng.',
  }
  if (reasons[code]) return reasons[code]
  if (/^UNVERIFIED_PROVIDER_CODE_[0-9]{2}$/.test(code ?? ''))
    return 'VNPAY trả mã lỗi ' + code.slice(-2) + ', phản hồi chưa có chữ ký hợp lệ. Khoản hoàn chưa được xác nhận.'
  if (code?.startsWith('PROVIDER_HTTP_')) return 'VNPAY trả lỗi kết nối HTTP ' + code.slice(14) + '.'
  return code ? 'Kết quả xử lý · ' + code : 'Chưa có thông tin phản hồi từ lần kiểm tra.'
}
const columns = [
  ['displayCode', 'Mã hoàn tiền'],
  ['customer', 'Khách hàng'],
  ['bookingDisplayCode', 'Đơn liên quan', row => <code>{row.bookingDisplayCode}</code>],
  ['amount', 'Số tiền', row => money(row.amount)],
  ['reason', 'Lý do', row => friendly(row.reason)],
  ['createdAt', 'Ngày tạo', row => dateVN(row.createdAt)],
  ['status', 'Trạng thái', row => <Badge value={row.status} />],
]

export default function ApiRefunds() {
  const [booking, setBooking] = useState('')
  const [filter, setFilter] = useState('')
  const [params, setParams] = useSearchParams()
  const client = useQueryClient()
  const selected = /^[1-9]\d{0,18}$/.test(params.get('id') ?? '') ? params.get('id') : ''
  const account = /^[1-9]\d{0,18}$/.test(params.get('account') ?? '') ? params.get('account') : ''
  const before = /^[1-9]\d{0,18}$/.test(params.get('before') ?? '') ? params.get('before') : ''
  function setParam(key, value) {
    setParams(previous => {
      const next = new URLSearchParams(previous)
      if (value) next.set(key, value)
      else next.delete(key)
      return next
    })
  }
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [tick, setTick] = useState(() => Date.now())
  const submitting = useRef(false)
  useEffect(() => {
    if (!allowVnpayActions || !selected) return
    const timer = setInterval(() => setTick(Date.now()), 1000)
    return () => clearInterval(timer)
  }, [selected])
  const list = useQuery({
    queryKey: ['admin-refunds', filter, account, before], gcTime: 0, refetchInterval: 10000, placeholderData: previous => previous,
    queryFn: async ({ signal }) => (await apiClient.get('/api/admin/refunds', {
      signal, params: { booking: filter || undefined, account: account || undefined, before: before || undefined },
    })).data,
  })
  const detail = useQuery({
    queryKey: ['admin-refund', selected], enabled: !!selected, gcTime: 0, refetchInterval: 5000,
    queryFn: async ({ signal }) => (await apiClient.get('/api/admin/refunds/' + selected, { signal })).data,
  })

  async function act(action) {
    const manual = action === 'confirm'
    if (submitting.current || (manual ? !manualConfirmationEnabled : !showVnpayActions)) return
    submitting.current = true
    setBusy(true)
    setError('')
    setNotice('')
    try {
      const result = await authenticatedPost('/api/admin/refunds/' + selected + '/' + action, {})
      client.setQueryData(['admin-refund', selected], result)
      setNotice(manual ? 'Đã ghi nhận hoàn tiền thành công.'
        : action === 'reconcile' ? 'Đã truy vấn VNPAY. Trạng thái và thông tin kiểm tra được cập nhật bên dưới.'
          : 'Đã xử lý yêu cầu thử hoàn lại.')
    } catch (failure) {
      const status = failure.response?.status
      const fallback = status === 403 ? 'Phiên hoặc mã bảo vệ yêu cầu không còn hợp lệ. Vui lòng tải lại trang.'
        : status === 409 && !manual ? 'Khoản hoàn đang được kiểm tra hoặc vừa được kiểm tra. Đã yêu cầu tải lại thời điểm đối soát.'
        : 'Không nhận được kết quả từ máy chủ. Vui lòng kiểm tra kết nối và tải lại trạng thái.'
      setError(axios.isAxiosError(failure) ? failure.response?.data?.message || fallback : failure.message || 'Không xử lý được khoản hoàn.')
    } finally {
      await Promise.all([detail.refetch(), list.refetch(),
        client.invalidateQueries({ queryKey: ['admin-transactions'] }),
        client.invalidateQueries({ queryKey: ['admin-transaction'] }),
        client.invalidateQueries({ queryKey: ['admin-overview'] }),
        client.invalidateQueries({ queryKey: ['admin-reports'] }),
        client.invalidateQueries({ queryKey: ['report-entries'] })])
      setBusy(false)
      submitting.current = false
    }
  }

  const refund = detail.data?.refund
  const manualConfirmationEnabled = detail.data?.manualConfirmationEnabled === true
  const showVnpayActions = allowVnpayActions && !manualConfirmationEnabled
  async function confirmRefund() {
    if (await confirmAction('Xác nhận hoàn tiền',
      'Ghi nhận đã hoàn ' + money(refund.amount) + ' cho đơn ' + transactionCode('bookings', refund.booking) + '?',
      'Xác nhận đã hoàn')) {
      await act('confirm')
    }
  }
  const serverNow = detail.data?.serverNow
    ? Date.parse(detail.data.serverNow) + Math.max(0, tick - detail.dataUpdatedAt)
    : tick
  const waitSeconds = refund?.reconcileAvailableAt
    ? Math.max(0, Math.ceil((Date.parse(refund.reconcileAvailableAt) - serverNow) / 1000)) : 0
  const showCheckDetails = !manualConfirmationEnabled && refund && ['PROCESSING', 'UNKNOWN'].includes(refund.status)
    && (showVnpayActions || refund.lastCheckedAt || detail.data.automaticProcessingEnabled !== false)
  const rows = (list.data ?? []).map(row => ({ ...row, displayCode: transactionCode('refunds',row.id), bookingDisplayCode: transactionCode('bookings',row.booking) }))
  const close = () => { if (!busy) setParam('id', '') }

  return <>
    <div className="page-title">
      <div><h1>Hoàn tiền</h1><p>Tiến trình hoàn tiền, độc lập với trạng thái hủy đơn.</p></div>
      <div className="page-title-tools">
        <RefreshButton busy={list.isFetching || busy} onRefresh={() => void list.refetch()} />
      </div>
    </div>
    <div className="summary-strip">
      {statuses.slice(0, 3).map(status => <div key={status}><span>{friendly(status)}</span>
        <strong>{list.isSuccess && !list.isPlaceholderData ? rows.filter(row => row.status === status).length.toLocaleString('vi-VN') : '—'}</strong>
      </div>)}
    </div>
    {account && <div className="selection-bar"><span>Tài khoản #{account}</span><Link to="/admin/refunds">Xóa bộ lọc</Link></div>}
    {(list.isPending || list.isPlaceholderData) && <p role="status">Đang tải yêu cầu hoàn…</p>}
    {list.isError && <p role="alert">Không tải được danh sách hoàn tiền.</p>}
    {list.data && <DataTable rows={list.isPlaceholderData ? [] : rows} columns={columns} name="refunds" selectable
      filters={statuses.map(status => [status, friendly(status)])} searchPlaceholder="Tìm mã, khách hàng..."
      exportLabel="Xuất danh sách hoàn tiền CSV" onOpen={row => { setParam('id', row.id); setError(''); setNotice('') }}
      extraFilters={<form className="page-title-tools" onSubmit={event => { event.preventDefault(); setFilter(booking.trim().toUpperCase().replace(/^DON-0*/, '')); setParam('before', '') }}>
      <label>Mã đơn <input value={booking} disabled={busy} placeholder="DON-001" pattern="(?:[Dd][Oo][Nn]-0*)?[1-9][0-9]{0,18}"
        onChange={event => setBooking(event.target.value)} /></label>
      <button className="button subtle" type="submit" disabled={busy}>Tra cứu</button>
      {filter && <button className="button subtle" type="button" disabled={busy}
        onClick={() => { setBooking(''); setFilter(''); setParam('before', '') }}>Xóa mã đơn</button>}
      </form>} />}
    {(before || rows.length === 100) && <div className="page-title-tools">
      {before && <button className="button" onClick={() => setParam('before', '')}>Về nhóm mới nhất</button>}
      {rows.length === 100 && !list.isPlaceholderData && <button className="button" onClick={() => setParam('before', rows.at(-1).id)}>Xem bản ghi cũ hơn</button>}
    </div>}
    {selected && <Sheet title={refund ? 'Hoàn tiền ' + transactionCode('refunds',refund.id) : 'Chi tiết hoàn tiền'}
      eyebrow="CINEMA / HOÀN TIỀN" onClose={close}>
      {detail.isPending && <p role="status">Đang tải chi tiết…</p>}
      {detail.isError && <p role="alert">Không tải được chi tiết hoàn tiền. <button className="button"
        onClick={() => void detail.refetch()}>Thử lại</button></p>}
      {refund && <>
        <h3>Yêu cầu hoàn tiền</h3>
        <KV items={[
          ['Trạng thái', <Badge key="refund-status" value={refund.status} />], ['Khách hàng', refund.accountId ? <Link key="account" className="text-link" to={'/admin/accounts?id=' + refund.accountId}>{refund.customer}</Link> : refund.customer],
          ['Số tiền', money(refund.amount)], ['Lý do', friendly(refund.reason)], ['UUID hoàn tiền', refund.reference],
          ['Ngày hoàn', refund.succeededAt ? dateVN(refund.succeededAt) + ' · ' + timeVN(refund.succeededAt) : 'Chưa hoàn tất'],
          ['Đơn liên quan', <Link key="booking" className="text-link" to={'/admin/bookings?id=' + refund.booking}>{transactionCode('bookings',refund.booking)} · {friendly(refund.bookingStatus)}</Link>],
          ['Thanh toán', <Link key="payment" className="text-link" to={'/admin/payments?id=' + refund.payment}>{transactionCode('payments',refund.payment)} · {friendly(refund.paymentStatus)}</Link>],
          ['Mã giao dịch', refund.paymentReference],
        ]} />
        {!manualConfirmationEnabled && detail.data?.automaticProcessingEnabled === false && <p className="inline-note" role="status">
          Đang tạm dừng xử lý tự động qua VNPAY.
        </p>}
        {showCheckDetails && <div className="inline-note" role="status">
          {showVnpayActions && (waitSeconds > 0 ? 'Có thể đối soát lại sau ' + waitSeconds + ' giây.' : 'Có thể bấm Đối soát để kiểm tra lại với VNPAY.')}
          {refund.lastCheckedAt && <span> Kiểm tra gần nhất · {dateVN(refund.lastCheckedAt)} {timeVN(refund.lastCheckedAt)}.</span>}
          {detail.data?.automaticProcessingEnabled !== false && refund.nextCheckAt && <span> Lịch tự động tiếp theo · {dateVN(refund.nextCheckAt)} {timeVN(refund.nextCheckAt)}.</span>}
          {detail.data?.automaticProcessingEnabled !== false && !refund.nextCheckAt && <span> Không có lịch tự động tiếp theo.</span>}
        </div>}
        {!manualConfirmationEnabled && <>
          <h3>Lịch sử xử lý</h3>
          {detail.data?.attempts.length === 0 && <p>Chưa có lần xử lý.</p>}
          {detail.data?.attempts.map(attempt => <div className="attempt-card" key={attempt.number}>
            <Badge value={attempt.result} /><span>Lần {attempt.number} · {dateVN(attempt.requestedAt)} · {timeVN(attempt.requestedAt)}</span>
            <span>{checkReason(attempt.response)}</span><code>{attempt.providerReference}</code>
          </div>)}
        </>}
        <h3>Vé của đơn</h3>
        {detail.data?.tickets.length === 0 && <p>Đơn chưa có vé.</p>}
        {detail.data?.tickets.map(ticket => <div className="attempt-card" key={ticket.code}>
          <Badge value={ticket.status} /><span>{ticket.seat}</span><code>{ticket.code}</code>
        </div>)}
      </>}
      {busy && <p role="status">Đang xử lý…</p>}
      {error && <p role="alert">{error}</p>}
      {notice && <p role="status">{notice}</p>}
      {refund && <div className="form-actions">
        {manualConfirmationEnabled && refund.status !== 'SUCCEEDED' && <button className="button primary" type="button"
          disabled={busy} onClick={() => void confirmRefund()}>Xác nhận hoàn tiền</button>}
        {showVnpayActions && ['PROCESSING', 'UNKNOWN'].includes(refund.status) && <button className="button primary" type="button"
          disabled={busy || waitSeconds > 0} onClick={() => void act('reconcile')}>{busy ? 'Đang đối soát…' : 'Đối soát'}</button>}
        {showVnpayActions && refund.canRetry && <button className="button primary" type="button"
          disabled={busy} onClick={() => void act('retry')}>Thử hoàn lại</button>}
        <button className="button" type="button" disabled={busy} onClick={close}>Đóng</button>
      </div>}
    </Sheet>}
  </>
}
