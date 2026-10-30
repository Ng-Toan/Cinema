import { apiClient } from '../../../shared/api/client'
import { authenticatedPost } from '../../auth/realSession'
export type AdminAccount = {
  accountId: string; fullName: string; email: string; phone: string | null; dateOfBirth: string | null;
  avatarUrl: string | null; role: 'ADMIN' | 'CUSTOMER'; status: 'ACTIVE' | 'LOCKED' | 'PENDING_VERIFICATION';
  emailVerified: boolean; hasPassword: boolean; googleLinked: boolean; createdAt: string; updatedAt: string;
  revision: string; lastStatusChange: { action: string; reason: string; occurredAt: string } | null;
}
export type AccountQuery = { keyword: string; role: string; status: string; page: number; size: number; sort: string }
export const adminAccountsApi = {
  async list(query: AccountQuery, signal?: AbortSignal) {
    const params = { ...query, role: query.role || undefined, status: query.status || undefined }
    return (await apiClient.get<{ items: AdminAccount[]; total: number; page: number; size: number }>('/api/admin/accounts', { params, signal, timeout: 15000 })).data
  },
  async detail(id: string, signal?: AbortSignal) {
    return (await apiClient.get<AdminAccount>('/api/admin/accounts/' + encodeURIComponent(id), { signal, timeout: 15000 })).data
  },
  async change(account: AdminAccount, reason: string) {
    // Never replay a mutation after a 401 or an ambiguous network response.
    return authenticatedPost<AdminAccount>('/api/admin/accounts/' + encodeURIComponent(account.accountId) + (account.status === 'ACTIVE' ? '/lock' : '/unlock'), { reason: reason.trim(), expectedState: account.status, revision: account.revision })
  },
}
