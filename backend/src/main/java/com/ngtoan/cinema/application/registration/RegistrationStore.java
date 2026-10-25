package com.ngtoan.cinema.application.registration;

import com.ngtoan.cinema.domain.entity.*;
import java.time.LocalDateTime;
import java.util.*;

/** All methods run in the use case's short database transaction. */
public interface RegistrationStore {
    void lockSends();
    boolean emailExists(String normalizedEmail);
    List<RegistrationChallenge> recentEmail(String email, LocalDateTime since);
    List<RegistrationChallenge> recentIp(String ip, LocalDateTime since);
    void invalidate(String email, LocalDateTime now);
    void insert(RegistrationChallenge challenge);
    RegistrationChallenge lock(UUID id);
    RegistrationChallenge lockToken(byte[] hash);
    Account create(Account account);
}
