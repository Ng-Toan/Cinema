import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Armchair } from 'lucide-react';
import { apiClient } from '../../../shared/api/client';
import { authenticatedPost } from '../../auth/realSession';
import { Tabs } from '../components/AdminUi.jsx';
import { confirmAction } from '../services/adminAlerts';
import './api-room-seat-map.css';

const path = '/api/admin/rooms';
const tabs = [['rooms', 'Phòng chiếu'], ['seats', 'Sơ đồ ghế']];
const kinds = ['Thường', 'VIP', 'Đôi'];
const label = type => type === 'Đôi' ? 'Couple' : type;
const capacity = seat => seat.secondId ? 2 : 1;

export default function ApiRooms() {
  const [tab, setTab] = useState('rooms');
  const [selected, setSelected] = useState('');
  const [seatId, setSeatId] = useState('');
  const [pending, setPending] = useState(false);
  const [error, setError] = useState('');
  const query = useQuery({
    queryKey: ['admin-rooms'],
    queryFn: async ({ signal }) => (await apiClient.get(path, { signal })).data,
  });
  const layouts = query.data || [];
  const layout = layouts.find(item => item.room.id === selected) || layouts[0];
  const seat = layout?.seats.find(item => item.id === seatId);

  async function change(url, active, action) {
    if (pending) return;
    setPending(true);
    setError('');
    try {
      if (!await confirmAction(action, '', 'Xác nhận')) return;
      await authenticatedPost(url, { expected: active, active: !active }, 'PATCH');
      await query.refetch();
    } catch (error) {
      setError(error?.response?.data?.message || 'Không thể xác nhận kết quả. Vui lòng tải lại.');
    } finally {
      setPending(false);
    }
  }

  function choose(id) {
    setSelected(id);
    setSeatId('');
    setTab('seats');
  }

  return <>
    <div className="page-title"><div><h1>Phòng & sơ đồ ghế</h1><p>Một rạp, nhiều phòng. Quản lý trạng thái phòng và ghế.</p></div>
      <button className="button" onClick={() => void query.refetch()}>Tải lại</button>
    </div>
    <Tabs items={tabs} value={tab} onChange={setTab} />
    {query.isPending && <p role="status">Đang tải danh sách phòng…</p>}
    {query.isError && <p role="alert">Không tải được danh sách phòng.</p>}
    {error && <p role="alert">{error}</p>}
    {tab === 'rooms' && <div className="room-cards">{layouts.map(({ room, seats }) => {
      const total = seats.reduce((sum, seat) => sum + capacity(seat), 0);
      const available = seats.filter(seat => seat.active).reduce((sum, seat) => sum + capacity(seat), 0);
      const shade = total === 200 ? 0 : total === 144 ? 2 : 1;
      const action = room.active ? 'Đóng phòng' : 'Mở phòng';
      return <article className="room-card" key={room.id}>
        <div className={'room-symbol shade-' + shade}><Armchair size={30} /></div>
        <header><h2>{room.name}</h2><span>{room.active ? 'Hoạt động' : 'Đã đóng'}</span></header>
        <p><strong>{available}</strong> / {total} chỗ sử dụng được</p>
        <div className="room-types">{kinds.map(type => <span key={type}>{label(type)}
          <strong>{seats.filter(seat => seat.type === type).length}{type === 'Đôi' ? ' đôi' : ' ghế'}</strong>
        </span>)}</div>
        <footer><button className="button" onClick={() => choose(room.id)}>Xem sơ đồ</button>
          <button className="button" disabled={pending} onClick={() => void change(path + '/' + room.id, room.active, action + ' ' + room.name)}>{action}</button>
        </footer>
      </article>;
    })}</div>}
    {tab === 'seats' && layout && <>
      <div className="schedule-controls"><select aria-label="Chọn phòng sơ đồ" value={layout.room.id} onChange={event => choose(event.target.value)}>
        {layouts.map(({ room }) => <option key={room.id} value={room.id}>{room.name}</option>)}
      </select></div>
      <div className="seat-layout"><section className="seat-map-card">
        <div className="screen-label">MÀN HÌNH</div>
        <div className="seat-map api-room-seat-map">
          {[...new Set(layout.seats.map(item => item.row))].map(row => {
            const positions = layout.seats.filter(item => item.row === row);
            const size = Math.max(...positions.map(item => item.number + (item.secondId ? 1 : 0)));
            const groups = size === 20 ? [4, 12, 4] : size === 16 ? [3, 10, 3] : [6, 6];
            const aisles = groups.slice(0, -1).map((_, index) => groups.slice(0, index + 1).reduce((sum, count) => sum + count, 0));
            const columns = groups.map(count => `repeat(${count}, minmax(0, 1fr))`).join(' var(--room-aisle) ');
            return <div className="seat-row" key={row} style={{ gridTemplateColumns: `var(--room-row-label) ${columns} var(--room-row-label)` }}><span>{row}</span>{positions.map(item =>
              <button key={item.id} type="button" aria-pressed={item.id === seatId}
                className={'seat type-' + (kinds.indexOf(item.type) + 1) + (item.active ? '' : ' inactive') + (item.id === seatId ? ' selected' : '')}
                style={{ gridColumn: `${item.number + 1 + aisles.filter(end => item.number > end).length} / span ${capacity(item)}` }}
                onClick={() => setSeatId(item.id)}>{item.code}{item.secondCode && '–' + item.secondCode}</button>
            )}<span>{row}</span></div>;
          })}
        </div>
        <div className="seat-legend">{kinds.map((type, index) => <span key={type}><i style={{ background: ['#dfeaf0', '#d5eddf', '#e0def7'][index] }} />{label(type)}</span>)}<span><i className="inactive" />Khóa bảo trì</span></div>
      </section><aside className="seat-info"><h2>{seat ? seat.code + (seat.secondCode ? '–' + seat.secondCode : '') : layout.room.name}</h2>
        {seat ? <><p>{label(seat.type)} · {capacity(seat)} chỗ</p>
          <button className="button primary" disabled={pending} onClick={() => void change(path + '/' + layout.room.id + '/seats/' + seat.id, seat.active,
            seat.active ? 'Khóa bảo trì' : 'Mở khóa bảo trì')}>{seat.active ? 'Khóa bảo trì' : 'Mở khóa bảo trì'}</button>
        </> : <p>Chọn một ô trên sơ đồ.</p>}
      </aside></div>
    </>}
  </>;
}
