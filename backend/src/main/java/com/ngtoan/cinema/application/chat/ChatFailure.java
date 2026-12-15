package com.ngtoan.cinema.application.chat;

public class ChatFailure extends RuntimeException {
    public final int status;
    public final String code;
    public final long retryAfterSeconds;

    public ChatFailure(int status, String code, String message) {
        this(status, code, message, 0);
    }

    public ChatFailure(int status, String code, String message, long retryAfterSeconds) {
        super(message);
        this.status = status;
        this.code = code;
        this.retryAfterSeconds = retryAfterSeconds;
    }
}
