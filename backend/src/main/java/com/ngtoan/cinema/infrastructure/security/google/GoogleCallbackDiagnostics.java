package com.ngtoan.cinema.infrastructure.security.google;

import com.ngtoan.cinema.application.auth.*;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;

/** Only fixed enums may reach logs/redirects. Never include exception text, claims or request data. */
public final class GoogleCallbackDiagnostics {
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger(GoogleCallbackDiagnostics.class);
    public enum Code { STARTED, AUTHORIZING, VERIFIED, COMPLETED, PASSWORD_SET, COOKIE_MISSING, FLOW_UNAVAILABLE,
        REQUEST_UNAVAILABLE, STATE_MISMATCH, FLOW_PHASE_INVALID, SUBJECT_MISMATCH, SECURITY_VERSION_CHANGED, SESSION_INVALID,
        NONCE_INVALID, ID_TOKEN_INVALID, TOKEN_EXCHANGE_FAILED, PROVIDER_CANCELLED, PROVIDER_FAILED, CALLBACK_FAILED, GOOGLE_VERIFICATION_EXPIRED }
    public enum Stage { START, AUTHORIZATION, CALLBACK, COMPLETE, SETUP }
    private GoogleCallbackDiagnostics() {}
    public static Code classify(Throwable error){
        if(error instanceof AuthFailure)return Code.SESSION_INVALID;
        if(error instanceof GoogleFailure f)return switch(f.code){
            case "google_verification_expired"->Code.GOOGLE_VERIFICATION_EXPIRED;
            case "subject_mismatch"->Code.SUBJECT_MISMATCH;
            case "security_version_changed"->Code.SECURITY_VERSION_CHANGED;
            case "expired"->Code.FLOW_PHASE_INVALID;
            case "session_changed"->Code.SESSION_INVALID;
            default->Code.CALLBACK_FAILED;
        };
        if(error instanceof OAuth2AuthenticationException e)return switch(e.getError().getErrorCode()){
            case "invalid_nonce"->Code.NONCE_INVALID;
            case "invalid_id_token"->Code.ID_TOKEN_INVALID;
            case "invalid_token_response","invalid_grant"->Code.TOKEN_EXCHANGE_FAILED;
            case "access_denied"->Code.PROVIDER_CANCELLED;
            default->Code.PROVIDER_FAILED;
        };
        return Code.CALLBACK_FAILED;
    }
    public static void event(Stage stage,Code code,GoogleFlows.Flow flow){
        LOG.info("Google flow stage={} code={} purpose={}",stage,code,flow==null?"UNKNOWN":flow.purpose.name());
    }
    public static String failurePath(GoogleFlows flows,GoogleFlows.Flow flow,Code code){
        String result=flows.returnPath(flow,code==Code.PROVIDER_CANCELLED?"cancelled":"failed");
        return flow!=null&&flow.purpose!=AccountSecurity.Purpose.LOGIN?result+"&google_error="+code.name():result;
    }
}
