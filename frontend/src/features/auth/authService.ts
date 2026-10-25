import { dataSource, mockSettings } from '../../shared/data/config'
import { setDemoSession } from './demoSession'
type Recovery = { expiresAt: number; resendAt: number; verified: boolean; attempts: number }
const key = 'cinema.demo.recovery.v1'
let recoveryMemory: Recovery | null = null
let recoveryMemoryOnly = false
export function getDemoRecovery(): Recovery | null {
  if (dataSource !== 'mock') return null
  if (recoveryMemoryOnly) return recoveryMemory
  try {
    const raw = sessionStorage.getItem(key)
    const value = raw ? JSON.parse(raw) : null
    if (value === null) recoveryMemory = null
    else if (Number.isFinite(value.expiresAt) && Number.isFinite(value.resendAt) && typeof value.verified === 'boolean' && Number.isInteger(value.attempts) && value.attempts >= 0 && value.attempts <= 5) recoveryMemory = value
    else recoveryMemory = null
  } catch { recoveryMemoryOnly = true }
  return recoveryMemory
}
function save(recovery: Recovery) { recoveryMemory = recovery; try { sessionStorage.setItem(key, JSON.stringify(recovery)) } catch { recoveryMemoryOnly = true } }
async function simulate() {
  if (dataSource !== 'mock') throw new Error('Kết nối đăng nhập API chưa được cấu hình. Chế độ API không tự chuyển sang demo.')
  await new Promise(resolve => setTimeout(resolve, mockSettings.delay))
  if (mockSettings.scenario === 'auth-error') throw new Error('Không thể xử lý yêu cầu lúc này. Vui lòng thử lại.')
}
export const authService = {
  async login(data: { email: string; password: string }) {
    await simulate()
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(data.email) || data.password.length < 8) throw new Error('Kiểm tra email và mật khẩu demo (tối thiểu 8 ký tự).')
    // No token, role, email or password is persisted. No protected HTTP request.
    return { kind: 'demo' as const }
  },
  async requestReset(email: string) {
    await simulate()
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) throw new Error('Vui lòng nhập email hợp lệ.')
    const previous = getDemoRecovery()
    if (previous && previous.resendAt > Date.now()) throw new Error('Vui lòng chờ trước khi gửi lại mã demo.')
    const now = Date.now()
    save({ expiresAt: now + (mockSettings.scenario === 'otp-expired' ? -1 : 300000), resendAt: now + 60000, verified: false, attempts: 0 })
  },
  async verifyReset(code: string) {
    await simulate()
    const recovery = getDemoRecovery()
    if (!recovery || recovery.expiresAt <= Date.now()) throw new Error('Mã demo đã hết hạn. Vui lòng yêu cầu mã mới.')
    if (recovery.attempts >= 5) throw new Error('Bạn đã nhập sai quá nhiều lần. Vui lòng yêu cầu mã mới sau thời gian chờ.')
    if (code !== '123456') { save({ ...recovery, attempts: recovery.attempts + 1 }); throw new Error('Mã OTP demo không đúng. Mã minh họa là 123456.') }
    save({ ...recovery, verified: true })
  },
  async resetPassword(password: string, confirm: string) {
    await simulate()
    const recovery = getDemoRecovery()
    if (!recovery?.verified || recovery.expiresAt <= Date.now()) throw new Error('Xác minh demo đã hết hạn. Vui lòng yêu cầu mã mới.')
    if (password.length < 8 || password !== confirm) throw new Error('Mật khẩu cần ít nhất 8 ký tự và xác nhận phải trùng khớp.')
    recoveryMemory = null
    try { sessionStorage.removeItem(key) } catch { recoveryMemoryOnly = true }
    setDemoSession(false)
    // The demonstration consumes only its metadata. No password is saved or changed.
  },
}
