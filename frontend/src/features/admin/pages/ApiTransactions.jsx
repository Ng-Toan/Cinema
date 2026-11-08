import { useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowRight, RefreshCw } from 'lucide-react';
import { apiClient } from '../../../shared/api/client';
import { authenticatedPost } from '../../auth/realSession';
import { Badge, DataTable, IconButton, KV, Sheet, Tabs } from '../components/AdminUi.jsx';
import { transactionCode, friendly } from '../services/adminFormatting.js';
import { dateVN, money, timeVN } from '../services/mockAdminData.js';

const pages = {
  bookings: ['Đơn đặt vé', 'Tra cứu đơn, chi tiết vé và lịch sử thanh toán.', ['CONFIRMED','PENDING_PAYMENT','CANCELLED','EXPIRED']],
  tickets: ['Vé đã phát hành', 'Tra cứu vé được phát hành từ đơn đã xác nhận.', ['VALID','VOID']],
  payments: ['Thanh toán', 'Giao dịch VNPAY và các trường hợp cần đối soát.', ['SUCCEEDED','UNKNOWN','FAILED','PENDING']],
};
const endpoint = '/api/admin/transactions/';
const validId = value => /^[1-9]\d{0,18}$/.test(value ?? '') ? value : '';
const date = value => value ? dateVN(value) + ' · ' + timeVN(value) : '—';
const customer = ['customer', 'Khách hàng'];
const status = ['status', 'Trạng thái', row => <Badge value={row.status} />];
const columns = {
  bookings: [['displayCode','Mã đơn'], customer, ['movie','Phim & suất', row => <div><strong>{row.movie}</strong><small>{date(row.startAt)} · {row.room}</small></div>],
    ['amount','Tổng tiền', row => money(row.amount)], ['createdAt','Ngày đặt', row => dateVN(row.createdAt)], status],
  tickets: [['displayCode','Mã vé'], customer, ['movie','Phim'], ['seat','Ghế'], ['createdAt','Phát hành', row => dateVN(row.createdAt)], status],
  payments: [['displayCode','Mã giao dịch'], customer, ['bookingDisplayCode','Đơn liên quan', row => <code>{row.bookingDisplayCode}</code>],
    ['amount','Số tiền', row => money(row.amount)], ['createdAt','Ngày tạo', row => dateVN(row.createdAt)], status],
};

function related(entity,id,text) {
  return <Link className="text-link" to={'/admin/' + entity + '?id=' + id}>{text} <ArrowRight size={13} /></Link>;
}

export default function ApiTransactions({ entity }) {
  const [params,setParams] = useSearchParams();
  const [title,caption,statuses] = pages[entity];
  const booking = validId(params.get('booking'));
  const account = validId(params.get('account'));
  const selected = validId(params.get('id'));
  const before = validId(params.get('before'));
  const list = useQuery({
    queryKey: ['admin-transactions',entity,booking,account,before], gcTime: 0, refetchInterval: 10000,
    queryFn: async ({ signal }) => (await apiClient.get(endpoint + entity, {
      signal, params: { booking: booking || undefined, account: account || undefined, before: before || undefined },
    })).data,
  });
  const rows = (list.data?.rows ?? []).map(row => ({ ...row, displayCode: transactionCode(entity,row.id), bookingDisplayCode: transactionCode('bookings',row.bookingId) }));
  function setParam(key,value) {
    setParams(previous => {
      const next = new URLSearchParams(previous);
      if (value) next.set(key,value);
      else next.delete(key);
      return next;
    });
  }

  return <>
    <div className="page-title"><div><h1>{title}</h1><p>{caption}</p></div>
      <div className="page-title-tools"><span className="page-count">Dữ liệu API</span>
        <IconButton icon={RefreshCw} label="Tải lại dữ liệu trang" disabled={list.isFetching} onClick={() => void list.refetch()} />
      </div>
    </div>
    <div className="summary-strip">{statuses.slice(0,3).map(value => <div key={value}>
      <span>{friendly(value)}</span><strong>{list.isSuccess ? rows.filter(row => row.status === value).length : '—'}</strong>
    </div>)}</div>
    {(booking || account) && <div className="selection-bar"><span>{booking ? 'Đơn ' + transactionCode('bookings',booking) : 'Tài khoản #' + account}</span>
      <Link to={'/admin/' + entity}>Xóa bộ lọc</Link></div>}
    {list.isPending && <p role="status">Đang tải dữ liệu…</p>}
    {list.isError && <p role="alert">Không tải được dữ liệu. <button className="button" onClick={() => void list.refetch()}>Thử lại</button></p>}
    {list.isSuccess && <DataTable key={before} rows={rows} columns={columns[entity]} name={entity} selectable
      filters={statuses.map(value => [value,friendly(value)])} exportLabel="Xuất danh sách CSV"
      searchPlaceholder="Tìm mã, khách hàng, phim..." onOpen={row => setParam('id',row.id)} />}
    {(before || list.data?.next) && <div className="page-title-tools">
      {before && <button className="button" onClick={() => setParam('before','')}>Về nhóm mới nhất</button>}
      {list.data?.next && <button className="button" onClick={() => setParam('before',list.data.next)}>Xem bản ghi cũ hơn</button>}
    </div>}
    {selected && <TransactionDetails key={entity + selected} entity={entity} id={selected} onClose={() => setParam('id','')} />}
  </>;
}

