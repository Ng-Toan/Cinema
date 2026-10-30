package com.ngtoan.cinema.application.auth;

import com.ngtoan.cinema.domain.entity.*;
import java.util.UUID;

public interface AuthStore {
    Account email(String email);
    Account google(String subject);
    void lockGoogle(String subject,String email);
    Account createAccount(Account account);
    Account account(long id, boolean lock);
    AuthSession token(byte[] hash);
    void lockFamily(UUID family);
    AuthSession active(UUID family, long account);
    void insert(AuthSession session);
    void flush();
    void revoke(UUID family, java.time.LocalDateTime now);
    void revokeAccount(long account,java.time.LocalDateTime now);
    void reload(Account account);
    void reloadSession(AuthSession session);
    boolean moderatedSince(long account,java.time.LocalDateTime since);
}
