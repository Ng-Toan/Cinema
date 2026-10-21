import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { registrationSchema, normalizedEmail, vietnamToday, type RegistrationForm } from './registrationSchema'
import { registrationApi, registrationError, type Challenge, type Proof } from './registrationApi'

export function RegisterPage() {
  const form = useForm<RegistrationForm>({ resolver: zodResolver(registrationSchema), defaultValues: { fullName: '', dateOfBirth: '', email: '', phone: '', password: '', confirmPassword: '' } })
  const [challenge, setChallenge] = useState<(Challenge & { email: string }) | null>(null)
  const [proof, setProof] = useState<(Proof & { email: string }) | null>(null)
  const [open, setOpen] = useState(false)
  const [code, setCode] = useState('')
  const [message, setMessage] = useState('')
  const [otpMessage, setOtpMessage] = useState('')
  const [busy, setBusy] = useState('')
  const [visible, setVisible] = useState(false)
  const [completed, setCompleted] = useState(false)
  const [tick, setTick] = useState(() => Date.now())
  const [emailValue, setEmailValue] = useState('')
  const [offset, setOffset] = useState(0)
  const [retryAt, setRetryAt] = useState(0)
  const generation = useRef(0)
  const inFlight = useRef('')
  const dialog = useRef<HTMLDialogElement>(null)
  const otpInput = useRef<HTMLInputElement>(null)
  const sendButton = useRef<HTMLButtonElement>(null)
  const currentEmail = useRef('')
  const now = tick + offset
  const verified = proof && proof.email === emailValue && Date.parse(proof.expiresAt) > now
  const resendSeconds = Math.max(0, Math.ceil((Math.max(retryAt, challenge ? Date.parse(challenge.resendAt) : 0) - now) / 1000))
  const expirySeconds = Math.max(0, Math.ceil(((challenge ? Date.parse(challenge.expiresAt) : 0) - now) / 1000))
  useEffect(() => { const timer = window.setInterval(() => setTick(Date.now()), 1000); return () => window.clearInterval(timer) }, [])
  useEffect(() => {
    if (open) { dialog.current?.showModal(); otpInput.current?.focus() }
    else if (dialog.current?.open) { dialog.current.close(); sendButton.current?.focus() }
  }, [open])
  useEffect(() => () => { generation.current++ }, [])
  function emailChanged(value: string) {
    const next = normalizedEmail(value)
    if (next !== currentEmail.current) {
      currentEmail.current = next; setEmailValue(next); generation.current++
      setProof(null); setChallenge(null); setOpen(false); setCode(''); setMessage(''); setOtpMessage('')
    }
  }
  function begin(operation: string) {
    if (inFlight.current) return false
    inFlight.current = operation; setBusy(operation); return true
  }
  function end() { inFlight.current = ''; setBusy('') }
  function closeModal() { setOpen(false) }
  async function send() {
    if (inFlight.current || resendSeconds > 0) return
    if (!await form.trigger('email') || !begin('send')) return
    const email = normalizedEmail(form.getValues('email')); const version = generation.current
    setMessage(''); setOtpMessage(''); setProof(null)
    try {
      const result = await registrationApi.send(form.getValues('email'))
      if (version !== generation.current || email !== currentEmail.current) return
      setOffset(Date.parse(result.serverTime) - Date.now()); setTick(Date.now())
      setChallenge({ ...result, email }); setCode(''); setOpen(true)
    } catch (error) {
      if (version !== generation.current) return
      const detail = registrationError(error)
      setMessage(detail.message); setOtpMessage(detail.message)
      // A failed/ambiguous accepted send invalidates the prior challenge on the server.
      setChallenge(null)
      setRetryAt(Date.now() + offset + Math.max(detail.retryAfter, 60) * 1000)
    } finally { end() }
  }
  async function verify() {
    if (!challenge || !/^[0-9]{6}$/.test(code) || !begin('verify')) return
    const active = challenge; const version = generation.current
    setOtpMessage('')
    try {
      const result = await registrationApi.verify(active.challengeId, code)
      if (version !== generation.current || active.email !== currentEmail.current) return
      setOffset(Date.parse(result.serverTime) - Date.now()); setTick(Date.now())
      setProof({ ...result, email: active.email }); setOpen(false); setCode('')
    } catch (error) {
      if (version === generation.current) setOtpMessage(registrationError(error).message)
    } finally { end() }
  }
  async function submitRegistration(data: RegistrationForm) {
    if (!proof || proof.email !== normalizedEmail(data.email) || Date.parse(proof.expiresAt) <= Date.now() + offset) { setMessage('Vui lòng xác minh email trước khi đăng ký.'); return }
    if (!begin('register')) return
    const version = generation.current
    setMessage('')
    try {
      await registrationApi.register(data, proof.verificationToken)
      if (version !== generation.current) return
      setCompleted(true); setProof(null); setChallenge(null); form.reset(); currentEmail.current = ''
    } catch (error) {
      if (version !== generation.current) return
      const detail = registrationError(error); setMessage(detail.message)
      if (detail.code === 'VERIFICATION_INVALID') setProof(null)
      for (const [key, value] of Object.entries(detail.fields)) if (key in data) form.setError(key as keyof RegistrationForm, { message: value })
    } finally { end() }
  }
  const emailField = form.register('email')
  if (completed) return <main className="registration"><Link to="/">← Cinema</Link><h1>Đăng ký thành công</h1><p role="status">Email của bạn đã được xác minh và tài khoản đã sẵn sàng. Chức năng đăng nhập sẽ được bổ sung sau.</p><Link to="/">Về trang chủ</Link></main>
  return <main className="registration">
    <Link to="/">← Cinema</Link><p className="eyebrow">Bắt đầu hành trình điện ảnh</p><h1>Tạo tài khoản</h1>
    <p>Xác minh email, sau đó hoàn tất đăng ký. Số điện thoại không bắt buộc.</p>
    <form onSubmit={event => { void form.handleSubmit(submitRegistration)(event) }} noValidate aria-busy={!!busy}>
      <fieldset disabled={busy === 'register'}>
        {(['fullName', 'dateOfBirth', 'email', 'phone', 'password', 'confirmPassword'] as const).map(name => {
          const labels = { fullName: 'Họ tên', dateOfBirth: 'Ngày sinh', email: 'Email', phone: 'Số điện thoại (không bắt buộc)', password: 'Mật khẩu', confirmPassword: 'Xác nhận mật khẩu' }
          const secret = name === 'password' || name === 'confirmPassword'
          return <div className="form-field" key={name}>
            <label htmlFor={name}>{labels[name]}</label>
            <input id={name} type={secret ? visible ? 'text' : 'password' : name === 'dateOfBirth' ? 'date' : name === 'email' ? 'email' : name === 'phone' ? 'tel' : 'text'}
              autoComplete={secret ? 'new-password' : name === 'fullName' ? 'name' : name === 'dateOfBirth' ? 'bday' : name === 'phone' ? 'tel' : 'email'}
              max={name === 'dateOfBirth' ? vietnamToday() : undefined}
              aria-invalid={!!form.formState.errors[name]} aria-describedby={`${name}-help`}
              {...(name === 'email' ? { ...emailField, onChange: (event: React.ChangeEvent<HTMLInputElement>) => { emailChanged(event.target.value); void emailField.onChange(event) } } : form.register(name))} />
            <span id={`${name}-help`} className={form.formState.errors[name] ? 'field-error' : 'hint'}>
              {form.formState.errors[name]?.message || (name === 'password' ? '15–64 ký tự, có chữ và số. Cho phép khoảng trắng và ký tự đặc biệt.' : '')}
            </span>
            {name === 'email' && <div className="email-actions">
              {verified ? <p className="verified" role="status">✓ Email đã được xác minh</p> : <>
                {proof && <p className="hint">Quyền xác minh đã hết hạn. Vui lòng gửi mã mới.</p>}
                <button type="button" ref={sendButton} disabled={!!busy || resendSeconds > 0} onClick={() => void send()}>{busy === 'send' ? 'Đang gửi…' : resendSeconds > 0 ? `Gửi lại sau ${resendSeconds}s` : 'Gửi mã OTP'}</button>
                {challenge && <button type="button" onClick={() => setOpen(true)}>Nhập mã OTP</button>}
              </>}
            </div>}
          </div>
        })}
        <label className="checkbox"><input type="checkbox" checked={visible} onChange={e => setVisible(e.target.checked)} /> Hiện mật khẩu</label>
        <p role="alert" className="field-error">{message}</p>
        <button className="primary" type="submit" disabled={!!busy || !verified}>{busy === 'register' ? 'Đang đăng ký…' : 'Đăng ký'}</button>
      </fieldset>
    </form>
    <dialog ref={dialog} aria-labelledby="otp-title" aria-describedby="otp-description" onCancel={event => { event.preventDefault(); closeModal() }}>
      <h2 id="otp-title">Xác minh email</h2>
      <p id="otp-description">Nhập mã đã gửi đến {challenge?.email.toLowerCase() || emailValue.toLowerCase()}. Kiểm tra cả thư rác.</p>
      <form onSubmit={event => { event.preventDefault(); void verify() }}>
        <label htmlFor="otp">Mã OTP gồm 6 chữ số</label>
        <input ref={otpInput} id="otp" inputMode="numeric" autoComplete="one-time-code" value={code} onChange={e => setCode(e.target.value.replace(/[^0-9]/g, '').slice(0, 6))} aria-describedby="otp-status" />
        <p id="otp-status" role="status">{expirySeconds > 0 ? `Mã còn hiệu lực ${expirySeconds}s.` : 'Mã đã hết hạn hoặc không còn khả dụng. Vui lòng gửi lại.'}</p>
        <p role="alert" className="field-error">{otpMessage}</p>
        <div className="dialog-actions">
          <button className="primary" disabled={!!busy || !challenge || expirySeconds === 0 || !/^[0-9]{6}$/.test(code)}>{busy === 'verify' ? 'Đang xác nhận…' : 'Xác nhận'}</button>
          <button type="button" disabled={!!busy || resendSeconds > 0} onClick={() => void send()}>{resendSeconds > 0 ? `Gửi lại sau ${resendSeconds}s` : 'Gửi lại mã'}</button>
          <button type="button" onClick={closeModal}>Đóng</button>
        </div>
      </form>
    </dialog>
  </main>
}
