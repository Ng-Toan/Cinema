package com.ngtoan.cinema.application.auth;

public class AuthFailure extends RuntimeException {
    public final int status;
    public final long retryAfter;
    public AuthFailure(int status) { this(status,0); }
    public AuthFailure(int status,long retryAfter) { super(status==429?"Vui lòng thử lại sau.":status==503?"Dịch vụ phiên tạm thời không khả dụng.":"Không thể xác thực. Vui lòng đăng nhập lại."); this.status=status;this.retryAfter=retryAfter; }
}
