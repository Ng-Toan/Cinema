import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { CupSoda, Popcorn } from 'lucide-react'
import { apiClient } from '../../../shared/api/client'
import { authenticatedPost } from '../../auth/realSession'
import { RefreshButton, Sheet } from '../components/AdminUi.jsx'
import { adminMoviesApi } from '../services/adminMoviesApi'
import { MovieImage } from './ApiMovies.jsx'

const categories = { POPCORN: 'Bắp', DRINK: 'Nước', COMBO: 'Combo' }
const blank = { name: '', category: 'POPCORN', description: '', imageKey: '', price: '', available: true }
const currency = new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND' })
const image = key => /^[a-f0-9-]{36}$/.test(key || '') ? '/api/admin/movie-assets/' + key : null

export default function ApiFoods() {
  const menu = useQuery({ queryKey: ['admin-foods'], queryFn: async () => (await apiClient.get('/api/admin/foods')).data })
  const [draft, setDraft] = useState(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const field = (name, value) => setDraft(current => ({ ...current, [name]: value }))

  function edit(product) {
    setError('')
    setDraft({ ...blank, ...product })
  }

  async function perform(action) {
    setBusy(true)
    setError('')
    try {
      await action()
    } catch (failure) {
      setError(failure?.response?.data?.message || 'Không thể hoàn tất. Vui lòng thử lại.')
    } finally {
      setBusy(false)
    }
  }

  function save(event) {
    event.preventDefault()
    void perform(async () => {
      const path = '/api/admin/foods' + (draft.id ? '/' + draft.id : '')
      await authenticatedPost(path, { ...draft, price: Number(draft.price) }, draft.id ? 'PATCH' : 'POST')
      setDraft(null)
      await menu.refetch()
    })
  }

  return <>
    <header className="page-title"><div><h1>Bắp &amp; nước</h1><p>Quản lý menu và trạng thái bán.</p></div>
      <div className="page-title-tools"><button className="button primary" onClick={() => edit(blank)}>Thêm món</button>
        <RefreshButton busy={menu.isFetching} onRefresh={() => void menu.refetch()} />
      </div>
    </header>
    {menu.isPending && <p role="status">Đang tải menu…</p>}
    {menu.isError && <p role="alert">Không tải được menu. <button onClick={() => void menu.refetch()}>Thử lại</button></p>}
    {menu.data && <div className="table-scroll"><table>
      <thead><tr><th>Món</th><th>Nhóm</th><th>Giá</th><th>Trạng thái</th><th>Thao tác</th></tr></thead>
      <tbody>{menu.data.map(product => <tr key={product.id}>
        <td><div className="product-cell">
          <span aria-hidden="true" style={{ display: 'grid', placeItems: 'center', flex: '0 0 46px', height: 46, borderRadius: 6, background: 'var(--card)' }}>
            <MovieImage url={image(product.imageKey)} fallback={product.category === 'DRINK' ? <CupSoda size={20} /> : <Popcorn size={20} />} />
          </span>
          <div><strong>{product.name}</strong>{product.description && <small>{product.description}</small>}</div>
        </div></td>
        <td>{categories[product.category] || 'Chưa phân nhóm'}</td><td>{currency.format(product.price)}</td>
        <td>{product.available ? 'Đang bán' : 'Ngừng bán'}</td>
        <td><button className="button" onClick={() => edit(product)} aria-label={'Sửa ' + product.name}>Sửa</button></td>
      </tr>)}</tbody>
    </table></div>}
    {draft && <Sheet title={draft.id ? 'Sửa món' : 'Thêm món'} eyebrow="CINEMA / BẮP & NƯỚC" onClose={() => { if (!busy) setDraft(null) }}>
      <form onSubmit={save}>
        <fieldset className="edit-form" style={{ border: 0, padding: 0, margin: 0, minInlineSize: 0 }} disabled={busy}>
          <label>Tên món<input required maxLength={150} value={draft.name} onChange={e => field('name', e.target.value)} /></label>
          <label>Nhóm<select required value={draft.category || ''} onChange={e => field('category', e.target.value)}>
            <option value="" disabled>Chọn nhóm</option>
            {Object.entries(categories).map(([key, label]) => <option key={key} value={key}>{label}</option>)}
          </select></label>
          <label>Mô tả / thành phần<textarea required={draft.category === 'COMBO'} maxLength={1000} value={draft.description || ''} onChange={e => field('description', e.target.value)} /></label>
          <label>Giá (VND)<input required type="number" min="1" max="999999999999" step="1" value={draft.price} onChange={e => field('price', e.target.value)} /></label>
          <label>Ảnh món<input type="file" accept="image/jpeg,image/png,image/webp" onChange={e => {
            const file = e.target.files?.[0]
            if (file) void perform(async () => field('imageKey', (await adminMoviesApi.upload(file)).key))
          }} /></label>
          <div><MovieImage url={image(draft.imageKey)} width={120} />
            {draft.imageKey && <button type="button" className="button" onClick={() => field('imageKey', '')}>Bỏ ảnh</button>}
          </div>
          <label>Trạng thái bán<select value={String(draft.available)} onChange={e => field('available', e.target.value === 'true')}>
            <option value="true">Đang bán</option><option value="false">Ngừng bán</option>
          </select></label>
        </fieldset>
        {error && <p role="alert">{error}</p>}
        <div className="form-actions"><button className="button primary" disabled={busy}>Lưu món</button></div>
      </form>
    </Sheet>}
  </>
}
