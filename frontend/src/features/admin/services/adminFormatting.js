import {label} from './mockAdminData.js';
export const friendly=v=>label[v]||v||'—';
export const person=(db,id)=>db.accounts.find(a=>a.id===id)?.fullName||'—';
export const film=(db,id)=>db.movies.find(a=>a.id===id)?.title||'—';
export const roomName=(db,id)=>db.rooms.find(a=>a.id===id)?.name||'—';
const transactionPrefixes={bookings:'DON',tickets:'VE',payments:'TT',refunds:'HT'};
export const transactionCode=(entity,id)=>transactionPrefixes[entity]&&/^[1-9]\d*$/.test(String(id))
  ? transactionPrefixes[entity]+'-'+String(id).padStart(3,'0')
  : '—';
export const code=v=>v?.slice(-8).toUpperCase()||'—';
export function exportCSV(name,columns,rows){const esc=v=>'"'+String(typeof v==='string'&&/^[=+@-]/.test(v)?"'"+v:v??'').replaceAll('"','""')+'"';const text='\ufeff'+[columns.map(c=>esc(c[1])).join(','),...rows.map(r=>columns.map(c=>esc(typeof r[c[0]]==='object'?JSON.stringify(r[c[0]]):r[c[0]])).join(','))].join('\r\n');const url=URL.createObjectURL(new Blob([text],{type:'text/csv;charset=utf-8'}));const a=document.createElement('a');a.href=url;a.download='cinema-demo-'+name+'.csv';a.click();setTimeout(()=>URL.revokeObjectURL(url),1000);}
