package com.ngtoan.cinema;
import com.ngtoan.cinema.application.auth.*;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.security.SecureRandom;
import java.util.concurrent.atomic.AtomicReference;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;
class GoogleFlowTests {
    @Test void expiryCapacitySingleUseAndCancellationDuringValidation(){
        var time=new AtomicReference<>(Instant.EPOCH);Clock clock=new Clock(){public ZoneId getZone(){return ZoneOffset.UTC;}public Clock withZone(ZoneId zone){return this;}public Instant instant(){return time.get();}};
        AuthService auth=mock(AuthService.class);var flows=new GoogleFlows(clock,new SecureRandom(),auth,1);
        String id=flows.begin(null,null,"//hostile.test");var f=flows.find(id);assertThat(f.returnTo).isEqualTo("/");
        assertThatThrownBy(()->flows.begin(null,null,"/")).isInstanceOf(GoogleFailure.class);
        flows.authorize(f);flows.validating(f);flows.cancel(id);
        assertThatThrownBy(()->flows.verified(f,new GoogleIdentity("test","a@example.test",true,"An"))).isInstanceOf(GoogleFailure.class);
        assertThatThrownBy(()->flows.complete(id,null)).isInstanceOf(GoogleFailure.class);verify(auth,never()).googleLogin(any(),any());
        time.set(Instant.EPOCH.plusSeconds(300));assertThat(flows.find(id)).isNull();flows.begin(null,null,"/");
    }
    @Test void internalRedirectRejectsEncodedAndRecursiveDestinations(){for(String value:java.util.List.of("//example.test","/\\example.test","/%2fexample.test","/auth/google/callback","/login","/x\n"))assertThat(GoogleFlows.safeReturnTo(value)).isEqualTo("/");assertThat(GoogleFlows.safeReturnTo("/orders?tab=all")).isEqualTo("/orders?tab=all");}
    @Test void optionalGoogleConfigurationHasNoDefaultCredentialAndFailsWithNamesOnly(){
        var settings=new com.ngtoan.cinema.infrastructure.security.google.GoogleSettings();settings.validate();settings.setEnabled(true);
        assertThatThrownBy(settings::validate).hasMessage("Missing CINEMA_GOOGLE_CLIENT_ID");settings.setClientId("test-only-client");
        assertThatThrownBy(settings::validate).hasMessage("Missing CINEMA_GOOGLE_CLIENT_SECRET");settings.setClientSecret("test-only-not-real");settings.setBackendOrigin("https://untrusted.example/path");
        assertThatThrownBy(settings::validate).hasMessage("Invalid CINEMA_GOOGLE_BACKEND_ORIGIN");
    }}