function TransactionDetails({ entity,id,onClose }) {
  const [tab,setTab] = useState('summary');
  const [busy,setBusy] = useState(false);
  const [error,setError] = useState('');
  const client = useQueryClient();
  const detail = useQuery({
    queryKey: ['admin-transaction',entity,id], gcTime: 0, retry: false, refetchInterval: 5000,
    queryFn: async ({ signal }) => (await apiClient.get(endpoint + entity + '/' + id,{ signal })).data,
  });
  const data = detail.data;
  const row = data?.selected;
  const order = data?.booking;

  async function reconcile() {
    setBusy(true);
    setError('');
    try {
      await authenticatedPost(endpoint + 'payments/' + id + '/reconcile',{});
    } catch (failure) {
      setError(failure?.response?.data?.message || 'Chưa xác định được kết quả. Đang tải lại trạng thái.');
    } finally {
      await Promise.all([
        client.invalidateQueries({ queryKey: ['admin-transactions'] }),
        client.invalidateQueries({ queryKey: ['admin-transaction'] }),
        client.invalidateQueries({ queryKey: ['admin-refunds'] }),
      ]);
      setBusy(false);
    }
  }

  return <Sheet title={pages[entity][0] + ' ' + transactionCode(entity,id)} onClose={() => { if (!busy) onClose(); }}
    wide eyebrow="CINEMA / GIAO DỊCH">
    {detail.isPending && <p role="status">Đang tải chi tiết…</p>}
    {detail.isError && <p role="alert">{detail.error?.response?.data?.message || 'Không tải được chi tiết.'}</p>}
    {data && <>
      <div className="detail-status"><Badge value={row.status} /></div>
      {data.automaticProcessingEnabled === false && <p className="inline-note" role="status">
        Xử lý VNPAY tự động đang tạm dừng theo cấu hình. PAY/IPN và thao tác thủ công vẫn hoạt động; trạng thái chưa xác nhận được giữ nguyên.
      </p>}
      <Tabs items={[[ 'summary','Chi tiết đơn' ],[ 'tickets','Vé' ],[ 'payments','Thanh toán' ],[ 'refunds','Hoàn tiền' ]]} value={tab} onChange={setTab} />
      {tab === 'summary' && <>
        <KV items={[
          ['Khách hàng',related('accounts',order.accountId,order.customer)], ['Tài khoản',friendly(order.accountStatus)],
          ['Phim',order.movie], ['Suất chiếu',date(order.startAt)], ['Phòng',order.room],
          ['Ngày đặt',date(order.createdAt)], ['UUID đơn',order.bookingCode], ['Trạng thái đơn',friendly(order.status)],
          ['Đơn liên quan',entity === 'bookings' ? transactionCode('bookings',order.id) : related('bookings',order.id,'Xem đơn ' + transactionCode('bookings',order.id))],
        ]} />
        {entity === 'tickets' && <KV items={[[ 'Mã QR vé',row.code ],[ 'Ghế',row.seat ],[ 'Phát hành',date(row.createdAt) ],[ 'Vô hiệu lúc',date(row.voidedAt) ]]} />}
        {entity === 'payments' && <>
          <KV items={[[ 'Mã tham chiếu merchant',row.code ],[ 'Nhà cung cấp',row.provider ],[ 'Mã VNPAY',row.providerReference ],
            [ 'Số tiền',money(row.amount) ],[ 'Kiểm tra gần nhất',date(row.lastCheckedAt) ],[ 'Xác nhận lúc',date(row.succeededAt) ]]} />
          {row.provider === 'VNPAY' && ['PENDING','UNKNOWN'].includes(row.status) &&
            <button className="button primary" disabled={busy} onClick={() => void reconcile()}>Đối soát thanh toán</button>}
        </>}
        <h3>Vé & sản phẩm tại lúc đặt</h3>
        <div className="order-lines">{data.lines.map((line,index) => <div key={index}>
          <span><strong>{line.name}</strong><small>{line.type} · Số lượng {line.quantity}</small></span><strong>{money(line.amount)}</strong>
        </div>)}<footer><span>Tổng đơn</span><strong>{money(order.amount)}</strong></footer></div>
      </>}
      {tab !== 'summary' && <div className="history-list">
        {data[tab].length === 0 && <div className="quiet-empty">Đơn chưa có bản ghi trong mục này.</div>}
        {data[tab].map(item => <article key={item.id}>
          <header><strong>{tab === 'tickets' ? 'Ghế ' + item.seat : money(item.amount)}</strong><Badge value={item.status} /></header>
          <p>{tab === 'refunds' ? friendly(item.reason) : date(item.createdAt)}</p>
          {entity === tab && item.id === id ? <code>{transactionCode(tab,item.id)}</code> : related(tab,item.id,'Xem chi tiết ' + transactionCode(tab,item.id))}
        </article>)}
      </div>}
    </>}
    {busy && <p role="status">Đang đối soát…</p>}
    {error && <p role="alert">{error}</p>}
  </Sheet>;
}
