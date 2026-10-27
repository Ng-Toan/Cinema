const key = (source: 'api' | 'demo') => `cinema.auth.last-email.${source}.v1`
let latest: Partial<Record<'api' | 'demo', string>> = {}
function valid(value: unknown): value is string {
  return typeof value === 'string' && value.length <= 254 && /^[^\s@]+@[^\s@]+$/.test(value)
}
export function rememberedEmail(source: 'api' | 'demo' = 'api'): string {
  try {
    const value = localStorage.getItem(key(source))
    if (valid(value)) return value
  } catch { /* Browser storage may be unavailable; keep the current tab usable. */ }
  return latest[source] ?? ''
}
export function rememberEmail(email: string, source: 'api' | 'demo' = 'api') {
  if (!valid(email)) return
  latest = { ...latest, [source]: email }
  try { localStorage.setItem(key(source), email) } catch { /* Remember in this tab only if persistence is denied. */ }
}
