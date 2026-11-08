import {useEffect,useRef,useState} from 'react';
import {Link,useSearchParams} from 'react-router-dom';
import {useQuery,useQueryClient} from '@tanstack/react-query';
import {Search,ChevronLeft,ChevronRight,RefreshCw,LockKeyhole,LockKeyholeOpen,ArrowUpDown} from 'lucide-react';
import {Avatar} from '../../../shared/ui/Avatar';
import {useAuth,getAuthEpoch,realAuth} from '../../auth/realSession';
import {adminAccountsApi} from '../services/adminAccountsApi';
import {Badge,Sheet,KV,IconButton,Empty} from '../components/AdminUi.jsx';
import {friendly} from '../services/adminFormatting.js';

const date=value=>value?new Intl.DateTimeFormat('vi-VN',{timeZone:'Asia/Ho_Chi_Minh',dateStyle:'short',timeStyle:'short'}).format(new Date(value)):'—';
const message=error=>error?.response?.data?.message||'Không thể tải dữ liệu. Vui lòng thử lại.';
const columns=[['fullName','Khách hàng'],['phone','Điện thoại'],['role','Vai trò'],['status','Trạng thái'],['createdAt','Ngày tạo']];
export default function ApiAccounts(){
 const auth=useAuth(),[params,setParams]=useSearchParams();
 const linked=/^[1-9]\d{0,18}$/.test(params.get('id')??'')?params.get('id'):null;
 const [text,setText]=useState(''),[query,setQuery]=useState({keyword:'',role:'',status:'',page:0,size:20,sort:'createdAt,desc'}),[selected,setSelected]=useState(null),[notice,setNotice]=useState('');
 const cache=useQueryClient(),identity=[auth.user?.accountId,getAuthEpoch()];
 const enabled=realAuth&&auth.status==='authenticated'&&auth.user?.role==='ADMIN';
 useEffect(()=>{const timer=setTimeout(()=>setQuery(q=>q.keyword===text.trim()?q:{...q,keyword:text.trim(),page:0}),300);return()=>clearTimeout(timer);},[text]);
 const list=useQuery({queryKey:['admin-accounts',...identity,query],queryFn:({signal})=>adminAccountsApi.list(query,signal),enabled,retry:false,refetchInterval:10000});
 const data=list.data;
 if(data&&query.page>0&&query.page*query.size>=data.total)setQuery(q=>({...q,page:Math.max(0,Math.ceil(data.total/q.size)-1)}));
 const refresh=()=>cache.invalidateQueries({queryKey:['admin-accounts']});
 const filter=(key,value)=>setQuery(q=>({...q,[key]:value,page:0}));
 const sort=key=>filter('sort',key+','+(query.sort===key+',asc'?'desc':'asc'));
 return <><div className="page-title"><div><h1>Tài khoản</h1><p>Quản lý thông tin và trạng thái tài khoản khách hàng.</p></div><div className="page-title-tools"><span className="page-count">{data?data.total+' tài khoản':'Tài khoản · API'}</span><IconButton icon={RefreshCw} label="Tải lại dữ liệu trang" disabled={list.isFetching} onClick={refresh}/></div></div>
 {!enabled?<p role="alert">Danh sách API cần phiên đăng nhập Admin thật. Không có dữ liệu demo thay thế.</p>:<>
 <div className="data-section api-accounts"><div className="table-toolbar"><div className="toolbar-left"><label>Vai trò<select aria-label="Vai trò" value={query.role} onChange={e=>filter('role',e.target.value)}><option value="">Tất cả</option><option value="CUSTOMER">Khách hàng</option><option value="ADMIN">Quản trị viên</option></select></label><label>Trạng thái<select aria-label="Trạng thái" value={query.status} onChange={e=>filter('status',e.target.value)}><option value="">Tất cả</option>{['ACTIVE','LOCKED','PENDING_VERIFICATION'].map(v=><option key={v} value={v}>{friendly(v)}</option>)}</select></label></div><label className="search"><Search size={15}/><input aria-label="Tìm trong danh sách" placeholder="Họ tên, email hoặc điện thoại..." maxLength={100} value={text} onChange={e=>{setText(e.target.value);setNotice('');}}/></label></div>
 <p className="section-footnote">Tìm chuỗi nguyên văn; % và _ được xem là ký tự. Chưa hỗ trợ xuất danh sách.</p>
 {notice&&<p role="status">{notice}</p>}{list.isPending&&<p role="status">Đang tải tài khoản...</p>}{list.isError?<div role="alert"><p>{message(list.error)}</p><button className="button" onClick={()=>list.refetch()}>Thử lại</button></div>:data&&<>
 <div className="table-scroll" aria-busy={list.isFetching}><table><thead><tr>{columns.map(([key,label])=><th key={key} aria-sort={query.sort.startsWith(key+',')?(query.sort.endsWith('asc')?'ascending':'descending'):'none'}><button className="column-sort" onClick={()=>sort(key)}>{label}<ArrowUpDown size={12}/></button></th>)}<th>Thao tác</th></tr></thead><tbody>{data.items.map(a=><tr key={a.accountId}><td><div className="person-cell"><Avatar className="avatar" url={a.avatarUrl}/><div><strong>{a.fullName}</strong><small>{a.email}</small></div></div></td><td>{a.phone||'—'}</td><td>{friendly(a.role)}</td><td><Badge value={a.status}/></td><td>{date(a.createdAt)}</td><td className="row-actions"><IconButton icon={Search} label={'Xem chi tiết '+a.fullName} onClick={()=>setSelected(a.accountId)}/>{a.role==='CUSTOMER'&&['ACTIVE','LOCKED'].includes(a.status)&&<IconButton icon={a.status==='ACTIVE'?LockKeyhole:LockKeyholeOpen} label={(a.status==='ACTIVE'?'Khóa ':'Mở khóa ')+a.fullName} onClick={()=>setSelected(a.accountId)}/>}</td></tr>)}</tbody></table></div>
 {!data.items.length&&<Empty/>}<div className="table-footer"><span>{data.total} tài khoản · Trang {query.page+1}</span><label>Số dòng<select aria-label="Số dòng" value={query.size} onChange={e=>filter('size',Number(e.target.value))}>{[20,50,100].map(n=><option key={n}>{n}</option>)}</select></label><nav aria-label="Phân trang"><IconButton icon={ChevronLeft} label="Trang trước" disabled={query.page===0} onClick={()=>setQuery(q=>({...q,page:q.page-1}))}/><IconButton icon={ChevronRight} label="Trang sau" disabled={(query.page+1)*query.size>=data.total} onClick={()=>setQuery(q=>({...q,page:q.page+1}))}/></nav></div></> }</div>
 {(selected||linked)&&<AccountDetail key={(selected||linked)+identity.join(':')} id={selected||linked} identity={identity} onClose={()=>{setSelected(null);if(linked)setParams({}, {replace:true});}} onChanged={text=>{setNotice(text);void refresh();}}/>}</> }</>;
}
function AccountDetail({id,identity,onClose,onChanged}){
 const cache=useQueryClient(),[confirm,setConfirm]=useState(false),[reason,setReason]=useState(''),[pending,setPending]=useState(false),[error,setError]=useState('');
 const submitting=useRef(false),alive=useRef(true);
 useEffect(()=>{alive.current=true;return()=>{alive.current=false;};},[]);
 const key=['admin-account',...identity,id];
 const detail=useQuery({queryKey:key,queryFn:({signal})=>adminAccountsApi.detail(id,signal),retry:false,refetchInterval:10000});
 const a=detail.data,locking=a?.status==='ACTIVE';
 const close=()=>{if(!submitting.current)onClose();};
 const submit=async e=>{
  e.preventDefault();if(submitting.current||!reason.trim()||!a)return;
  submitting.current=true;setPending(true);setError('');
  try{const updated=await adminAccountsApi.change(a,reason);if(!alive.current)return;await cache.cancelQueries({queryKey:key,exact:true});if(!alive.current)return;cache.setQueryData(key,updated);void cache.invalidateQueries({queryKey:['admin-transactions']});void cache.invalidateQueries({queryKey:['admin-transaction']});setConfirm(false);setReason('');onChanged(locking?'Đã khóa tài khoản.':'Đã mở khóa. Khách hàng cần đăng nhập mới.');}
  catch(err){if(!alive.current)return;setConfirm(false);setReason('');setError(err?.response?.status===409?'Dữ liệu tài khoản đã thay đổi. Đã yêu cầu tải lại trạng thái.':err?.response?.data?.message||'Chưa thể xác nhận kết quả. Đang đọc lại trạng thái; thao tác không được tự gửi lại.');await Promise.all([detail.refetch(),cache.invalidateQueries({queryKey:['admin-accounts']})]);}
  finally{submitting.current=false;if(alive.current)setPending(false);}
 };
 return <Sheet title={a?.fullName||'Chi tiết tài khoản'} eyebrow="CINEMA / TÀI KHOẢN" onClose={close} subtitle="Thông tin chỉ xem; không sửa hồ sơ hoặc phương thức đăng nhập.">{detail.isPending&&<p role="status">Đang tải chi tiết...</p>}{detail.isError&&<div role="alert"><p>{message(detail.error)}</p><button className="button" onClick={()=>detail.refetch()}>Thử lại</button></div>}{error&&<p role="alert" className="form-error">{error}</p>}{a&&!detail.isError&&<><div className="detail-status"><Avatar className="avatar" url={a.avatarUrl}/><Badge value={a.status}/></div><KV items={[["Họ tên",a.fullName],['Email',a.email],['Điện thoại',a.phone],['Ngày sinh',a.dateOfBirth?new Intl.DateTimeFormat('vi-VN',{timeZone:'UTC'}).format(new Date(a.dateOfBirth)):'—'],['Vai trò',friendly(a.role)],['Email đã xác minh',a.emailVerified?'Có':'Không'],['Có mật khẩu',a.hasPassword?'Có':'Không'],['Liên kết Google',a.googleLinked?'Có':'Không'],['Ngày tạo',date(a.createdAt)],['Cập nhật',date(a.updatedAt)]]}/>{a.lastStatusChange&&<><h3>Thay đổi trạng thái gần nhất</h3><KV items={[["Thao tác",a.lastStatusChange.action==='ACCOUNT_ACTIVE_TO_LOCKED'?'Khóa (Hoạt động → Đã khóa)':'Mở khóa (Đã khóa → Hoạt động)'],['Lý do',a.lastStatusChange.reason],['Thời gian',date(a.lastStatusChange.occurredAt)]]}/></>}
 <h3>Giao dịch liên quan</h3><nav className="page-title-tools" aria-label="Giao dịch của tài khoản">
 {Object.entries({bookings:'Đơn đặt vé',tickets:'Vé',payments:'Thanh toán',refunds:'Hoàn tiền'}).map(([entity,label])=><Link key={entity} className="button" to={'/admin/'+entity+'?account='+id}>{label}</Link>)}
 </nav>
 {a.role==='CUSTOMER'&&['ACTIVE','LOCKED'].includes(a.status)&&(confirm?<form className="edit-form" onSubmit={submit} aria-busy={pending}><h3>{locking?'Xác nhận khóa tài khoản':'Xác nhận mở khóa tài khoản'}</h3><p>{locking?'Mọi phiên đăng nhập của khách hàng sẽ bị thu hồi.':'Phiên cũ vẫn bị thu hồi. Khách hàng phải đăng nhập mới.'}</p><label>Lý do<textarea autoFocus required maxLength={1000} value={reason} onChange={e=>setReason(e.target.value)} disabled={pending}/></label><div className="form-actions"><button type="button" className="button" disabled={pending} onClick={()=>{setConfirm(false);setReason('');}}>Hủy</button><button className="button primary" disabled={pending||!reason.trim()}>{pending?'Đang xử lý…':locking?'Xác nhận khóa':'Xác nhận mở khóa'}</button></div></form>:<button className="button" disabled={pending||detail.isFetching} onClick={()=>{setConfirm(true);setError('');}}>{locking?'Khóa tài khoản':'Mở khóa tài khoản'}</button>)}</> }</Sheet>;
}
