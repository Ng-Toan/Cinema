package com.ngtoan.cinema.api.request;
import java.util.UUID;
// No generated toString containing the OTP.
public class VerifyRegistrationOtp {
    public UUID challengeId;
    public String code;
    public UUID challengeId() { return challengeId; }
    public String code() { return code; }
}
