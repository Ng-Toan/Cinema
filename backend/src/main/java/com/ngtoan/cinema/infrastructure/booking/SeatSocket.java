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
    public SeatSocket(RegistrationPolicy policy) { this.policy = policy; }

    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws/seats").setAllowedOrigins(policy.getFrontendOrigin());
    }

    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic/seats");
    }

    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(new ChannelInterceptor() {
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                var frame = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
                if (frame == null) return null;
                var command = frame.getCommand();
                if (command == StompCommand.SEND) return null;
                if (command == StompCommand.SUBSCRIBE &&
                    (frame.getDestination() == null || !frame.getDestination().matches("/topic/seats/[1-9][0-9]{0,18}"))) return null;
                return message;
            }
        });
    }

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
