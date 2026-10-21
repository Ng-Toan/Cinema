import { z } from 'zod'

export const normalizedEmail = (email: string) => email.trim().toUpperCase()
const common = new Set(['password123456789', '123456789abcdefg', 'qwerty1234567890', '1234567890abcdef', 'passwordpassword1'])
export function vietnamToday() {
  return new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Ho_Chi_Minh', year: 'numeric', month: '2-digit', day: '2-digit' }).format(new Date())
}
export const registrationSchema = z.object({
  fullName: z.string().refine(v => !/[\p{Cc}\p{Cf}]/u.test(v), 'Họ tên không được chứa ký tự điều khiển.').transform(v => v.normalize('NFC').trim().replace(/[\p{Zs} ]+/gu, ' '))
    .refine(v => v.length >= 2 && v.length <= 100 && /^[\p{L}\p{M} '\u2019-]+$/u.test(v) && /\p{L}/u.test(v), 'Họ tên cần 2–100 ký tự, gồm chữ, khoảng trắng, dấu nháy hoặc gạch nối.'),
  email: z.string().trim().max(254, 'Email tối đa 254 ký tự.').pipe(z.email('Email không hợp lệ.')),
  phone: z.string().trim().refine(v => !v || /^0[35789][0-9]{8}$/.test(v), 'Số điện thoại cần 10 chữ số, bắt đầu 03/05/07/08/09.'),
  dateOfBirth: z.string().refine(v => /^\d{4}-\d{2}-\d{2}$/.test(v) && !Number.isNaN(Date.parse(v)) && new Date(v).toISOString().slice(0, 10) === v && v <= vietnamToday(), 'Ngày sinh hợp lệ và không ở tương lai.'),
  password: z.string().refine(v => [...v].length >= 15 && [...v].length <= 64 && /\p{L}/u.test(v) && /\p{Nd}/u.test(v) && !common.has(v.toLowerCase()), 'Mật khẩu cần 15–64 ký tự, có chữ và số, không quá phổ biến.'),
  confirmPassword: z.string(),
}).refine(v => v.password === v.confirmPassword, { message: 'Mật khẩu xác nhận chưa khớp.', path: ['confirmPassword'] })
export type RegistrationForm = z.input<typeof registrationSchema>
