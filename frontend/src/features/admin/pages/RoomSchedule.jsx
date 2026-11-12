import { useEffect, useId, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Link, useSearchParams } from 'react-router-dom';
import { apiClient } from '../../../shared/api/client';
import { authenticatedPost } from '../../auth/realSession';
import { calendarDay, vietnamToday } from '../../movies/cinemaSchedule';
import { RefreshButton, Sheet } from '../components/AdminUi.jsx';
import { confirmAction } from '../services/adminAlerts';
import './showtime-editor.css';

const path = '/api/admin/showtimes';
const states = { DRAFT: 'Lên lịch', OPEN: 'Đã mở', CLOSED: 'Đã đóng', CANCELLED: 'Đã hủy' };
const hour = 3600000;
const local = value => new Date((typeof value === 'number' ? value : Date.parse(value)) + 7 * hour).toISOString().slice(0, 16);

export default function RoomSchedule() {
  const [params, setParams] = useSearchParams();
  const [date, setDate] = useState(() => /^\d{4}-\d{2}-\d{2}$/.test(params.get('date') || '') ? params.get('date') : vietnamToday());
  const [room, setRoom] = useState(() => params.get('room') || '');
  const [movie, setMovie] = useState(() => params.get('movie') || '');
  const [status, setStatus] = useState('');
  const [view, setView] = useState('timeline');
  const [editor, setEditing] = useState(null);
  const [now, setNow] = useState(Date.now);
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(timer);
  }, []);
  const options = useQuery({
    queryKey: ['schedule-options'],
    queryFn: async ({ signal }) => (await apiClient.get(path + '/options', { signal })).data,
  });
  const list = useQuery({
    queryKey: ['admin-showtimes', date, room, movie, status],
    queryFn: async ({ signal }) => (await apiClient.get(path, { signal, params: {
      date, roomId: room || undefined, movieId: movie || undefined, status: status || undefined,
    } })).data,
    refetchInterval: 5000,
  });
  const selected = params.get('id');
  const linkedRow = selected && list.data?.find(r => r.id === selected);
  const editing = editor ?? (linkedRow ? { row: linkedRow, mode: 'view' } : null);
  const closeEditor = () => { setEditing(null); if (selected) setParams(p => { const n = new URLSearchParams(p); n.delete('id'); return n; }); };
  const rooms = options.data?.rooms || [];
  const activeRooms = rooms.filter(item => item.active);
  const rows = list.data || [];
  const editorRow = editing?.mode === 'view'
    ? rows.find(row => row.id === editing.row.id) ?? { ...editing.row, canEdit: false, canOpen: false }
    : editing?.row;
  const movieOptions = new Map((options.data?.movies || []).map(item => [item.id, item.title]));
  for (const row of rows) movieOptions.set(row.movieId, row.title);
  const visible = rows.filter(row => row.status !== 'CANCELLED');
  const midnight = Date.parse(date + 'T00:00:00+07:00');
  const from = Math.min(8, ...visible.map(row => Math.floor((Date.parse(row.startAt) - midnight) / hour)));
  const until = Math.max(24, ...visible.map(row => Math.min(48, Math.ceil((Date.parse(row.occupiedUntil) - midnight) / hour))));
  const hours = until - from;
  const offset = value => (Date.parse(value) - midnight - from * hour) / (hours * hour) * 100;
  const open = row => setEditing({ row, mode: 'view' });
  return <>
    <div className="page-title"><div><h1>Lịch chiếu</h1><p>Sắp xếp suất chiếu theo phòng và giờ Việt Nam.</p></div>
      <div className="page-title-tools">
        <button className="button primary" disabled={!options.isSuccess} onClick={() => setEditing({ mode: 'create' })}>Tạo suất chiếu</button>
        <RefreshButton busy={list.isFetching || options.isFetching} onRefresh={() => { void options.refetch(); void list.refetch(); }} />
      </div>
    </div>
    <div className="schedule-controls">
      <div className="date-picker">
        <button className="button subtle" aria-label="Ngày trước" onClick={() => setDate(calendarDay(date, -1))}>‹</button>
        <input aria-label="Ngày chiếu" type="date" value={date} onChange={event => event.target.value && setDate(event.target.value)} />
        <button className="button subtle" aria-label="Ngày sau" onClick={() => setDate(calendarDay(date, 1))}>›</button>
        <button className="button subtle" onClick={() => setDate(vietnamToday())}>Hôm nay</button>
      </div>
      <div className="toolbar-right">
        <select aria-label="Lọc phim" value={movie} onChange={event => setMovie(event.target.value)}>
          <option value="">Tất cả phim</option>
          {movie && !movieOptions.has(movie) && <option value={movie}>Phim #{movie}</option>}
          {[...movieOptions].map(([id, title]) => <option key={id} value={id}>{title}</option>)}
        </select>
        <select aria-label="Lọc phòng chiếu" value={room} onChange={event => setRoom(event.target.value)}>
          <option value="">Tất cả phòng</option>{rooms.map(item => <option key={item.id} value={item.id}>{item.name}</option>)}
        </select>
        <select aria-label="Lọc trạng thái" value={status} onChange={event => {
          setStatus(event.target.value);
          if (event.target.value === 'CANCELLED') setView('list');
        }}>
          <option value="">Tất cả trạng thái</option>
          {Object.entries(states).map(([key, label]) => <option key={key} value={key}>{label}</option>)}
        </select>
        <div className="segmented">{[['timeline', 'Dòng thời gian'], ['list', 'Danh sách']].map(([key, title]) =>
          <button key={key} className={view === key ? 'active' : ''} aria-pressed={view === key} onClick={() => setView(key)}>{title}</button>)}</div>
      </div>
    </div>
    {options.isError && <p role="alert">Không tải được danh sách phòng.</p>}
    {list.isError && <p role="alert">Không tải được lịch chiếu.</p>}
    {list.isPending && <p role="status">Đang tải lịch chiếu…</p>}
    {view === 'timeline' && <section className="timeline-card" aria-label="Dòng thời gian">
      <div className="timeline-scroll"><div className="timeline-grid" style={{ minWidth: 125 + hours * 50 }}>
        <div className="timeline-heading"><span>PHÒNG CHIẾU</span><div style={{ gridTemplateColumns: `repeat(${hours},1fr)` }}>
          {Array.from({ length: hours }, (_, i) => <span key={i}>{String((from + i) % 24).padStart(2, '0')}:00</span>)}
        </div></div>
        {rooms.filter(item => !room || item.id === room).map(item => {
          const shows = visible.filter(row => row.roomId === item.id);
          return <div className="timeline-row" key={item.id}><div className="timeline-room"><strong>{item.name}</strong><small>{item.active ? 'Hoạt động' : 'Đã đóng'}</small></div>
            <div className="timeline-track">
              {Array.from({ length: hours }, (_, i) => <span key={i} className="hour-line" style={{ left: i / hours * 100 + '%' }} />)}
              {shows.map((row, i) => {
                const left = offset(row.startAt), end = Math.min(100, offset(row.endAt));
                return <button key={row.id} className={'show-block shade-' + i % 3} onClick={() => open(row)}
                  style={{ left: left + '%', width: end - left + '%' }}>
                  <strong>{row.title}</strong><span>{local(row.startAt).slice(11)} – {local(row.endAt).slice(11)}</span><small>{states[row.status]}</small>
                  <i className="cleanup" style={{ width: 100 * (Math.min(100, offset(row.occupiedUntil)) - end) / (end - left) + '%' }} />
                </button>;
              })}
              {list.isSuccess && !shows.length && <span className="timeline-empty">Chưa có suất chiếu</span>}
            </div></div>;
        })}
      </div></div>
      <footer><span>Suất chiếu</span><span>30 phút dọn phòng</span><span>Nhấn vào suất để xem chi tiết</span></footer>
    </section>}
    {view === 'list' && <div className="data-section"><div className="table-scroll"><table><thead><tr><th>Phim</th><th>Phòng</th><th>Bắt đầu</th><th>Trạng thái</th><th>Chi tiết</th></tr></thead>
      <tbody>{rows.map(row => <tr key={row.id}><td>{row.title}</td><td>{row.roomName}</td><td>{local(row.startAt).replace('T', ' ')}</td><td>{states[row.status]}</td>
        <td><button className="button" onClick={() => open(row)}>Xem suất</button></td></tr>)}</tbody></table></div></div>}
    {view === 'list' && list.isSuccess && !rows.length && <p role="status">Chưa có suất chiếu phù hợp.</p>}
    {editing && <Editor key={editing.mode} {...editing}
      row={editorRow}
      date={date} now={now} rooms={activeRooms} movies={options.data?.movies || []}
      onMode={mode => setEditing({ row: editorRow, mode })}
      onClose={closeEditor} onSaved={() => { setEditing(null); void list.refetch(); }} />}
  </>;
}

