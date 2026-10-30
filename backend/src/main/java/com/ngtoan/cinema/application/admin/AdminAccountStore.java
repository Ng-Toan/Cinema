package com.ngtoan.cinema.application.admin;
import com.ngtoan.cinema.domain.entity.*;
import java.util.List;
public interface AdminAccountStore {
    List<Account> search(AdminAccounts.Query query);
    long count(AdminAccounts.Query query);
    AuditRecord latest(long accountId);
    void audit(AuditRecord record);
}
