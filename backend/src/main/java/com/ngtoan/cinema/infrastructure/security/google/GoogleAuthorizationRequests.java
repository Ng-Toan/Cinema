package com.ngtoan.cinema.infrastructure.security.google;

import com.ngtoan.cinema.application.auth.*;
import com.ngtoan.cinema.infrastructure.security.SessionCookies;
import jakarta.servlet.http.*;
import org.springframework.stereotype.Component;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import java.util.*;

@Component
public class GoogleAuthorizationRequests implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {
    public static final String FLOW_ATTRIBUTE=GoogleAuthorizationRequests.class.getName()+".flow";
    public static final String FAILURE_ATTRIBUTE=GoogleAuthorizationRequests.class.getName()+".failure";
    private final GoogleFlows flows;
    private final Map<GoogleFlows.Flow,OAuth2AuthorizationRequest> requests=new HashMap<>();
    public GoogleAuthorizationRequests(GoogleFlows flows){this.flows=flows;}
    public boolean prepared(HttpServletRequest request){return flows.ready(flows.find(SessionCookies.flowId(request)));}
    private void clean(){requests.keySet().removeIf(f->!flows.live(f));}
    public OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request){
        var f=flows.find(SessionCookies.flowId(request));
        synchronized(requests){clean();var authorization=requests.get(f);return authorization!=null&&Objects.equals(authorization.getState(),request.getParameter("state"))?authorization:null;}
    }
    public void saveAuthorizationRequest(OAuth2AuthorizationRequest authorization,HttpServletRequest request,HttpServletResponse response){
        var f=flows.find(SessionCookies.flowId(request));if(f==null)throw new GoogleFailure("expired");
        if(authorization==null){synchronized(requests){requests.remove(f);}return;}
        flows.authorize(f);GoogleCallbackDiagnostics.event(GoogleCallbackDiagnostics.Stage.AUTHORIZATION,GoogleCallbackDiagnostics.Code.AUTHORIZING,f);synchronized(requests){clean();requests.put(f,authorization);}
    }
    public OAuth2AuthorizationRequest removeAuthorizationRequest(HttpServletRequest request,HttpServletResponse response){
        var f=flows.find(SessionCookies.flowId(request));
        synchronized(requests){
            clean();var authorization=requests.get(f);
            if(f==null){request.setAttribute(FAILURE_ATTRIBUTE,SessionCookies.flowId(request)==null?GoogleCallbackDiagnostics.Code.COOKIE_MISSING:GoogleCallbackDiagnostics.Code.FLOW_UNAVAILABLE);return null;}
            if(authorization==null){request.setAttribute(FAILURE_ATTRIBUTE,GoogleCallbackDiagnostics.Code.REQUEST_UNAVAILABLE);return null;}
            if(!Objects.equals(authorization.getState(),request.getParameter("state"))){request.setAttribute(FAILURE_ATTRIBUTE,GoogleCallbackDiagnostics.Code.STATE_MISMATCH);return null;}
            requests.remove(f);
            try{flows.validating(f);}catch(GoogleFailure e){request.setAttribute(FAILURE_ATTRIBUTE,GoogleCallbackDiagnostics.Code.FLOW_PHASE_INVALID);return null;}
            request.setAttribute(FLOW_ATTRIBUTE,f);return authorization;
        }
    }
}
