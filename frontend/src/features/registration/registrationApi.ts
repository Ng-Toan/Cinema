import { apiClient } from '../../shared/api/client'
import type { RegistrationForm } from './registrationSchema'
import axios from 'axios'

export type Challenge = { challengeId: string; expiresAt: string; resendAt: string; serverTime: string }
export type Proof = { verificationToken: string; expiresAt: string; serverTime: string }
export const registrationApi = {
  send: async (email: string) => (await apiClient.post<Challenge>('/api/auth/registration/otp', { email })).data,
  verify: async (challengeId: string, code: string) => (await apiClient.post<Proof>('/api/auth/registration/otp/verify', { challengeId, code })).data,
  register: async (data: RegistrationForm, verificationToken: string) => (await apiClient.post<{ fullName: string }>('/api/auth/register', { ...data, phone: data.phone || null, verificationToken })).data,
}
export function registrationError(error: unknown): { message: string; fields: Record<string, string>; retryAfter: number; code?: string } {
  if (axios.isAxiosError(error)) {
    const data = error.response?.data as { message?: string; fields?: Record<string, string>; code?: string } | undefined
    return { message: data?.message || 'Không kết nối được máy chủ. Thông tin trên form vẫn được giữ; vui lòng thử lại.', fields: data?.fields || {}, code: data?.code, retryAfter: Number(error.response?.headers['retry-after']) || 0 }
  }
  return { message: 'Chưa thể xử lý yêu cầu. Vui lòng thử lại.', fields: {}, retryAfter: 0 }
}
