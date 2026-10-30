package com.ngtoan.cinema.application.auth;
import com.ngtoan.cinema.domain.entity.PasswordResetChallenge;
import java.time.LocalDateTime;
import java.util.*;
public interface ResetStore {
    void lockSends();
    List<PasswordResetChallenge> recent(String email,String ip,LocalDateTime since);
    void invalidate(String email);
    void insert(PasswordResetChallenge challenge);
    PasswordResetChallenge find(UUID id,boolean lock);
    PasswordResetChallenge proof(byte[] hash);
}
