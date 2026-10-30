let pending: Promise<typeof import('../admin/AdminPage')> | undefined
export function loadAdminPage() {
  return pending ??= import('../admin/AdminPage').catch(error => { pending = undefined; throw error })
}
