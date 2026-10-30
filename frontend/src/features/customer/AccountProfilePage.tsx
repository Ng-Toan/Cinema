import { useEffect, useRef, useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import axios from 'axios'
import { accountRequest, changeAccountPassword, completeAccountGoogle, loadAccount, saveAccount, startAccountGoogle, useAuth, type User } from '../auth/realSession'
import { Avatar } from '../../shared/ui/Avatar'
import './account-profile.css'
import { googleFailureMessage } from '../auth/googleFailureMessage'

type Failure={message:string;fields:Record<string,string>}
function failure(error:unknown):Failure {
  if(!axios.isAxiosError(error))return {message:error instanceof Error?error.message:'Chưa thể xử lý yêu cầu.',fields:{}}
  const fields=error.response?.data?.fields||{}
  return {message:fields.currentPassword||error.response?.data?.message||'Chưa thể xác nhận kết quả. Hãy tải lại trạng thái trước khi thử lại.',fields:{...fields,newPassword:fields.newPassword||fields.password}}
}
export default function AccountProfilePage(){
  const auth=useAuth(),[params,setParams]=useSearchParams(),navigate=useNavigate()
  const tab=['profile','security','links'].includes(params.get('tab')||'')?params.get('tab')!:'profile'
  const [ready,setReady]=useState(false),[error,setError]=useState(''),[message,setMessage]=useState(''),[passwordReady,setPasswordReady]=useState(false)
  const mounted=useRef(false),started=useRef(false)
  async function reload(){setError('');try{await loadAccount();if(mounted.current)setReady(true)}catch(e){if(mounted.current)setError(failure(e).message)}}
  useEffect(()=>{mounted.current=true;void loadAccount().then(()=>{if(mounted.current)setReady(true)}).catch(e=>{if(mounted.current)setError(failure(e).message)});return()=>{mounted.current=false}},[])
  useEffect(()=>{
    const result=params.get('google')
    const diagnostic=params.get('google_error')
    if(!result||started.current)return
    started.current=true
    setParams({tab},{replace:true})
    if(result==='complete')void completeAccountGoogle().then(value=>{if(mounted.current){setPasswordReady(value.passwordReady);setMessage(value.passwordReady?'Đã xác minh. Bạn có thể thiết lập mật khẩu.':'Đã liên kết Google.')}}).catch(e=>{if(mounted.current)setError(failure(e).message)})
    else void accountRequest('/google/cancel').then(()=>{if(mounted.current){if(result==='cancelled')setMessage('Bạn đã hủy thao tác Google.');else setError(googleFailureMessage(diagnostic))}}).catch(e=>{if(mounted.current)setError(failure(e).message)})
  },[params,setParams,tab])
  const user=auth.user
  if(!user)return null
  const select=(value:string)=>{setParams({tab:value},{replace:true});setMessage('');setError('')}
  return <div className="account-profile-page"><main id="account-main"><section className="account-banner"><p>CINEMA / TÀI KHOẢN</p><h1>Góc nhỏ của bạn</h1><p>Mỗi buổi phim, một kỷ niệm.</p></section><div className="profile-columns"><aside className="profile-card"><Avatar url={user.avatarUrl} className="profile-avatar"/><h2>{user.fullName}</h2><p className="profile-email">{user.email}</p><span className="profile-badge">{user.role==='ADMIN'?'Quản trị viên':'Thành viên Cinema'}</span>{user.emailVerified&&<p className="verified-email">✓ Email đã xác minh</p>}<nav aria-label="Tài khoản"><Link to="/account">Hồ sơ tài khoản</Link><Link to="/orders">Đơn & vé</Link><Link to="/notifications">Thông báo</Link></nav></aside><section className="profile-panel"><div className="profile-tabs" role="tablist" aria-label="Cài đặt tài khoản">{[['profile','Thông tin cá nhân'],['security','Bảo mật'],['links','Liên kết tài khoản']].map(([key,label],index)=><button key={key} type="button" id={'tab-'+key} role="tab" aria-selected={tab===key} tabIndex={tab===key?0:-1} aria-controls={'panel-'+key} onClick={()=>select(key)} onKeyDown={e=>{const keys=['profile','security','links'];const next=e.key==='ArrowRight'?(index+1)%3:e.key==='ArrowLeft'?(index+2)%3:e.key==='Home'?0:e.key==='End'?2:-1;if(next>=0){e.preventDefault();select(keys[next]);document.getElementById('tab-'+keys[next])?.focus()}}}>{label}</button>)}</div>
      {error&&<div className="profile-alert" role="alert"><p>{error}</p><button onClick={()=>void reload()}>Tải lại trạng thái</button></div>}{message&&<p role="status" className="profile-success">{message}</p>}
      {!ready?<p role="status">Đang tải hồ sơ…</p>:<div role="tabpanel" id={'panel-'+tab} aria-labelledby={'tab-'+tab}>
      {tab==='profile'?<PersonalForm key={user.accountId} user={user}/>:tab==='security'?<SecurityForm user={user} passwordReady={passwordReady} onCancel={()=>{setPasswordReady(false);setMessage('')}} onSignedOut={()=>navigate('/login',{replace:true})}/>:<LinkForm user={user} onSignedOut={()=>navigate('/login',{replace:true})}/>}
      </div>}</section></div></main></div>
}
const fields=(user:User)=>({fullName:user.fullName,phone:user.phone||'',dateOfBirth:user.dateOfBirth||''})
function PersonalForm({user}:{user:User}){
  const [baseline,setBaseline]=useState(()=>fields(user)),[draft,setDraft]=useState(()=>fields(user)),[busy,setBusy]=useState(false),[error,setError]=useState<Failure|null>(null),[saved,setSaved]=useState('')
  const inFlight=useRef(false),mounted=useRef(false)
  useEffect(()=>{mounted.current=true;return()=>{mounted.current=false}},[])
  const dirty=JSON.stringify(draft)!==JSON.stringify(baseline),changed=JSON.stringify(fields(user))!==JSON.stringify(baseline)
  const reset=()=>{setDraft(fields(user));setBaseline(fields(user));setError(null);setSaved('')}
  return <><p className="profile-kicker">HỒ SƠ CỦA BẠN</p><h2>Thông tin cá nhân</h2><p className="profile-description">Cập nhật thông tin để Cinema phục vụ bạn tốt hơn.</p>{changed&&<p role="status">Hồ sơ đã thay đổi ở nơi khác. Bản đang nhập được giữ lại. <button type="button" onClick={reset}>Nhận thông tin mới</button></p>}<form className="profile-form" onSubmit={e=>{e.preventDefault();if(inFlight.current)return;inFlight.current=true;setBusy(true);setError(null);setSaved('');void saveAccount({...draft,phone:draft.phone||null,dateOfBirth:draft.dateOfBirth||null}).then(value=>{if(mounted.current){setDraft(fields(value));setBaseline(fields(value));setSaved('Đã lưu thông tin cá nhân.')}}).catch(e=>{if(mounted.current)setError(failure(e))}).finally(()=>{inFlight.current=false;if(mounted.current)setBusy(false)})}} aria-busy={busy}><fieldset disabled={busy}><div className="profile-fields">{[['fullName','Họ và tên','text'],['dateOfBirth','Ngày sinh','date'],['email','Email','email'],['phone','Số điện thoại','tel']].map(([name,label,type])=><label key={name} htmlFor={'profile-'+name}>{label}<input aria-label={label} id={'profile-'+name} type={type} readOnly={name==='email'} required={name==='fullName'} maxLength={name==='fullName'?100:name==='phone'?10:254} autoComplete={name==='fullName'?'name':name==='phone'?'tel':name==='email'?'email':'bday'} value={name==='email'?user.email:draft[name as keyof typeof draft]} onChange={e=>setDraft({...draft,[name]:e.target.value})} aria-invalid={!!error?.fields[name]} aria-describedby={error?.fields[name]?'error-'+name:undefined}/>{error?.fields[name]&&<span className="profile-field-error" id={'error-'+name}>{error.fields[name]}</span>}</label>)}</div><p className="profile-description">Email được giữ cố định cho tài khoản này.</p>{error&&<p role="alert" className="profile-field-error">{error.message}</p>}{saved&&<p role="status" className="profile-success">{saved}</p>}<div className="profile-buttons"><button className="profile-primary" disabled={!dirty||busy} type="submit">{busy?'Đang lưu…':'Lưu thay đổi'}</button><button type="button" disabled={(!dirty&&!changed)||busy} onClick={reset}>Hủy thay đổi</button></div></fieldset></form></>
}
function SecurityForm({user,passwordReady,onCancel}:{user:User;passwordReady:boolean;onCancel:()=>void;onSignedOut:()=>void}){
  const [busy,setBusy]=useState(false),[error,setError]=useState<Failure|null>(null),[values,setValues]=useState({currentPassword:'',newPassword:'',confirmPassword:''})
  const [setupReady,setSetupReady]=useState(passwordReady),[checking,setChecking]=useState(!user.hasPassword&&!passwordReady),[success,setSuccess]=useState('')
  useEffect(()=>{
    if(user.hasPassword||passwordReady)return
    let active=true
    void accountRequest<{passwordReady:boolean}>('/password/status',undefined,'GET').then(result=>{if(active)setSetupReady(result.passwordReady)}).catch(e=>{if(active)setError(failure(e))}).finally(()=>{if(active)setChecking(false)})
    return()=>{active=false}
  },[user.accountId,user.hasPassword,passwordReady])
  const inFlight=useRef(false)
  async function run(action:()=>Promise<unknown>){if(inFlight.current)return;inFlight.current=true;setBusy(true);setError(null);try{await action()}catch(e){setError(failure(e));if(axios.isAxiosError(e)&&e.response?.data?.code==='google_verification_expired'){setSetupReady(false);onCancel()}}finally{inFlight.current=false;setBusy(false)}}
  return <><p className="profile-kicker">AN TÂM TRẢI NGHIỆM</p><h2>{user.hasPassword?'Đổi mật khẩu':'Thiết lập mật khẩu'}</h2><p className="profile-description">Sau khi lưu, bạn tiếp tục ở lại đây. Các phiên đăng nhập khác sẽ kết thúc.</p>{!user.hasPassword&&!passwordReady&&checking?<p role="status">Đang kiểm tra lần đăng nhập Google…</p>:!user.hasPassword&&!passwordReady&&!setupReady?<><p>Đăng nhập Google lại để tiếp tục thiết lập mật khẩu.</p><button className="profile-primary" disabled={busy} onClick={()=>void run(()=>startAccountGoogle('/password/reauth'))}>Xác minh với Google</button></>:<form className="profile-form" aria-busy={busy} onSubmit={e=>{e.preventDefault();void run(async()=>{const hadPassword=user.hasPassword;await changeAccountPassword(hadPassword?'/password':'/password/setup',values);setValues({currentPassword:'',newPassword:'',confirmPassword:''});setSetupReady(false);setSuccess(hadPassword?'Đã đổi mật khẩu.':'Đã thiết lập mật khẩu. Bạn có thể đổi mật khẩu tại đây.');onCancel()})}}><fieldset disabled={busy}>{(user.hasPassword?['currentPassword','newPassword','confirmPassword']:['newPassword','confirmPassword']).map(name=><label key={name}>{name==='currentPassword'?'Mật khẩu hiện tại':name==='newPassword'?'Mật khẩu mới':'Xác nhận mật khẩu'}<input type="password" required autoComplete={name==='currentPassword'?'current-password':'new-password'} maxLength={128} value={values[name as keyof typeof values]} onChange={e=>setValues({...values,[name]:e.target.value})}/>{error?.fields[name]&&<span className="profile-field-error">{error.fields[name]}</span>}</label>)}<p className="profile-description">Mật khẩu 10–20 ký tự, có chữ và số, không quá phổ biến.</p><div className="profile-buttons"><button className="profile-primary">{busy?'Đang xử lý…':user.hasPassword?'Đổi mật khẩu':'Tạo mật khẩu'}</button><button type="button" onClick={()=>{setValues({currentPassword:'',newPassword:'',confirmPassword:''});setError(null);if(passwordReady||setupReady){setSetupReady(false);void run(async()=>{await accountRequest('/google/cancel');onCancel()})}}}>Hủy</button></div></fieldset></form>}{success&&<p role="status" className="profile-success">{success}</p>}{error&&<p role="alert" className="profile-field-error">{error.message}</p>}</>
}
function LinkForm({user,onSignedOut}:{user:User;onSignedOut:()=>void}){
  const [password,setPassword]=useState(''),[busy,setBusy]=useState(false),[error,setError]=useState(''),inFlight=useRef(false)
  return <><p className="profile-kicker">PHƯƠNG THỨC ĐĂNG NHẬP</p><h2>Liên kết tài khoản</h2><div className="google-link-status"><span className="google-symbol" aria-hidden="true">G</span><div><h3>Google</h3><p>{user.googleLinked?'Đã liên kết':'Chưa liên kết'}</p></div></div>{!user.hasPassword?<p>Hãy thiết lập mật khẩu ở tab Bảo mật trước khi hủy liên kết Google.</p>:<form className="profile-form" aria-busy={busy} onSubmit={e=>{e.preventDefault();if(inFlight.current)return;inFlight.current=true;setBusy(true);setError('');void (async()=>{if(user.googleLinked){await accountRequest('/google/unlink',{currentPassword:password},'POST',true);setPassword('');onSignedOut()}else{await startAccountGoogle('/google/link',password);setPassword('')}})().catch(e=>setError(failure(e).message)).finally(()=>{inFlight.current=false;setBusy(false)})}}><p>{user.googleLinked?'Hủy liên kết tại Cinema và đăng nhập lại bằng mật khẩu.':'Dùng Google có cùng email với tài khoản Cinema của bạn.'}</p><fieldset disabled={busy}><label>Mật khẩu hiện tại<input type="password" required autoComplete="current-password" maxLength={128} value={password} onChange={e=>setPassword(e.target.value)}/></label><div className="profile-buttons"><button className="profile-primary">{busy?'Đang xử lý…':user.googleLinked?'Hủy liên kết Google':'Liên kết Google'}</button><button type="button" onClick={()=>{setPassword('');setError('')}}>Hủy</button></div></fieldset></form>}{error&&<p role="alert" className="profile-field-error">{error}</p>}</>
}
