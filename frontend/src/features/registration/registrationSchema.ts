import { z } from 'zod'

export const normalizedEmail = (email: string) => email.trim().toUpperCase()
const common = new Set(['password123456789', '123456789abcdefg', 'qwerty1234567890', '1234567890abcdef', 'passwordpassword1'])
export function vietnamToday(now = new Date()) {
  return new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Ho_Chi_Minh', year: 'numeric', month: '2-digit', day: '2-digit' }).format(now)
}
// Match LocalDate.plusYears: 29/2 has its anniversary on 28/2 in a non-leap year.
export function thirteenthBirthday(value: string) {
  const [year, month, day] = value.split('-').map(Number)
  const anniversaryYear = year + 13
  const lastDay = new Date(Date.UTC(anniversaryYear, month, 0)).getUTCDate()
  return `${anniversaryYear.toString().padStart(4, '0')}-${month.toString().padStart(2, '0')}-${Math.min(day, lastDay).toString().padStart(2, '0')}`
}
function validDate(value: string) {
  return /^\d{4}-\d{2}-\d{2}$/.test(value) && !Number.isNaN(Date.parse(value)) && new Date(value).toISOString().slice(0, 10) === value
}
export function passwordConditions(value: string) {
  return { length: [...value].length >= 10 && [...value].length <= 20, letter: /\p{L}/u.test(value), digit: /\p{Nd}/u.test(value), uncommon: !common.has(value.toLowerCase()) }
}
export const createRegistrationSchema = (today: () => string = vietnamToday) => z.object({
  fullName: z.string().refine(v => !/[\p{Cc}\p{Cf}]/u.test(v), 'Họ tên không được chứa ký tự điều khiển.').transform(v => v.normalize('NFC').trim().replace(/[\p{Zs} ]+/gu, ' '))
    .refine(v => v.length >= 2 && v.length <= 100 && /^[\p{L}\p{M} '\u2019-]+$/u.test(v) && /\p{L}/u.test(v), 'Họ tên cần 2–100 ký tự, gồm chữ, khoảng trắng, dấu nháy hoặc gạch nối.'),
  email: z.string().trim().max(254, 'Email tối đa 254 ký tự.').pipe(z.email('Email không hợp lệ.')),
  phone: z.string().trim().regex(/^0[35789][0-9]{8}$/, 'Số điện thoại bắt buộc, cần 10 chữ số, bắt đầu 03/05/07/08/09.'),
  dateOfBirth: z.string().refine(v => validDate(v) && v <= today(), 'Ngày sinh hợp lệ và không ở tương lai.')
    .refine(v => !validDate(v) || v > today() || thirteenthBirthday(v) <= today(), 'Bạn cần đủ 13 tuổi để tạo tài khoản.'),
  password: z.string().refine(v => Object.values(passwordConditions(v)).every(Boolean), 'Mật khẩu cần 10–20 ký tự, có chữ và số, không quá phổ biến.'),
  confirmPassword: z.string().min(1, 'Vui lòng xác nhận mật khẩu.'),
}).refine(v => v.password === v.confirmPassword, { message: 'Mật khẩu xác nhận chưa khớp.', path: ['confirmPassword'] })
export const registrationSchema = createRegistrationSchema()
export type RegistrationForm = z.input<typeof registrationSchema>
