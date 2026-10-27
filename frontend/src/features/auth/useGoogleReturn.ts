import { useCallback, useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import axios from 'axios'
import { cancelGoogle, completeGoogle, googleReturnOutcome, settleGoogleReturnFailure } from './realSession'

export function useGoogleReturn(enabled: boolean) {
  const navigate = useNavigate(), mounted = useRef(false), started = useRef(false)
  const [outcome] = useState(() => enabled ? googleReturnOutcome() : null)
  const [pending, setPending] = useState(outcome === 'complete')
  const [message, setMessage] = useState(outcome === 'cancelled' ? 'Bạn đã hủy đăng nhập Google.' : outcome === 'failed' ? 'Không thể xác minh Google. Vui lòng thử lại hoặc dùng email và mật khẩu.' : '')
  const [needsName, setNeedsName] = useState(false), [retryable, setRetryable] = useState(false)
  const finish = useCallback(async (fullName?: string) => {
    setPending(true); setMessage(''); setRetryable(false)
    let completed = false
    try {
      const target = await completeGoogle(fullName)
      completed = true
      if (mounted.current) navigate(target, { replace: true })
    } catch (error) {
      settleGoogleReturnFailure()
      if (!mounted.current) return
      const code = axios.isAxiosError(error) ? error.response?.data?.code : undefined
      if (code === 'profile_required') { setNeedsName(true); setMessage('Google chưa cung cấp tên hợp lệ. Vui lòng bổ sung tên để tạo tài khoản.') }
      else if (code === 'existing_account') { setNeedsName(false); setMessage('Email này đã có tài khoản. Hãy dùng phương thức đăng nhập hiện có; liên kết Google chưa được hỗ trợ.'); void cancelGoogle().catch(() => { /* the grant also expires on the server */ }) }
      else {
        const temporary = axios.isAxiosError(error) && (!error.response || error.response.status >= 500)
        setRetryable(temporary); setNeedsName(false)
        setMessage(temporary ? 'Chưa thể hoàn tất Google do kết nối hoặc dịch vụ. Bạn có thể thử lại.' : 'Phiên Google đã hết hạn hoặc thay đổi. Vui lòng bắt đầu đăng nhập lại.')
        if (!temporary) void cancelGoogle().catch(() => { /* the grant also expires on the server */ })
      }
    } finally { if (mounted.current && !completed) setPending(false) }
  }, [navigate])
  const dismiss = useCallback(async () => {
    await cancelGoogle().catch(() => { /* no credential is restored on a cancellation error */ })
    if (mounted.current) { setNeedsName(false); setMessage(''); setRetryable(false) }
  }, [])
  useEffect(() => {
    mounted.current = true
    if (outcome && !started.current) {
      started.current = true
      const url = new URL(window.location.href); url.searchParams.delete('google')
      window.history.replaceState(window.history.state, '', url.pathname + url.search + url.hash)
      if (outcome === 'complete') void Promise.resolve().then(() => finish())
      else void cancelGoogle().catch(() => { /* use the inline feedback already initialized above */ }).finally(settleGoogleReturnFailure)
    }
    return () => { mounted.current = false }
  }, [outcome, finish])
  return { pending, message, needsName, retryable, finish, dismiss }
}


