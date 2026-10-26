import {useState,useEffect,useRef} from 'react';
import {History,Bell,X,ArrowRight,UserRound} from 'lucide-react';
import {dateVN,timeVN} from '../services/mockAdminData.js';
import {IconButton} from './AdminUi.jsx';

const newestFirst=(items,key)=>[...items].sort((a,b)=>Date.parse(b[key])-Date.parse(a[key])||String(b.id).localeCompare(String(a.id),'en',{numeric:true}));
export function HeaderActivity({db,navigate,setDetail}){
 const [open,setOpen]=useState(null),[read,setRead]=useState(false),[selected,setSelected]=useState(null);
 const root=useRef(null),trigger=useRef(null),panel=useRef(null);
 useEffect(()=>{
  if(!open)return;
  const dismiss=e=>{if(!root.current?.contains(e.target)){setOpen(null);setSelected(null);}};
  const keys=e=>{if(e.key==='Escape'){e.preventDefault();e.stopPropagation();setOpen(null);setSelected(null);trigger.current?.focus();}};
  document.addEventListener('pointerdown',dismiss);document.addEventListener('keydown',keys);
  panel.current?.querySelector('button')?.focus();
  return()=>{document.removeEventListener('pointerdown',dismiss);document.removeEventListener('keydown',keys);};
 },[open]);
 const toggle=(kind,event)=>{trigger.current=event.currentTarget;setSelected(null);setOpen(v=>v===kind?null:kind);if(kind==='notifications')setRead(true);};
 const items=open==='audit'?newestFirst(db.audit,'occurredAt'):newestFirst(db.notifications,'createdAt');
 const title=open==='audit'?'Nhật ký hoạt động':'Thông báo';
 return <div className="header-activity" ref={root}>
 <button className={'icon-button '+(open==='audit'?'is-open':'')} aria-label="Mở nhật ký hoạt động" aria-haspopup="dialog" aria-expanded={open==='audit'} aria-controls={open==='audit'?'header-activity-panel':undefined} onClick={e=>toggle('audit',e)}><History size={17} strokeWidth={1.6}/></button>
 <button className={'icon-button notification-icon '+(open==='notifications'?'is-open':'')} aria-label="Mở thông báo" aria-haspopup="dialog" aria-expanded={open==='notifications'} aria-controls={open==='notifications'?'header-activity-panel':undefined} onClick={e=>toggle('notifications',e)}><Bell size={17} strokeWidth={1.6}/>{!read&&<i/>}</button>
 {open&&<section id="header-activity-panel" className="header-activity-panel" role="dialog" aria-label={title+' gần đây'} ref={panel}>
 <header><div><h2>{title}</h2><p>Mới nhất trước · {items.length} mục</p></div><IconButton icon={X} label="Đóng popup" onClick={()=>{setOpen(null);setSelected(null);trigger.current?.focus();}}/></header>
 <div className="header-activity-list">{items.length?items.slice(0,12).map(item=>{
  const isAudit=open==='audit',date=isAudit?item.occurredAt:item.createdAt,expanded=selected===item.id;
  return <article key={item.id} data-timestamp={date} className={expanded?'expanded':''}><button className="activity-preview-row" aria-expanded={expanded} onClick={()=>setSelected(expanded?null:item.id)}>
   <span className={'activity-icon '+(isAudit?'lavender':'blue')}>{isAudit?<UserRound size={15}/>:<Bell size={15}/>}</span>
   <span><strong>{isAudit?item.action:item.content}</strong><small>{isAudit?item.targetReference:'Thông báo tài khoản · Bản thử'}</small><time dateTime={date}>{timeVN(date)} · {dateVN(date)}</time></span>
  </button>{expanded&&<div className="activity-preview-detail"><p>{isAudit?item.reason||'Không có ghi chú.':item.content}</p><button className="text-link" onClick={()=>{setDetail({entity:open,record:item});setOpen(null);setSelected(null);}}>Xem chi tiết <ArrowRight size={13}/></button></div>}</article>;
 }):<div className="quiet-empty">Chưa có {open==='audit'?'hoạt động':'thông báo'}.</div>}</div>
 <footer><button className="text-link" onClick={()=>{navigate(open);setOpen(null);setSelected(null);}}>Xem tất cả {open==='audit'?'nhật ký':'thông báo'}<ArrowRight size={14}/></button><span>Dữ liệu minh họa</span></footer>
 </section>}
 </div>;
}
