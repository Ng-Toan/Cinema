export function safeReturnTo(value: string | null): string {
  if (!value || value.length > 4096) return '/'
  try {
    const decoded = decodeURIComponent(value)
    if (!decoded.startsWith('/') || decoded.startsWith('//') || [...decoded].some(char => char === '\\' || char.charCodeAt(0) < 32 || char.charCodeAt(0) === 127)) return '/'
    return /^\/(login|register|forgot-password|reset-password)([/?#]|$)/.test(decoded) ? '/' : value
  } catch { return '/' }
}

export function loginDestination(role: 'CUSTOMER' | 'ADMIN', requested: string): string {
  if (role === 'ADMIN') return '/admin'
  const target = safeReturnTo(requested)
  return /^\/admin([/?#]|$)/.test(target) ? '/' : target
}