function Editor({ row, mode, date, now, rooms, movies, onMode, onClose, onSaved }) {
  const formId = useId();
  const [movieId, setMovie] = useState(row?.movieId || '');
  const [roomId, setRoom] = useState(row?.roomId || '');
  const [start, setStart] = useState(row ? local(row.startAt) : date + 'T18:00');
  const [reason, setReason] = useState('');
  const [pending, setPending] = useState(false);
  const [error, setError] = useState('');
  const form = mode === 'create' || mode === 'edit';
  const future = row && Date.parse(row.startAt) > now;
  const title = { view: row?.title, create: 'Tạo suất chiếu', edit: 'Sửa suất chiếu', open: 'Mở suất', cancel: 'Hủy suất' }[mode];
  const duration = row && row.movieId === movieId ? Date.parse(row.endAt) - Date.parse(row.startAt) : movies.find(movie => movie.id === movieId)?.durationMinutes * 60000;
  const end = Date.parse(start + '+07:00') + duration;

  async function submit(event) {
    event.preventDefault();
    if (pending) return;
    setPending(true);
    setError('');
    try {
      if (mode === 'edit' && row.status === 'OPEN' && !await confirmAction('Lưu thay đổi suất đã mở?', 'Lịch công khai sẽ được cập nhật.', 'Lưu thay đổi')) return;
      if (form) {
        await authenticatedPost(path + (row ? '/' + row.id : ''), { movieId, roomId, start, version: row?.version }, row ? 'PATCH' : 'POST');
      } else {
        await authenticatedPost(path + '/' + row.id + '/' + mode, { version: row.version, reason });
      }
      onSaved();
    } catch (error) {
      setError(error?.response?.data?.message || 'Không thể xác nhận kết quả. Vui lòng tải lại lịch.');
    } finally { setPending(false); }
  }

  return <Sheet title={title} eyebrow="CINEMA / LỊCH CHIẾU" onClose={() => { if (!pending) onClose(); }}
    footer={mode !== 'view' && <>
      <button type="button" className="button" disabled={pending} onClick={onClose}>Đóng</button>
      <button type="submit" form={formId} className="button primary" disabled={pending || (form && !rooms.length)}>{title}</button>
    </>}>
    {row && <p>{row.title} · {row.roomName} · {local(row.startAt).replace('T', ' ')} · {states[row.status]}</p>}
    {mode === 'view' ? <div className="form-actions">
      {row.reason && <p>{row.reason}</p>}
      {future && row.canEdit && <button className="button" onClick={() => onMode('edit')}>Sửa</button>}
      {future && row.canOpen && <button className="button" onClick={() => onMode('open')}>Mở suất</button>}
      {future && row.canEdit && <button className="button" onClick={() => onMode('cancel')}>Hủy suất</button>}
    </div> : <form id={formId} className="showtime-editor" onSubmit={submit}><fieldset disabled={pending}>
      {form && <>
        <label>Phim<select aria-label="Phim" required value={movieId} onChange={event => setMovie(event.target.value)}><option value="">Chọn phim</option>
          {movies.map(movie => <option key={movie.id} value={movie.id}>{movie.title}</option>)}</select></label>
        <label>Phòng<select aria-label="Phòng" required value={roomId} onChange={event => setRoom(event.target.value)}><option value="">Chọn phòng hoạt động</option>
          {rooms.map(room => <option key={room.id} value={room.id}>{room.name}</option>)}</select></label>
        {!rooms.length && <p>Chưa có phòng hoạt động. <Link to="/admin/rooms">Đến Quản lý phòng</Link></p>}
        <label>Bắt đầu (giờ Việt Nam)<input type="datetime-local" required value={start} onChange={event => setStart(event.target.value)} /></label>
        {Number.isFinite(end) && <p>Kết thúc dự kiến {local(end).replace('T', ' ')} · Phòng trống {local(end + 30 * 60000).replace('T', ' ')}</p>}
      </>}
      {mode === 'cancel' && <label>Lý do hủy<textarea required maxLength={1000} value={reason} onChange={event => setReason(event.target.value)} /></label>}
      {error && <p role="alert">{error}</p>}
    </fieldset></form>}
  </Sheet>;
}
