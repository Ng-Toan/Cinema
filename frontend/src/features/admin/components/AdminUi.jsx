import {useState,useEffect,useMemo,useRef,useContext} from 'react';
import {Search,X,ArrowDownToLine,ArrowUpDown,SlidersHorizontal,ChevronLeft,ChevronRight,Plus,RefreshCw,Trash2} from 'lucide-react';
import {localDay} from '../services/mockAdminData.js';
import {closeDialogAlerts} from '../services/adminAlerts.js';
import {friendly,exportCSV} from '../services/adminFormatting.js';
import {PageRefreshContext} from '../services/adminRefresh.js';
export function Badge({value,children}){const tone=['ACTIVE','PUBLISHED','CONFIRMED','SUCCEEDED','VISIBLE','VALID','VERIFIED'].includes(value)?'green':['PENDING','PENDING_PAYMENT','PROCESSING','SENDING'].includes(value)?'amber':['UNKNOWN','FAILED','LOCKED','CANCELLED','VOID','BLOCKED'].includes(value)?'red':['OPEN','AVAILABLE'].includes(value)?'blue':'muted';return <span className={'badge '+tone}><i/>{children||friendly(value)}</span>;}
export function IconButton({icon:Icon,label,onClick,...props}){return <button type="button" className="icon-button" aria-label={label} title={label} onClick={onClick} {...props}><Icon size={17} strokeWidth={1.6}/></button>;}
export function Tabs({items,value,onChange}){return <div className="tabs" role="tablist">{items.map(([k,t])=><button role="tab" tabIndex={value===k?0:-1} aria-selected={value===k} onKeyDown={e=>{const i=items.findIndex(x=>x[0]===k);const next=e.key==="ArrowRight"?(i+1)%items.length:e.key==="ArrowLeft"?(i-1+items.length)%items.length:e.key==="Home"?0:e.key==="End"?items.length-1:-1;if(next>=0){e.preventDefault();onChange(items[next][0]);e.currentTarget.parentElement.children[next].focus();}}} className={value===k?'active':''} key={k} onClick={()=>onChange(k)}>{t}</button>)}</div>;}
export function Empty({onReset,text='Không có dữ liệu phù hợp'}){return <div className="empty"><Search size={28} strokeWidth={1}/><h3>{text}</h3><p>Thử thay đổi từ khóa hoặc bộ lọc.</p>{onReset&&<button className="button" onClick={onReset}>Xóa bộ lọc</button>}</div>;}
export function Sheet({ title, onClose, children, wide = false, subtitle, footer, eyebrow = 'CINEMA / BẢN THỬ' }) {
 const ref = useRef(null);
 const outsidePress = useRef(false);

 useEffect(() => {
  const node = ref.current;
  const previous = document.activeElement;
  node.showModal();
  const oldOverflow = document.body.style.overflow;
  document.body.style.overflow = 'hidden';
  return () => {
   closeDialogAlerts(node);
   node.close();
   document.body.style.overflow = oldOverflow;
   previous?.focus?.();
  };
 }, []);

 function isBackdrop(event) {
  const panel = event.currentTarget;
  if (event.target !== panel) return false;
  const bounds = panel.getBoundingClientRect();
  return event.clientX < bounds.left || event.clientX >= bounds.right ||
   event.clientY < bounds.top || event.clientY >= bounds.bottom;
 }

 function trapFocus(event) {
  if (event.key !== 'Tab') return;
  const nodes = [...ref.current.querySelectorAll('button:not(:disabled),input:not(:disabled),textarea:not(:disabled),select:not(:disabled),a[href],[tabindex="0"]')]
   .filter(node => node.getClientRects().length);
  const first = nodes[0], last = nodes.at(-1);
  const active = document.activeElement;
  if (!first || active === ref.current || active === (event.shiftKey ? first : last)) {
   event.preventDefault();
   (event.shiftKey ? last : first)?.focus();
  }
 }

 return <dialog ref={ref} className={'sheet' + (wide ? ' wide' : '') + (footer ? ' sheet-with-footer' : '')}
  onKeyDown={trapFocus}
  onCancel={event => { event.preventDefault(); onClose(); }}
  onPointerDown={event => { outsidePress.current = event.button === 0 && isBackdrop(event); }}
  onPointerCancel={() => { outsidePress.current = false; }}
  onClick={event => {
   const close = outsidePress.current && event.detail > 0 && isBackdrop(event);
   outsidePress.current = false;
   if (close) onClose();
  }}>
  <header>
   <div><span className="eyebrow">{eyebrow}</span><h2>{title}</h2>{subtitle && <p>{subtitle}</p>}</div>
   <IconButton icon={X} label="Đóng bảng chi tiết" onClick={onClose} />
  </header>
  <div className="sheet-body">{children}</div>
  {footer && <footer className="sheet-footer">{footer}</footer>}
 </dialog>;
}
export function KV({items}){return <dl className="details-grid">{items.map(([k,v])=><div key={k}><dt>{k}</dt><dd>{v??'—'}</dd></div>)}</dl>;}

