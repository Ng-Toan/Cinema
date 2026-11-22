import { useContext } from 'react'
import { RefreshCw } from 'lucide-react'
import { PageRefreshContext } from '../services/adminRefresh'

export function RefreshButton({ onRefresh, busy }: { onRefresh?: () => void; busy?: boolean } = {}) {
  const { refresh, refreshing } = useContext(PageRefreshContext)
  const pending = busy ?? refreshing
  return <button type="button" className="icon-button page-refresh" aria-label="Tải lại dữ liệu trang"
    title="Tải lại dữ liệu trang" disabled={pending} onClick={onRefresh ?? refresh}>
    <RefreshCw size={17} strokeWidth={1.7} className={pending ? 'is-refreshing' : undefined} />
  </button>
}
