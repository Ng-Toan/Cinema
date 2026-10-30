package com.ngtoan.cinema.infrastructure.security.google;

import com.ngtoan.cinema.application.auth.*;
import com.ngtoan.cinema.application.registration.RegistrationPolicy;
import com.ngtoan.cinema.infrastructure.security.SessionCookies;
import jakarta.servlet.http.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.NullSecurityContextRepository;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.savedrequest.NullRequestCache;
import org.springframework.security.oauth2.client.registration.*;
import org.springframework.security.oauth2.client.web.*;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.oidc.authentication.*;
import org.springframework.security.oauth2.client.endpoint.*;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.core.converter.ClaimTypeConverter;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.*;
import java.time.*;
import java.util.*;

@Configuration @ConditionalOnProperty(name="cinema.google.enabled",havingValue="true")
public class GoogleOidcConfiguration {
    @Bean ClientRegistrationRepository googleClients(GoogleSettings settings){
        settings.validate();
        var google=ClientRegistration.withRegistrationId("google").clientId(settings.getClientId()).clientSecret(settings.getClientSecret())
            .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST).authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
            .redirectUri(settings.getBackendOrigin()+"/login/oauth2/code/google").scope("openid","email","profile")
            .authorizationUri("https://accounts.google.com/o/oauth2/v2/auth").tokenUri("https://oauth2.googleapis.com/token")
            .jwkSetUri("https://www.googleapis.com/oauth2/v3/certs").issuerUri("https://accounts.google.com").userNameAttributeName("sub").clientName("Google").build();
        return new InMemoryClientRegistrationRepository(google);
    }
    private static SimpleClientHttpRequestFactory transport(){var f=new SimpleClientHttpRequestFactory();f.setConnectTimeout(5000);f.setReadTimeout(5000);return f;}
    @Bean JwtDecoderFactory<ClientRegistration> googleIdTokenDecoder(Clock clock){
        Map<String,JwtDecoder> decoders=new java.util.concurrent.ConcurrentHashMap<>();
        return registration->decoders.computeIfAbsent(registration.getRegistrationId(),key->{
            var decoder=NimbusJwtDecoder.withJwkSetUri(registration.getProviderDetails().getJwkSetUri()).jwsAlgorithm(SignatureAlgorithm.RS256).restOperations(new RestTemplate(transport())).build();
            decoder.setClaimSetConverter(new ClaimTypeConverter(OidcIdTokenDecoderFactory.createDefaultClaimTypeConverters()));
            var validator=new OidcIdTokenValidator(registration);validator.setClock(clock);validator.setClockSkew(Duration.ofSeconds(30));decoder.setJwtValidator(validator);return decoder;
        });
    }
    @Bean @Order(1) SecurityFilterChain googleSecurity(HttpSecurity http,ClientRegistrationRepository clients,GoogleAuthorizationRequests requests,
            GoogleFlows flows,SessionCookies cookies,RegistrationPolicy policy) throws Exception {
        var defaults=new DefaultOAuth2AuthorizationRequestResolver(clients,"/oauth2/authorization");
        defaults.setAuthorizationRequestCustomizer(OAuth2AuthorizationRequestCustomizers.withPkce().andThen(b->b.additionalParameters(p->p.put("prompt","select_account"))));
        OAuth2AuthorizationRequestResolver resolver=new OAuth2AuthorizationRequestResolver(){
            public org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest resolve(HttpServletRequest r){return requests.prepared(r)?defaults.resolve(r):null;}
            public org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest resolve(HttpServletRequest r,String id){return requests.prepared(r)&&"google".equals(id)?defaults.resolve(r,id):null;}
        };
        var users=new OidcUserService();users.setRetrieveUserInfo(r->false);
        var tokens=new RestClientAuthorizationCodeTokenResponseClient();tokens.setRestClient(RestClient.builder().requestFactory(transport())
            .messageConverters(c->{c.clear();c.add(new org.springframework.http.converter.FormHttpMessageConverter());c.add(new org.springframework.security.oauth2.core.http.converter.OAuth2AccessTokenResponseHttpMessageConverter());})
            .defaultStatusHandler(new org.springframework.security.oauth2.client.http.OAuth2ErrorResponseErrorHandler()).build());
        OAuth2AuthorizedClientRepository discard=new OAuth2AuthorizedClientRepository(){
            public <T extends org.springframework.security.oauth2.client.OAuth2AuthorizedClient> T loadAuthorizedClient(String id,org.springframework.security.core.Authentication a,HttpServletRequest r){return null;}
            public void saveAuthorizedClient(org.springframework.security.oauth2.client.OAuth2AuthorizedClient c,org.springframework.security.core.Authentication a,HttpServletRequest r,HttpServletResponse s){}
            public void removeAuthorizedClient(String id,org.springframework.security.core.Authentication a,HttpServletRequest r,HttpServletResponse s){}
        };
        return http.securityMatcher("/oauth2/**","/login/oauth2/**")
            .authorizeHttpRequests(a->a.anyRequest().permitAll())
            .sessionManagement(s->s.sessionCreationPolicy(org.springframework.security.config.http.SessionCreationPolicy.STATELESS))
            .securityContext(s->s.securityContextRepository(new NullSecurityContextRepository())).requestCache(c->c.requestCache(new NullRequestCache()))
            .oauth2Login(o->o.loginPage(policy.getFrontendOrigin()+"/login").clientRegistrationRepository(clients).authorizedClientRepository(discard)
                .authorizationEndpoint(a->a.authorizationRequestResolver(resolver).authorizationRequestRepository(requests))
                .tokenEndpoint(t->t.accessTokenResponseClient(tokens)).userInfoEndpoint(u->u.oidcUserService(users))
                .successHandler((req,res,authentication)->{
                    var f=(GoogleFlows.Flow)req.getAttribute(GoogleAuthorizationRequests.FLOW_ATTRIBUTE);
                    try{
                        var user=(OidcUser)authentication.getPrincipal();
                        flows.verified(f,new GoogleIdentity(user.getSubject(),user.getEmail(),Boolean.TRUE.equals(user.getEmailVerified()),user.getFullName(),user.getPicture(),user.getAuthenticatedAt()));
                        GoogleCallbackDiagnostics.event(GoogleCallbackDiagnostics.Stage.CALLBACK,GoogleCallbackDiagnostics.Code.VERIFIED,f);
                        redirect(res,policy.getFrontendOrigin()+flows.returnPath(f,"complete"));
                    }catch(Exception e){var code=GoogleCallbackDiagnostics.classify(e);GoogleCallbackDiagnostics.event(GoogleCallbackDiagnostics.Stage.CALLBACK,code,f);flows.fail(f);res.addHeader("Set-Cookie",cookies.flow("",true));redirect(res,policy.getFrontendOrigin()+GoogleCallbackDiagnostics.failurePath(flows,f,code));}
                    finally{SecurityContextHolder.clearContext();}
                })
                .failureHandler((req,res,error)->{
                    var f=(GoogleFlows.Flow)req.getAttribute(GoogleAuthorizationRequests.FLOW_ATTRIBUTE);
                    var context=f!=null?f:flows.find(SessionCookies.flowId(req));
                    var failure=req.getAttribute(GoogleAuthorizationRequests.FAILURE_ATTRIBUTE);
                    var code=failure instanceof GoogleCallbackDiagnostics.Code c?c:GoogleCallbackDiagnostics.classify(error);
                    GoogleCallbackDiagnostics.event(GoogleCallbackDiagnostics.Stage.CALLBACK,code,context);flows.fail(f);
                    if(f!=null)res.addHeader("Set-Cookie",cookies.flow("",true));SecurityContextHolder.clearContext();
                    redirect(res,policy.getFrontendOrigin()+GoogleCallbackDiagnostics.failurePath(flows,context,code));
                }))
            .exceptionHandling(e->e.authenticationEntryPoint((r,s,x)->s.setStatus(401))).build();
    }
    private static void redirect(HttpServletResponse response,String location)throws java.io.IOException{response.setHeader("Cache-Control","no-store");response.setHeader("Referrer-Policy","no-referrer");response.sendRedirect(location);}
}