export function RefreshButton(){const {refresh,refreshing}=useContext(PageRefreshContext);return <button type="button" className="icon-button page-refresh" aria-label="Tải lại dữ liệu trang" title="Tải lại dữ liệu trang" disabled={refreshing} onClick={refresh}><RefreshCw size={17} strokeWidth={1.7} className={refreshing?'is-refreshing':''}/></button>;}
export function DataTable({rows,columns,onOpen,onEdit,onDelete,deleteBlockedReason,onCreate,createLabel='Thêm mới',name='data',selectable=false,statusKey='status',filters,searchPlaceholder='Tìm kiếm...',exportLabel='Xuất danh sách demo CSV',extraFilters}){
 const [query,setQueryState]=useState(''),[status,setStatusState]=useState('ALL'),[from,setFromState]=useState(''),[to,setToState]=useState(''),[showFilter,setShowFilter]=useState(false),[sort,setSort]=useState(null),[page,setPage]=useState(1),[selected,setSelected]=useState([]);
 const reset=()=>{setPage(1);setSelected([]);};
 const setQuery=v=>{setQueryState(v);reset();},setStatus=v=>{setStatusState(v);reset();},setFrom=v=>{setFromState(v);reset();},setTo=v=>{setToState(v);reset();};
 const dateKey=['createdAt','issuedAt','startAt'].find(k=>rows.some(r=>r[k]));
 const states=filters||[...new Set(rows.map(x=>x[statusKey]).filter(Boolean))].map(v=>[v,friendly(v)]);
 const filtered=useMemo(()=>{let list=rows.filter(r=>(status==='ALL'||r[statusKey]===status)&&(!from||!dateKey||localDay(r[dateKey])>=from)&&(!to||!dateKey||localDay(r[dateKey])<=to)&&Object.values(r).some(v=>typeof v!=='object'&&String(v??'').toLocaleLowerCase('vi').includes(query.trim().toLocaleLowerCase('vi'))));if(sort)list=[...list].sort((a,b)=>{const x=a[sort.key],y=b[sort.key];return(typeof x==='number'?x-y:String(x??'').localeCompare(String(y??''),'vi'))*sort.dir;});return list;},[rows,status,statusKey,query,sort,from,to,dateKey]);
 const pages=Math.max(1,Math.ceil(filtered.length/10)),current=Math.min(page,pages),visible=filtered.slice((current-1)*10,current*10);
 const toggle=id=>setSelected(s=>s.includes(id)?s.filter(x=>x!==id):[...s,id]);
 return <section className="data-section"><div className="table-toolbar"><div className="toolbar-left">{onCreate&&<button className="button primary" onClick={onCreate}><Plus size={15}/>{createLabel}</button>}{states.length>0&&<button className={'button subtle '+(status!=='ALL'?'selected':'')} aria-expanded={showFilter} onClick={()=>setShowFilter(!showFilter)}><SlidersHorizontal size={15}/>Bộ lọc{status!=='ALL'&&<span className="count">1</span>}</button>}<button className="button subtle" onClick={()=>setSort(s=>({key:columns[0][0],dir:s?.dir===1?-1:1}))}><ArrowUpDown size={15}/>Sắp xếp</button></div><div className="toolbar-right"><label className="search"><Search size={15}/><input aria-label="Tìm trong danh sách" placeholder={searchPlaceholder} value={query} onChange={e=>setQuery(e.target.value)}/>{query&&<IconButton icon={X} label="Xóa từ khóa" onClick={()=>setQuery('')}/>}</label><IconButton icon={ArrowDownToLine} label={exportLabel} onClick={()=>exportCSV(name,columns,selected.length?filtered.filter(r=>selected.includes(r.id)):filtered)}/></div></div>{showFilter&&<div className="filter-panel"><label>Trạng thái<select aria-label="Trạng thái" value={status} onChange={e=>setStatus(e.target.value)}><option value="ALL">Tất cả trạng thái</option>{states.map(([v,t])=><option key={v} value={v}>{t}</option>)}</select></label><>{dateKey&&<><label>Từ ngày<input type="date" value={from} max={to||undefined} onChange={e=>setFrom(e.target.value)}/></label><label>Đến ngày<input type="date" value={to} min={from||undefined} onChange={e=>setTo(e.target.value)}/></label></>}<button className="button subtle" onClick={()=>{setStatus('ALL');setQuery('');setFrom('');setTo('');}}>Đặt lại</button></>{extraFilters}</div>}{selected.length>0&&<div className="selection-bar">Đã chọn {selected.length} bản ghi <button onClick={()=>setSelected([])}>Bỏ chọn</button></div>}<div className="table-scroll"><table><thead><tr>{selectable&&<th className="check-cell"><input type="checkbox" aria-label="Chọn toàn bộ trang" checked={visible.length>0&&visible.every(r=>selected.includes(r.id))} onChange={e=>setSelected(e.target.checked?[...new Set([...selected,...visible.map(r=>r.id)])]:selected.filter(id=>!visible.some(r=>r.id===id)))}/></th>}{columns.map(([k,t])=><th key={k}><button className="column-sort" onClick={()=>setSort(s=>({key:k,dir:s?.key===k&&s.dir===1?-1:1}))}>{t}{sort?.key===k&&<ArrowUpDown size={11}/>}</button></th>)}{(onOpen||onEdit||onDelete)&&<th><span className="sr-only">Thao tác</span></th>}</tr></thead><tbody>{visible.map(r=><tr key={r.id} className={selected.includes(r.id)?'is-selected':''}>{selectable&&<td className="check-cell"><input type="checkbox" aria-label={'Chọn bản ghi '+r.id} checked={selected.includes(r.id)} onChange={()=>toggle(r.id)}/></td>}{columns.map(([k,,render])=><td key={k}>{render?render(r):String(r[k]??'—')}</td>)}{(onOpen||onEdit||onDelete)&&<td className="row-actions">{onOpen&&<IconButton icon={Search} label={'Xem chi tiết '+r.id} onClick={()=>onOpen(r)}/ >}{onEdit&&<IconButton icon={SlidersHorizontal} label={'Chỉnh sửa '+r.id} onClick={()=>onEdit(r)}/>}{onDelete&&<IconButton icon={Trash2} label={'Xóa '+r.id} disabled={!!deleteBlockedReason?.(r)} title={deleteBlockedReason?.(r)||undefined} onClick={()=>onDelete(r)}/>}</td>}</tr>)}</tbody></table></div>{!filtered.length&&<Empty onReset={()=>{setQuery('');setStatus('ALL');setFrom('');setTo('');}}/>}<div className="table-footer"><span>{filtered.length?`${(current-1)*10+1}–${Math.min(current*10,filtered.length)} trong ${filtered.length} bản ghi`:'0 bản ghi'}</span><nav aria-label="Phân trang"><IconButton icon={ChevronLeft} label="Trang trước" disabled={current===1} onClick={()=>setPage(current-1)}/>{Array.from({length:Math.min(5,pages)},(_,i)=>{const n=Math.max(1,Math.min(current-2,pages-4))+i;return <button key={n} aria-current={current===n?'page':undefined} onClick={()=>setPage(n)}>{n}</button>;})}<IconButton icon={ChevronRight} label="Trang sau" disabled={current===pages} onClick={()=>setPage(current+1)}/></nav></div></section>;
}

