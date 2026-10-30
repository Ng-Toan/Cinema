package com.ngtoan.cinema;
import com.ngtoan.cinema.infrastructure.security.google.GoogleCallbackDiagnostics;
import com.ngtoan.cinema.application.auth.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class GoogleCallbackDiagnosticsTests {
    @Test void logsOnlyAllowlistedEnumsNeverExceptionOrRequestContent(){
        var logger=(ch.qos.logback.classic.Logger)org.slf4j.LoggerFactory.getLogger(GoogleCallbackDiagnostics.class);
        var appender=new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();appender.start();logger.addAppender(appender);
        try{
            var code=GoogleCallbackDiagnostics.classify(new RuntimeException("private-provider-payload-fake"));
            GoogleCallbackDiagnostics.event(GoogleCallbackDiagnostics.Stage.CALLBACK,code,null);
            assertThat(appender.list).hasSize(1);assertThat(appender.list.getFirst().getFormattedMessage()).isEqualTo("Google flow stage=CALLBACK code=CALLBACK_FAILED purpose=UNKNOWN");
            assertThat(appender.list.getFirst().getThrowableProxy()).isNull();
            assertThat(GoogleCallbackDiagnostics.classify(new GoogleFailure("google_verification_expired"))).isEqualTo(GoogleCallbackDiagnostics.Code.GOOGLE_VERIFICATION_EXPIRED);
            assertThat(GoogleCallbackDiagnostics.classify(new GoogleFailure("subject_mismatch"))).isEqualTo(GoogleCallbackDiagnostics.Code.SUBJECT_MISMATCH);
            assertThat(GoogleCallbackDiagnostics.classify(new GoogleFailure("arbitrary-untrusted-string"))).isEqualTo(GoogleCallbackDiagnostics.Code.CALLBACK_FAILED);
        }finally{logger.detachAppender(appender);appender.stop();}
    }
}
