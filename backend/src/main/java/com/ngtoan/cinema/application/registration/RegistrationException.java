package com.ngtoan.cinema.application.registration;

import java.util.Map;

public class RegistrationException extends RuntimeException {
    public final String code;
    public final int status;
    public final long retryAfter;
    public final Map<String,String> fields;
    public RegistrationException(String code, String message, int status) { this(code,message,status,0,Map.of()); }
    public RegistrationException(String code, String message, int status, long retryAfter, Map<String,String> fields) {
        super(message); this.code=code; this.status=status; this.retryAfter=retryAfter; this.fields=fields;
    }
    public static RegistrationException invalid(Map<String,String> fields) {
        return new RegistrationException("VALIDATION", "Vui lòng kiểm tra thông tin.",400,0,fields);
    }
}
