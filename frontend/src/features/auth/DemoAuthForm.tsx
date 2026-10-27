import { realAuth, loginSession, googleCapability, startGoogle, useAuth } from './realSession'
import { useEffect, useRef, useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import { authService, getDemoRecovery } from './authService'
import { dataSource } from '../../shared/data/config'
import { setDemoSession } from './demoSession'
import { rememberedEmail, rememberEmail } from './rememberedEmail'

export function DemoAuthForm({ mode, returnTo, suffix }: { mode: string; returnTo: string; suffix: string }) {
  const location = useLocation(), navigate = useNavigate(), auth = useAuth()
  const [googleEnabled, setGoogleEnabled] = useState(false)
  useEffect(() => { let active = true; void googleCapability().then(enabled => { if (active) setGoogleEnabled(enabled) }); return () => { active = false } }, [])
  const [email, setEmail] = useState(() => mode === 'login' ? rememberedEmail(realAuth ? 'api' : 'demo') : ''), [password, setPassword] = useState(''), [confirm, setConfirm] = useState(''), [code, setCode] = useState('')
  const [step, setStep] = useState(new URLSearchParams(location.search).get('step') === 'otp' ? 'otp' : 'email')
  const [busy, setBusy] = useState(false), [message, setMessage] = useState(''), [complete, setComplete] = useState(false), [visible, setVisible] = useState(false)
  const [now, setNow] = useState(Date.now)
  const inFlight = useRef(false), mounted = useRef(false), heading = useRef<HTMLHeadingElement>(null), otp = useRef<HTMLInputElement>(null)
  const recovery = getDemoRecovery()
  const resendSeconds = Math.max(0, Math.ceil(((recovery?.resendAt || 0) - now) / 1000))
  const expirySeconds = Math.max(0, Math.ceil(((recovery?.expiresAt || 0) - now) / 1000))
  useEffect(() => { mounted.current = true; return () => { mounted.current = false } }, [])
  useEffect(() => { if (mode === 'login') return; const timer = setInterval(() => setNow(Date.now()), 1000); return () => clearInterval(timer) }, [mode])
  useEffect(() => { if (step === 'otp') otp.current?.focus(); else heading.current?.focus() }, [step, mode, complete])
  const login = mode === 'login', reset = mode === 'reset-password'
  async function run(action: () => Promise<void>) {
    if (inFlight.current) return
    inFlight.current = true; setBusy(true); setMessage('')
    try { await action() } catch (error) { if (mounted.current) setMessage(error instanceof Error ? error.message : 'Chưa thể xử lý yêu cầu.') }
    finally { inFlight.current = false; if (mounted.current) { setBusy(false); setNow(Date.now()) } }
  }
  function toReset() { navigate('/reset-password' + suffix, { replace: true, state: location.state }) }
  const recoveryValid = recovery?.verified && recovery.expiresAt > now
  return <div className="auth-form">
    <p className="eyebrow">HẸN NHAU Ở RẠP</p><h1 ref={heading} tabIndex={-1}>{complete ? 'Đã hoàn tất mô phỏng' : login ? 'Chào bạn trở lại' : reset ? 'Đặt lại mật khẩu' : step === 'otp' ? 'Kiểm tra mã OTP' : 'Quên mật khẩu?'}</h1>
    <p className="auth-demo-label">{!realAuth && dataSource === 'mock' ? 'Demo · Không tạo phiên thật, không gửi email và không đổi mật khẩu tài khoản.' : 'Đăng nhập dùng tài khoản thật. Khôi phục mật khẩu chưa được hỗ trợ.'}</p>
    {complete ? <><p role="status">Mô phỏng đặt lại mật khẩu đã hoàn tất. Không có mật khẩu nào được lưu hoặc thay đổi.</p><Link replace state={location.state} to={'/login' + suffix}>Trở lại đăng nhập</Link></> : realAuth && !login ? <p role="status">Khôi phục mật khẩu chưa được hỗ trợ bởi API.</p> : reset && !recoveryValid ? <><p role="status">Bạn cần xác minh mã demo trước khi đặt lại mật khẩu. Liên kết đã hết hạn hoặc chưa có bước xác minh.</p><Link replace state={location.state} to={'/forgot-password' + suffix}>Yêu cầu mã mới</Link></> : <form onSubmit={event => {
      event.preventDefault()
      void run(async () => {
        if (login) { const user = realAuth ? await loginSession(email, password) : (await authService.login({ email, password }), null); if (mounted.current) { if (!realAuth) { rememberEmail(email, 'demo'); setDemoSession(true) } setPassword(''); navigate(/^\/admin([/?#]|$)/.test(returnTo) && user?.role !== 'ADMIN' ? '/' : returnTo, { replace: true }) } }
        else if (realAuth) { throw new Error('Khôi phục mật khẩu chưa được hỗ trợ bởi API.') }
        else if (reset) { await authService.resetPassword(password, confirm); if (mounted.current) { setPassword(''); setConfirm(''); setComplete(true) } }
        else if (step === 'otp') { await authService.verifyReset(code); if (mounted.current) { setCode(''); toReset() } }
        else { await authService.requestReset(email); if (mounted.current) { setStep('otp'); navigate('/forgot-password' + (suffix ? suffix + '&step=otp' : '?step=otp'), { replace: true, state: location.state }) } }
      })
    }} aria-busy={busy}>
      <fieldset disabled={busy}>
        {!reset && step !== 'otp' && <div className="form-field"><label htmlFor="auth-email">Email</label><input id="auth-email" type="email" autoComplete="email" required maxLength={254} value={email} onChange={event => setEmail(event.target.value)} /></div>}
        {(login || reset) && <><p className="hint">{realAuth ? 'Nhập mật khẩu tài khoản đã xác minh.' : 'Chỉ nhập mật khẩu thử nghiệm, tối thiểu 8 ký tự.'}</p><div className="form-field"><label htmlFor="auth-password">{reset ? 'Mật khẩu mới' : 'Mật khẩu'}</label><div className="password-input"><input id="auth-password" type={visible ? 'text' : 'password'} autoComplete={reset ? 'new-password' : 'current-password'} required minLength={8} maxLength={128} value={password} onChange={event => setPassword(event.target.value)} /><button className="password-toggle" type="button" aria-pressed={visible} onClick={() => setVisible(!visible)}>{visible ? 'Ẩn' : 'Hiện'}</button></div></div>
          {reset && <div className="form-field"><label htmlFor="auth-confirm">Xác nhận mật khẩu mới</label><input id="auth-confirm" type={visible ? 'text' : 'password'} autoComplete="new-password" required minLength={8} maxLength={128} value={confirm} onChange={event => setConfirm(event.target.value)} /></div>}
        </>}
        {!login && !reset && step === 'otp' && <><p>Không có email thật được gửi. <strong>Mã demo: 123456</strong>.</p><label htmlFor="demo-otp">Mã OTP demo gồm 6 chữ số</label><input ref={otp} id="demo-otp" inputMode="numeric" autoComplete="one-time-code" required pattern="[0-9]{6}" maxLength={6} value={code} onChange={event => setCode(event.target.value.replace(/\D/g, '').slice(0, 6))} /><p role="status">{expirySeconds ? `Mã demo còn hiệu lực ${expirySeconds} giây.` : 'Mã demo đã hết hạn. Vui lòng yêu cầu mã mới.'}</p></>}
        <p className="field-error" role="alert">{message}</p>
        <button className="primary" type="submit" disabled={busy}>{busy ? 'Đang xử lý…' : login ? (realAuth ? 'Đăng nhập' : 'Đăng nhập demo') : reset ? 'Xác nhận mật khẩu mới' : step === 'otp' ? 'Xác minh mã demo' : 'Gửi mã demo'}</button>
        {!login && !reset && step === 'otp' && <><button type="button" disabled={resendSeconds > 0} onClick={() => void run(async () => { await authService.requestReset(email || 'demo@example.test'); if (mounted.current) { setCode(''); setMessage('Đã tạo mã demo mới. Không gửi email thật.') } })}>{resendSeconds ? `Gửi lại sau ${resendSeconds}s` : 'Gửi lại mã demo'}</button><button type="button" onClick={() => { setStep('email'); setCode(''); setMessage('') }}>Sửa email</button></>}
      </fieldset>
    </form>}
    {login && <><Link to={'/forgot-password' + suffix} replace state={location.state}>Quên mật khẩu?</Link><div className="google-option"><button type="button" disabled={!googleEnabled || busy || auth.status !== 'anonymous'} onClick={() => void run(() => startGoogle(returnTo))}>Tiếp tục với Google</button><p className="hint">{googleEnabled ? 'Đăng nhập Google được xác minh bởi hệ thống Cinema. Nếu đang đăng nhập, hãy đăng xuất trước.' : 'Google chưa được bật hoặc chưa khả dụng. Bản demo không xác thực Google.'}</p></div></>}
    <Link to={returnTo}>Quay lại nội dung đang xem</Link>
  </div>
}
