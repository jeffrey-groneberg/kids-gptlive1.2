package de.jeffrey_groneberg.kidsgptlive.rest;

import java.time.ZoneId;
import java.util.Map;

import de.jeffrey_groneberg.kidsgptlive.model.scene.StageSize;
import de.jeffrey_groneberg.kidsgptlive.service.LiveTalkService;
import de.jeffrey_groneberg.kidsgptlive.service.NotFoundException;
import de.jeffrey_groneberg.kidsgptlive.service.ProfileService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;

/**
 * Opens {@code /api/talk?profile=...&talk=...&width=...&height=...&zone=...} for displays. Spring accepts only pages from our own address, so
 * other websites cannot listen in.
 */
@Configuration
@EnableWebSocket
class TalkSocketConfig implements WebSocketConfigurer {
    private final TalkSocket socket;
    private final ProfileService profiles;
    private final ParentDoor door;
    private final Languages languages;

    TalkSocketConfig(TalkSocket socket, ProfileService profiles, ParentDoor door, Languages languages) {
        this.socket = socket;
        this.profiles = profiles;
        this.door = door;
        this.languages = languages;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(socket, "/api/talk").addInterceptors(new ProfileCheck());
    }

    @Bean
    ServletServerContainerFactoryBean socketLimits() {
        ServletServerContainerFactoryBean limits = new ServletServerContainerFactoryBean();
        limits.setMaxBinaryMessageBufferSize(64 * 1024);
        limits.setMaxTextMessageBufferSize(8 * 1024);
        return limits;
    }

    /** Checks who wants to talk before the connection is accepted. */
    private final class ProfileCheck implements HandshakeInterceptor {
        @Override
        public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler handler,
                                       Map<String, Object> attributes) {
            HttpServletRequest servletRequest = ((ServletServerHttpRequest) request).getServletRequest();
            try {
                String profileId = servletRequest.getParameter("profile");
                door.mayUse(profiles.get(profileId == null ? "" : profileId), servletRequest);
                attributes.put(TalkSocket.VISITOR, new LiveTalkService.Visitor(profileId, servletRequest.getParameter("talk"),
                        new StageSize(number(servletRequest, "width"), number(servletRequest, "height")),
                        languages.of(servletRequest), zone(servletRequest)));
                return true;
            } catch (ParentDoor.LockedException e) {
                response.setStatusCode(HttpStatus.UNAUTHORIZED);
            } catch (NotFoundException e) {
                response.setStatusCode(HttpStatus.NOT_FOUND);
            }
            return false;
        }

        private static ZoneId zone(HttpServletRequest request) {
            String zone = request.getParameter("zone");
            return ZoneId.getAvailableZoneIds().contains(zone) ? ZoneId.of(zone) : ZoneId.systemDefault();
        }

        private static double number(HttpServletRequest request, String name) {
            try {
                return Double.parseDouble(request.getParameter(name));
            } catch (NullPointerException | NumberFormatException e) {
                return Double.NaN;
            }
        }

        @Override
        public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler handler,
                                   Exception exception) {
            // Nothing to do.
        }
    }
}
