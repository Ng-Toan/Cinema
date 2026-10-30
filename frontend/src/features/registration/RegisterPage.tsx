import { useEffect, useRef, useState } from 'react'
import { Link, useLocation } from 'react-router-dom'
import { useForm, useWatch } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { registrationSchema, normalizedEmail, passwordConditions, vietnamToday, type RegistrationForm } from './registrationSchema'
import { registrationApi, registrationError, type Challenge, type Proof } from './registrationApi'

const labels = { fullName: 'Họ và tên', dateOfBirth: 'Ngày sinh', phone: 'Số điện thoại', email: 'Email', password: 'Mật khẩu', confirmPassword: 'Xác nhận mật khẩu' }
const fieldNames = Object.keys(labels) as (keyof RegistrationForm)[]

export function RegisterPage() {
  const location = useLocation()
  const form = useForm<RegistrationForm>({ resolver: zodResolver(registrationSchema), defaultValues: { fullName: '', dateOfBirth: '', email: '', phone: '', password: '', confirmPassword: '' } })
  const [step, setStep] = useState<'details' | 'otp' | 'complete'>('details')
  const [challenge, setChallenge] = useState<(Challenge & { email: string }) | null>(null)
  const [proof, setProof] = useState<(Proof & { email: string }) | null>(null)
  const [code, setCode] = useState('')
  const [message, setMessage] = useState('')
  const [busy, setBusy] = useState('')
  const [visible, setVisible] = useState({ password: false, confirmPassword: false })
  const [tick, setTick] = useState(() => Date.now())
  const [offset, setOffset] = useState(0)
  const [retryAt, setRetryAt] = useState(0)
  const [emailValue, setEmailValue] = useState('')
  const generation = useRef(0)
  const inFlight = useRef('')
  const currentEmail = useRef('')
  const phoneRejected = useRef(false)
  const otpInput = useRef<HTMLInputElement>(null)
  const heading = useRef<HTMLHeadingElement>(null)
  const password = useWatch({ control: form.control, name: 'password' }) || ''
  const conditions = passwordConditions(password)
  const now = tick + offset
  const validProof = proof && proof.email === emailValue && Date.parse(proof.expiresAt) > now
  const resendSeconds = Math.max(0, Math.ceil((Math.max(retryAt, challenge ? Date.parse(challenge.resendAt) : 0) - now) / 1000))
  const expirySeconds = Math.max(0, Math.ceil(((challenge ? Date.parse(challenge.expiresAt) : 0) - now) / 1000))
  useEffect(() => { const timer = window.setInterval(() => setTick(Date.now()), 1000); return () => window.clearInterval(timer) }, [])
  useEffect(() => {
    if (step === 'otp') otpInput.current?.focus()
    else heading.current?.focus()
  }, [step])
  useEffect(() => () => { generation.current++ }, [])

  function emailChanged(value: string) {
    const next = normalizedEmail(value)
    if (next !== currentEmail.current) {
      currentEmail.current = next; setEmailValue(next); generation.current++
      setProof(null); setChallenge(null); setCode(''); setMessage('')
    }
  }
  function begin(operation: string) {
    if (inFlight.current) return false
    inFlight.current = operation; setBusy(operation); return true
  }
  function end() { inFlight.current = ''; setBusy('') }
  function serverClock(serverTime: string) { setOffset(Date.parse(serverTime) - Date.now()); setTick(Date.now()) }
  function showError(error: unknown) {
    const detail = registrationError(error)
    setMessage(detail.message)
    for (const name of fieldNames) if (detail.fields[name]) form.setError(name, { message: detail.fields[name] })
    return detail
  }
  function rejectPhone() {
    phoneRejected.current = true
    form.setError('phone', { type: 'phoneInput', message: 'Số điện thoại không được quá 10 chữ số. Nội dung vừa nhập chưa được áp dụng.' })
  }
  async function send(data: RegistrationForm) {
    if (!begin('send')) return
    const email = normalizedEmail(data.email); const version = generation.current
    setMessage(''); setProof(null)
    try {
      const result = await registrationApi.send(data)
      if (version !== generation.current || email !== currentEmail.current) return
      serverClock(result.serverTime); setChallenge({ ...result, email }); setCode(''); setStep('otp')
    } catch (error) {
      if (version !== generation.current) return
      const detail = showError(error)
      setChallenge(null)
      // Manual retry stays available on validation/network errors; honor a server Retry-After.
      setRetryAt(detail.retryAfter > 0 ? Date.now() + offset + detail.retryAfter * 1000 : 0)
    } finally { end() }
  }
  async function continueDetails(data: RegistrationForm) {
    if (inFlight.current) return
    const email = normalizedEmail(data.email)
    const time = Date.now() + offset
    if ((proof?.email === email && Date.parse(proof.expiresAt) > time) || (challenge?.email === email && Date.parse(challenge.expiresAt) > time)) {
      setMessage(''); setStep('otp'); return
    }
    if (resendSeconds > 0) { setMessage(`Vui lòng chờ ${resendSeconds} giây trước khi gửi lại.`); return }
    await send(data)
  }
  async function resend() {
    if (inFlight.current || resendSeconds > 0) return
    await form.handleSubmit(send, () => { setStep('details'); setMessage('Vui lòng kiểm tra lại thông tin.') })()
  }
  async function confirmRegistration() {
    if (!begin('confirm')) return
    const version = generation.current
    setMessage('')
    try {
      const parsed = registrationSchema.safeParse(form.getValues())
      if (!parsed.success) { setStep('details'); await form.trigger(); return }
      const data = parsed.data
      let activeProof = proof
      if (!activeProof || activeProof.email !== normalizedEmail(data.email) || Date.parse(activeProof.expiresAt) <= Date.now() + offset) {
        setProof(null)
        if (!challenge || expirySeconds === 0) { setMessage('Mã OTP đã hết hạn. Vui lòng gửi lại.'); return }
        if (!/^[0-9]{6}$/.test(code)) { setMessage('Vui lòng nhập đủ 6 chữ số OTP.'); return }
        const verified = await registrationApi.verify(challenge.challengeId, code)
        if (version !== generation.current) return
        serverClock(verified.serverTime)
        activeProof = { ...verified, email: normalizedEmail(data.email) }
        setProof(activeProof); setCode('')
      }
      await registrationApi.register(data, activeProof.verificationToken)
      if (version !== generation.current) return
      setProof(null); setChallenge(null); setCode(''); form.reset(); setStep('complete')
    } catch (error) {
      if (version !== generation.current) return
      const detail = showError(error)
      if (detail.code === 'VERIFICATION_INVALID') setProof(null)
      if (Object.keys(detail.fields).length) setStep('details')
      // A valid proof survives retryable registration errors; never verify consumed OTP again.
    } finally { end() }
  }
  if (step === 'complete') return <section className="registration"><h1 ref={heading} tabIndex={-1}>Đăng ký thành công</h1><p role="status">Tài khoản của bạn đã được tạo và email đã được xác thực.</p><Link replace to={'/login' + location.search} state={location.state}>Tiếp tục đăng nhập</Link><p><Link to="/">Về trang chủ</Link></p></section>
  return <section className="registration">
    <Link to="/">← Cinema</Link>
    <p className="eyebrow">Bước {step === 'details' ? '1' : '2'} / 2</p>
    <h1 ref={heading} tabIndex={-1}>{step === 'details' ? 'Tạo tài khoản' : 'Xác thực email'}</h1>
    {step === 'details' ? <>
      <p>Nhập thông tin của bạn để tiếp tục. Tất cả các trường đều bắt buộc.</p>
      <form noValidate aria-busy={!!busy} onSubmit={event => { event.preventDefault(); if (!phoneRejected.current) void form.handleSubmit(continueDetails)(event) }}>
        <fieldset disabled={!!busy} className="registration-fields">
          {fieldNames.map(name => {
            const secret = name === 'password' || name === 'confirmPassword'
            const field = form.register(name)
            return <div className="form-field" key={name}>
              <label htmlFor={name}>{labels[name]}</label>
              <div className={secret ? 'password-input' : undefined}>
                <input id={name} required type={secret ? visible[name] ? 'text' : 'password' : name === 'dateOfBirth' ? 'date' : name === 'email' ? 'email' : name === 'phone' ? 'tel' : 'text'}
                  inputMode={name === 'phone' ? 'numeric' : undefined} maxLength={name === 'phone' ? 10 : undefined}
                  autoComplete={secret ? 'new-password' : name === 'fullName' ? 'name' : name === 'dateOfBirth' ? 'bday' : name === 'phone' ? 'tel' : 'email'}
                  max={name === 'dateOfBirth' ? vietnamToday() : undefined}
                  aria-invalid={!!form.formState.errors[name]} aria-describedby={`${name}-help${name === 'password' ? ' password-conditions' : ''}`}
                  {...field}
                  onChange={event => {
                    if (name === 'email') emailChanged(event.target.value)
                    if (name === 'phone') { phoneRejected.current = false; form.clearErrors('phone') }
                    void field.onChange(event)
                  }}
                  onKeyDown={name === 'phone' ? event => {
                    if (event.ctrlKey || event.metaKey || event.altKey || event.key.length !== 1) return
                    const input = event.currentTarget
                    if (input.value.length - ((input.selectionEnd || 0) - (input.selectionStart || 0)) + event.key.length > 10) { event.preventDefault(); rejectPhone() }
                  } : undefined}
                  onPaste={name === 'phone' ? event => {
                    const input = event.currentTarget
                    const pasted = event.clipboardData.getData('text')
                    const candidate = input.value.slice(0, input.selectionStart || 0) + pasted + input.value.slice(input.selectionEnd || 0)
                    event.preventDefault()
                    if (candidate.length > 10) { rejectPhone(); return }
                    phoneRejected.current = false; form.clearErrors('phone'); form.setValue('phone', candidate, { shouldValidate: true, shouldDirty: true })
                  } : undefined} />
                {secret && <button type="button" className="password-toggle" aria-controls={name} aria-pressed={visible[name]} aria-label={`${visible[name] ? 'Ẩn' : 'Hiện'} ${labels[name].toLowerCase()}`} onClick={() => setVisible(previous => ({ ...previous, [name]: !previous[name] }))}>{visible[name] ? 'Ẩn' : 'Hiện'}</button>}
              </div>
              <span id={`${name}-help`} className="field-error">{form.formState.errors[name]?.message}</span>
              {name === 'password' && <ul id="password-conditions" className="password-conditions" aria-label="Điều kiện mật khẩu">
                {([[conditions.length, '10–20 ký tự Unicode'], [conditions.letter, 'Có ít nhất một chữ cái'], [conditions.digit, 'Có ít nhất một chữ số'], [conditions.uncommon, 'Không thuộc danh sách mật khẩu phổ biến']] as const).map(([met, text]) => <li key={text} className={met ? 'condition-met' : undefined}>{met ? '✓ Đạt:' : '○ Chưa đạt:'} {text}</li>)}
              </ul>}
            </div>
          })}
        </fieldset>
        <p role="alert" className="field-error">{message}</p>
        <button className="primary" type="submit" disabled={!!busy}>{busy === 'send' ? 'Đang gửi mã…' : 'Tiếp tục'}</button>
      </form>
    </> : <>
      <p>Mã xác thực đã được gửi đến <strong className="recipient-email">{emailValue.toLowerCase()}</strong>. Kiểm tra cả thư rác.</p>
      <form aria-busy={!!busy} onSubmit={event => { event.preventDefault(); void confirmRegistration() }}>
        {validProof ? <p role="status">Email đã được xác thực. Bạn có thể tiếp tục tạo tài khoản mà không nhập lại mã.</p> : <>
          <label htmlFor="otp">Mã OTP gồm 6 chữ số</label>
          <div className="otp-control">
            <div className="otp-slots" aria-hidden="true">{Array.from({ length: 6 }, (_, index) => <span key={index}>{code[index] || ''}</span>)}</div>
            <input ref={otpInput} id="otp" className="otp-input" aria-describedby="otp-expiry" inputMode="numeric" autoComplete="one-time-code" value={code} disabled={!!busy} maxLength={6} pattern="[0-9]{6}" onChange={event => setCode(event.target.value.replace(/[^0-9]/g, '').slice(0, 6))} />
          </div>
          <p id="otp-expiry" role="status">{expirySeconds > 0 ? `Mã còn hiệu lực ${expirySeconds} giây.` : 'Mã OTP đã hết hạn hoặc không còn khả dụng. Vui lòng gửi lại.'}</p>
        </>}
        <p className="hint" role="status">{resendSeconds > 0 ? `Có thể gửi lại mã sau ${resendSeconds} giây.` : 'Bạn có thể yêu cầu mã mới.'}</p>
        <p role="alert" className="field-error">{message}</p>
        <div className="registration-actions">
          <button className="primary" type="submit" disabled={!!busy || (!validProof && (expirySeconds === 0 || !/^[0-9]{6}$/.test(code)))}>{busy === 'confirm' ? 'Đang xử lý…' : 'Xác nhận và đăng ký'}</button>
          <button type="button" disabled={!!busy || resendSeconds > 0} onClick={() => void resend()}>Gửi lại mã</button>
          <button type="button" disabled={!!busy} onClick={() => { setMessage(''); setStep('details') }}>Quay lại sửa thông tin</button>
        </div>
      </form>
    </>}
  </section>
}
