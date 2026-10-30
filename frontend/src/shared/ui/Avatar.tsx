import { useState } from 'react'
import { UserRound } from 'lucide-react'
import './avatar.css'

function safe(value?:string|null){
  if(!value||value.length>512)return null
  try{const u=new URL(value);return u.protocol==='https:'&&/^lh[0-9]+\.googleusercontent\.com$/.test(u.hostname)&&!u.username&&!u.password&&!u.port&&!u.hash?u.href:null}catch{return null}
}
export function Avatar({url,className=''}:{url?:string|null;className?:string}){
  const source=safe(url),[failed,setFailed]=useState<string|null>(null)
  return <span className={`account-avatar ${className}`} aria-hidden="true">{source&&failed!==source?<img src={source} alt="" referrerPolicy="no-referrer" onError={()=>setFailed(source)} />:<UserRound size={18}/>}</span>
}
