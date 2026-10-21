package com.ngtoan.cinema.application.registration;

public interface RegistrationEmail {
    void send(String email, String code, int validitySeconds);
}
