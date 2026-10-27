package com.ngtoan.cinema.application.auth;

public class GoogleFailure extends RuntimeException {
    public final String code;
    public GoogleFailure(String code) { super("Không thể đăng nhập Google. Dùng phương thức đăng nhập hiện có hoặc thử lại.");this.code=code; }
}
