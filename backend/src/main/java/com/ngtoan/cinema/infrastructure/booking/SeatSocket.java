package com.ngtoan.cinema.infrastructure.booking;

import com.ngtoan.cinema.application.booking.SeatHolds;
import com.ngtoan.cinema.application.registration.RegistrationPolicy;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.socket.config.annotation.*;

@Configuration
@EnableWebSocketMessageBroker
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class SeatSocket implements WebSocketMessageBrokerConfigurer {
    private final RegistrationPolicy policy;
    private final org.springframework.security.oauth2.jwt.JwtDecoder decoder;
    private final com.ngtoan.cinema.application.auth.AuthService auth;
    private final java.time.Clock clock;
    private final java.util.concurrent.ConcurrentHashMap<String,Identity> identities=new java.util.concurrent.ConcurrentHashMap<>();
    public record Identity(long account,java.util.UUID family,java.time.Instant expires) implements java.security.Principal {public String getName(){return Long.toString(account);}}
    public SeatSocket(RegistrationPolicy policy,org.springframework.security.oauth2.jwt.JwtDecoder decoder,com.ngtoan.cinema.application.auth.AuthService auth,java.time.Clock clock) { this.policy=policy;this.decoder=decoder;this.auth=auth;this.clock=clock; }
    private boolean valid(Identity id){try{if(id==null||!id.expires().isAfter(clock.instant()))return false;auth.current(id.account(),id.family());return true;}catch(RuntimeException e){return false;}}
    public Message<?> authorize(Message<?> message){
        var frame=MessageHeaderAccessor.getAccessor(message,StompHeaderAccessor.class);if(frame==null)return null;
        var command=frame.getCommand();
        if(command==StompCommand.CONNECT){String header=frame.getFirstNativeHeader("Authorization");if(header!=null){try{if(!header.startsWith("Bearer "))throw new IllegalArgumentException();var jwt=decoder.decode(header.substring(7));var id=new Identity(Long.parseLong(jwt.getSubject()),java.util.UUID.fromString(jwt.getClaimAsString("family")),jwt.getExpiresAt());if(!valid(id))throw new IllegalArgumentException();frame.setUser(id);identities.put(frame.getSessionId(),id);}catch(RuntimeException e){throw new org.springframework.security.access.AccessDeniedException("WebSocket session invalid");}}}
        if(command==StompCommand.DISCONNECT)identities.remove(frame.getSessionId());
        if(command==StompCommand.SEND)return null;
        if(command==StompCommand.SUBSCRIBE){String destination=frame.getDestination();boolean seats=destination!=null&&destination.matches("/topic/seats/[1-9][0-9]{0,18}");if(!seats&&!("/user/queue/notifications".equals(destination)&&valid(identities.get(frame.getSessionId()))))throw new org.springframework.security.access.AccessDeniedException("Subscription denied");}
        return message;
    }
    @org.springframework.context.event.EventListener
    public void disconnected(org.springframework.web.socket.messaging.SessionDisconnectEvent event){identities.remove(event.getSessionId());}

    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws/seats").setAllowedOrigins(policy.getFrontendOrigin());
    }

    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic/seats","/queue");
        registry.setUserDestinationPrefix("/user");
    }

    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(new ChannelInterceptor() {
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                return authorize(message);
            }
        });
    }

    public void configureClientOutboundChannel(ChannelRegistration registration){registration.interceptors(new ChannelInterceptor(){public Message<?> preSend(Message<?> message,MessageChannel channel){var h=org.springframework.messaging.simp.SimpMessageHeaderAccessor.wrap(message);String d=h.getDestination();if(d!=null&&d.startsWith("/queue/notifications")&&!valid(identities.get(h.getSessionId())))return null;return message;}});}

    @Configuration
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    static class Broadcast {
        private final SimpMessagingTemplate messages;
        Broadcast(SimpMessagingTemplate messages) { this.messages = messages; }

        @TransactionalEventListener
        public void changed(SeatHolds.Changed event) {
            messages.convertAndSend("/topic/seats/" + event.showtime(), "refresh");
        }
    }
}
