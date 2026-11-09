import ApiAudit from '../pages/ApiAudit'
import {movieSource} from '../services/adminMovieSource';
const RoomSchedule=lazy(()=>import('../pages/RoomSchedule.jsx'));
const ApiRooms=lazy(()=>import('../pages/ApiRooms.jsx'));
const ApiReviews=lazy(()=>import('../pages/ApiReviews'));
import {NotificationBell,NotificationPage} from '../../notifications/NotificationInbox';
const ApiNews=lazy(()=>import('../pages/ApiNews'));
const ApiFoods=lazy(()=>import('../pages/ApiFoods.jsx'));
const ApiMovies=lazy(()=>import('../pages/ApiMovies.jsx'));
import {accountSource} from '../services/adminAccountSource';
import {AdminSignOut} from '../AdminSignOut';
import {useState,useEffect,useRef,lazy,Suspense} from 'react';
const ApiTransactions=lazy(()=>import('../pages/ApiTransactions.jsx'));
const ApiRefunds=lazy(()=>import('../pages/ApiRefunds'));
import {realAuth,useAuth} from '../../auth/realSession';
import {Avatar} from '../../../shared/ui/Avatar';
import {LayoutDashboard,PanelLeft,PanelRight,Search,Star,Sun,Moon,Bell,Film,CalendarDays,Armchair,Popcorn,Ticket,Wallet,RotateCcw,Users,Newspaper,MessageSquare,History,ChartNoAxesCombined,Plus,ArrowUpRight,ArrowRight,X,UserRound,FileText,ExternalLink,ChevronRight} from 'lucide-react';
import {seed,DEMO_TODAY,dateVN,timeVN} from '../services/mockAdminData.js';
import {IconButton} from '../components/AdminUi.jsx';
import {HeaderActivity} from '../components/HeaderActivity.jsx';
import {confirmSave,errorAlert,infoAlert,confirmDelete,deletedAlert} from '../services/adminAlerts.js';
const Dashboard=lazy(()=>import('../pages/DashboardPage.jsx').then(module=>({default:module.Dashboard})));
import {Catalogue,Showtimes,ShowtimeEditor,Rooms,Transactions,Accounts,ContentOps,Editor} from '../pages/ManagementPages.jsx';
import {Details} from '../components/AdminDetails.jsx';
import {CONFIG} from '../forms/editorConfig.js';
import {PageRefreshContext} from '../services/adminRefresh.js';
const ApiAccounts=lazy(()=>import('../pages/ApiAccounts.jsx'));
import {Link,useLocation,useNavigate} from 'react-router-dom';
const NAV=[{group:'TỔNG QUAN',items:[['dashboard','Tổng quan',LayoutDashboard],['reports','Báo cáo & thống kê',ChartNoAxesCombined]]},{group:'QUẢN LÝ RẠP',items:[['movies','Phim',Film],['showtimes','Lịch chiếu',CalendarDays],['rooms','Phòng & sơ đồ ghế',Armchair],['foods','Bắp & nước',Popcorn]]},{group:'KHÁCH HÀNG & GIAO DỊCH',items:[['bookings','Đơn đặt vé',Ticket],['tickets','Vé đã phát hành',FileText],['payments','Thanh toán',Wallet],['refunds','Hoàn tiền',RotateCcw],['accounts','Tài khoản',Users]]},{group:'NỘI DUNG',items:[['news','Tin tức',Newspaper],['reviews','Đánh giá phim',MessageSquare],['notifications','Thông báo',Bell]]},{group:'HỆ THỐNG',items:[['audit','Nhật ký hoạt động',History]]}];
const ITEMS=NAV.flatMap(g=>g.items),title=k=>ITEMS.find(i=>i[0]===k)?.[1]||'Không tìm thấy';
export default function AdminShell(){
 const auth=useAuth();
 const location=useLocation(),routerNavigate=useNavigate(),route=location.pathname.replace(/^\/admin\/?/,'')||'dashboard';
 const [db,setDb]=useState(seed),[theme,setTheme]=useState('light'),[sidebar,setSidebar]=useState(false),[rail,setRail]=useState(true),[editor,setEditor]=useState(null),[detail,setDetail]=useState(null),[search,setSearch]=useState(''),[searchOpen,setSearchOpen]=useState(false),[refreshing,setRefreshing]=useState(false);const operationPending=useRef(false);
 const notify=text=>infoAlert(text);
 const closeUi=()=>{setSidebar(false);setSearch('');setSearchOpen(false);setDetail(null);setEditor(null);};
 const navigate=key=>{closeUi();routerNavigate(key==='dashboard'?'/admin':'/admin/'+key);};
 useEffect(()=>{const close=()=>{setSidebar(false);setSearchOpen(false);setDetail(null);setEditor(null);};window.addEventListener('popstate',close);return()=>window.removeEventListener('popstate',close);},[]);
 const save=async(entity,value)=>{
  if(operationPending.current)return 'cancelled';
  operationPending.current=true;
  try{
   if(entity==='movies'){const before=db.movies.find(m=>m.id===value.id)?.status;const after=value.status;const allowed=!before?['DRAFT','PUBLISHED'].includes(after):before===after||before==='DRAFT'&&after==='PUBLISHED'||before==='PUBLISHED'&&after==='INACTIVE'||before==='INACTIVE'&&after==='PUBLISHED';if(!allowed){await errorAlert('Không thể chuyển trạng thái phim như yêu cầu.');return 'cancelled';}}
   const result=await confirmSave(value.status==='DRAFT');
   if(result!=='saved')return result;
   const id=value.id||String(Date.now());
   setDb(d=>({...d,[entity]:value.id?d[entity].map(x=>x.id===id?{...x,...value}:x):[...d[entity],{...value,id}],audit:[{id:String(Date.now()),actorAccountId:'13',action:(value.id?'Cập nhật ':'Tạo ')+(CONFIG[entity]?.title||'suất chiếu'),targetType:entity,targetReference:value.title||value.name||id,reason:'Thay đổi trong bản thử',occurredAt:new Date().toISOString(),traceCode:'demo-local'},...d.audit]}));
   return 'saved';
  }catch(error){await errorAlert(error);return 'cancelled';}
  finally{operationPending.current=false;}
 };
 const remove=async(entity,record)=>{
  if(operationPending.current)return;
  if(entity==='movies'&&record.status==='PUBLISHED'){await errorAlert('Phim đang công bố không thể xóa. Vui lòng ẩn phim trước.');return;}
  const used=entity==='movies'?(db.showtimes.some(s=>s.movieId===record.id)||db.reviews.some(r=>r.movieId===record.id)):
   entity==='genres'?db.movies.some(m=>m.genreIds.includes(record.id)):
   entity==='foods'?db.bookings.some(b=>b.food.some(f=>f.foodProductId===record.id)):
   entity==='news'?record.status!=='DRAFT':true;
  if(used){await errorAlert(entity==='news'?'Chỉ xóa bài viết còn ở trạng thái bản nháp.':'Không thể xóa dữ liệu đang được sử dụng hoặc đã gắn với lịch sử. Bạn có thể chỉnh trạng thái ngừng hoạt động/ẩn thay thế.');return;}
  operationPending.current=true;
  try{
   if(!await confirmDelete(record.title||record.name))return;
   setDb(d=>({...d,[entity]:d[entity].filter(x=>x.id!==record.id),audit:[{id:String(Date.now()),actorAccountId:'13',action:'Xóa '+CONFIG[entity].title,targetType:entity,targetReference:record.title||record.name,reason:'Xóa trong bản thử, chưa có dữ liệu liên quan',occurredAt:new Date().toISOString(),traceCode:'demo-local'},...d.audit]}));
   await deletedAlert();
  }catch(error){await errorAlert(error);}
  finally{operationPending.current=false;}
 };
 const refresh=()=>{
  if(refreshing)return;
  setRefreshing(true);
  window.location.reload();
 };
 const query=search.trim().toLocaleLowerCase('vi'),results=query?[...ITEMS.filter(([,t])=>t.toLocaleLowerCase('vi').includes(query)).map(([key,text])=>({key,text,kind:'Trang quản lý'})),...(movieSource==='api'?[]:db.movies).filter(m=>m.title.toLocaleLowerCase('vi').includes(query)).map(m=>({key:'movies',text:m.title,kind:'Phim',record:m})),...(accountSource==='api'?[]:db.accounts).filter(a=>a.fullName.toLocaleLowerCase('vi').includes(query)||a.email.includes(query)).slice(0,4).map(a=>({key:'accounts',text:a.fullName,kind:'Tài khoản',record:a}))].slice(0,8):[];
 useEffect(()=>{if(!sidebar)return;const close=e=>{if(e.key==='Escape'){setSidebar(false);document.querySelector('button[aria-label="Mở menu quản lý"]')?.focus();}};window.addEventListener('keydown',close);return()=>window.removeEventListener('keydown',close);},[sidebar]);
 const apiRoute=['news','reviews','notifications','audit'].includes(route)&&realAuth||(['bookings','tickets','payments','refunds'].includes(route)&&realAuth)||(['rooms','showtimes','foods'].includes(route)&&movieSource==='api')||route==='accounts'&&(realAuth||accountSource==='api')||route==='movies'&&movieSource==='api';
 const props={db,save,remove,setEditor,setDetail,notify,navigate,theme};
 return <section className="cinema-admin" data-admin-theme={theme}><PageRefreshContext.Provider value={{refresh,refreshing}}><div className={'admin-app '+(rail&&route==='dashboard'?'with-rail':'')+(sidebar?' nav-toggled':'')}><a className="skip-link" href="#main-content" onClick={e=>{e.preventDefault();document.getElementById('main-content')?.focus();}}>Đến nội dung chính</a>{sidebar&&<button className="sidebar-scrim" aria-label="Đóng menu" onClick={()=>setSidebar(false)}/>}
 <aside className={'sidebar '+(sidebar?'open':'')}><Link className="brand" to="/admin" onClick={closeUi}><span className="brand-icon"><Film size={18}/></span><strong>Cinema<span> / admin</span></strong></Link><div className="workspace"><span className="workspace-dot"/><span>Rạp Cinema</span><span className="workspace-hint">{apiRoute?'Dữ liệu API':'Dữ liệu demo'}</span></div><nav aria-label="Menu quản trị">{NAV.map(g=><section className="nav-group" key={g.group}><h2>{g.group}</h2>{g.items.map(([key,text,Icon])=><Link key={key} to={key==='dashboard'?'/admin':'/admin/'+key} className={route===key?'active':''} aria-current={route===key?'page':undefined} onClick={closeUi}><Icon size={17} strokeWidth={1.5}/><span>{text}</span>{key==='refunds'&&!realAuth&&<small>{db.refunds.filter(r=>r.status==='PENDING').length}</small>}</Link>)}</section>)}</nav><footer><Avatar className="admin-avatar" url={realAuth?auth.user?.avatarUrl:null}/><div><strong>{realAuth?auth.user?.fullName:"Toàn Nguyễn"}</strong><small>{realAuth?"Quản trị viên":"Quản trị viên · Demo"}</small></div><AdminSignOut iconOnly/></footer></aside>
 <div className="main-frame"><header className="topbar"><div className="breadcrumb"><IconButton icon={PanelLeft} label="Mở menu quản lý" onClick={()=>setSidebar(!sidebar)}/><Star size={16} strokeWidth={1.4}/><span>Quản trị</span><span>/</span><strong>{title(route)}</strong></div><div className="topbar-actions"><div className="global-search"><label className="search"><Search size={14}/><input placeholder="Tìm nhanh..." aria-label="Tìm nhanh toàn bộ" value={search} onFocus={()=>setSearchOpen(true)} onChange={e=>{setSearch(e.target.value);setSearchOpen(true);}} onKeyDown={e=>{if(e.key==='Escape')setSearchOpen(false);}}/></label>{searchOpen&&search&&<div className="search-results"><header>Kết quả tìm kiếm<IconButton icon={X} label="Đóng tìm kiếm" onClick={()=>setSearchOpen(false)}/></header>{results.length?results.map((r,i)=><button key={i} onClick={()=>{navigate(r.key);if(r.record)setDetail({entity:r.key,record:r.record});}}><Search size={14}/><span>{r.text}<small>{r.kind}</small></span><ChevronRight size={14}/></button>):<p>Không có kết quả phù hợp.</p>}</div>}</div><IconButton icon={theme==='light'?Sun:Moon} label={theme==='light'?'Chuyển giao diện tối':'Chuyển giao diện sáng'} onClick={()=>setTheme(t=>t==='light'?'dark':'light')}/>{realAuth?<NotificationBell admin/>:!(apiRoute)&&<HeaderActivity db={db} navigate={navigate} setDetail={setDetail}/>}{route==='dashboard'&&<IconButton icon={PanelRight} label="Ẩn hoặc hiện hoạt động" onClick={()=>setRail(!rail)}/>}</div></header>
 <main tabIndex={-1} id="main-content" className="main-content" aria-busy={refreshing} key={route}><Suspense fallback={<p role="status">Đang mở biểu đồ...</p>}>{route==='dashboard'||route==='reports'?<Dashboard {...props} reports={route==='reports'}/>:route==='movies'&&movieSource==='api'?<ApiMovies/>:route==='foods'&&movieSource==='api'?<ApiFoods/>:route==='news'&&realAuth?<ApiNews/>:route==='reviews'&&realAuth?<ApiReviews/>:route==='audit'&&realAuth?<ApiAudit/>:route==='notifications'&&realAuth?<NotificationPage admin/>:['movies','foods','news'].includes(route)?<Catalogue key={route} entity={route} {...props}/>:route==='showtimes'?(movieSource==='api'?<RoomSchedule/>:<Showtimes {...props}/>):route==='rooms'?(movieSource==='api'?<ApiRooms/>:<Rooms {...props}/>):route==='refunds'&&realAuth?<ApiRefunds/>:realAuth&&['bookings','tickets','payments'].includes(route)?<ApiTransactions entity={route}/>:['bookings','tickets','payments','refunds'].includes(route)?<Transactions key={route} entity={route} {...props}/>:route==='accounts'?(realAuth||accountSource==='api'?<ApiAccounts/>:accountSource==='mock'?<Accounts {...props}/>:<p role="alert">Nguồn tài khoản không hợp lệ.</p>):['reviews','notifications','audit'].includes(route)?<ContentOps key={route} entity={route} {...props}/>:<div className="empty"><h1>Không tìm thấy trang</h1><button className="button" onClick={()=>navigate('dashboard')}>Về tổng quan</button></div>}</Suspense></main><footer className="app-footer"><span>© 2026 Cinema</span><span><i/>{apiRoute?'Dữ liệu API · Các màn khác demo':'Bản thử giao diện · Tải lại để khôi phục'}</span><button onClick={()=>notify(apiRoute?'Trang này dùng API với quyền Admin thật. Các màn chưa kết nối vẫn dùng dữ liệu demo.':'Theo Snow UI Kit và schema Cinema V1 + V2. Dữ liệu mock trong bộ nhớ, không gọi API.')}>{apiRoute?'Thông tin dữ liệu':'Thông tin bản thử'} <ExternalLink size={12}/></button></footer></div>
 {rail&&route==='dashboard'&&<aside className="activity-rail"><header><h2>Cần chú ý</h2><span className="tiny-pill">Demo</span></header><button className="activity-item" onClick={()=>navigate('refunds')}><span className="activity-icon blue"><RotateCcw size={16}/></span><span><strong>Hoàn tiền đang chờ</strong><p>{db.refunds.filter(r=>r.status==='PENDING').length} yêu cầu cần theo dõi</p><small>Hôm nay · 26/10</small></span></button><button className="activity-item" onClick={()=>navigate('payments')}><span className="activity-icon lavender"><Wallet size={16}/></span><span><strong>Giao dịch chưa rõ kết quả</strong><p>Cần kiểm tra trước khi xử lý lại</p><small>Xem danh sách đối soát</small></span></button><button className="activity-item" onClick={()=>navigate('reviews')}><span className="activity-icon mint"><MessageSquare size={16}/></span><span><strong>Kiểm duyệt đánh giá</strong><p>{db.reviews.filter(r=>r.status==='HIDDEN').length} đánh giá hiện đang ẩn</p><small>Xem nội dung đánh giá</small></span></button><h2 className="rail-section-title">Hoạt động gần đây</h2>{db.audit.slice(0,4).map(a=><button className="activity-item" key={a.id} onClick={()=>setDetail({entity:'audit',record:a})}><span className="activity-avatar"><UserRound size={14}/></span><span><strong>{a.action}</strong><p>{a.targetReference}</p><small>{timeVN(a.occurredAt)} · {dateVN(a.occurredAt)}</small></span></button>)}<h2 className="rail-section-title">Lối tắt</h2><button className="quick-link" onClick={()=>{navigate('showtimes');if(movieSource!=='api')setTimeout(()=>setEditor({entity:'showtimes',date:DEMO_TODAY}),200);}}><Plus size={15}/>Tạo suất chiếu<ArrowUpRight size={14}/></button><button className="quick-link" onClick={()=>navigate('reports')}><ChartNoAxesCombined size={15}/>Xem báo cáo<ArrowUpRight size={14}/></button><div className="rail-note"><CalendarDays size={18}/><strong>Tuần mới, góc nhìn mới.</strong><p>Theo dõi lịch chiếu và những bộ phim được yêu thích nhất.</p><button onClick={()=>navigate('showtimes')}>Mở lịch chiếu <ArrowRight size={13}/></button></div></aside>}
 {editor&&(editor.entity==='showtimes'?<ShowtimeEditor key={editor.record?.id||'new-show'} db={db} {...editor} onSave={save} onClose={()=>setEditor(null)}/>:<Editor key={editor.entity+(editor.record?.id||'new')} db={db} {...editor} onSave={save} onClose={()=>setEditor(null)}/>)}{detail&&<Details key={detail.entity+detail.record.id} db={db} {...detail} onClose={()=>setDetail(null)} onEdit={setEditor} navigate={navigate} setDetail={setDetail}/>}
 </div></PageRefreshContext.Provider></section>;
}
