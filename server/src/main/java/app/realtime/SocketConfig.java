package app.realtime;

import app.people.Me;
import app.platform.AppProperties;
import app.platform.ClientIp;
import app.platform.InstanceLease;
import app.platform.Params;
import app.platform.RateLimiter;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.security.core.Authentication;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;

@Configuration
@EnableWebSocket
class SocketConfig implements WebSocketConfigurer {
  private final SocketHandler handler;
  private final Gate gate;
  private final AppProperties properties;

  SocketConfig(
      SocketHandler handler,
      SocketRegistry registry,
      AppProperties properties,
      ClientIp clientIp,
      RateLimiter limits,
      InstanceLease lease) {
    this.handler = handler;
    this.gate = new Gate(registry, properties, clientIp, limits, lease);
    this.properties = properties;
  }

  @Override
  public void registerWebSocketHandlers(WebSocketHandlerRegistry handlers) {
    handlers
        .addHandler(handler, "/ws")
        .addInterceptors(gate)
        .setAllowedOrigins(properties.allowedOrigins().toArray(String[]::new));
  }

  @Bean
  ServletServerContainerFactoryBean socketContainer() {
    var container = new ServletServerContainerFactoryBean();
    container.setMaxTextMessageBufferSize(Params.FRAME_MAX_BYTES);
    // Tomcat also decodes text through this buffer, so it cannot be small even without binary
    // frames.
    container.setMaxBinaryMessageBufferSize(Params.FRAME_MAX_BYTES);
    return container;
  }

  /** Decides who may open a socket. Spring alone would accept a request with no Origin at all. */
  private record Gate(
      SocketRegistry registry,
      AppProperties properties,
      ClientIp clientIp,
      RateLimiter limits,
      InstanceLease lease)
      implements HandshakeInterceptor {
    @Override
    public boolean beforeHandshake(
        ServerHttpRequest request,
        ServerHttpResponse response,
        WebSocketHandler handler,
        Map<String, Object> attributes) {
      var refusal = refusal(request, attributes);
      if (refusal != null) response.setStatusCode(refusal);
      return refusal == null;
    }

    private HttpStatus refusal(ServerHttpRequest request, Map<String, Object> attributes) {
      if (!properties.allowedOrigins().contains(request.getHeaders().getOrigin())) {
        return HttpStatus.FORBIDDEN;
      }
      if (!lease.isHeld()) return HttpStatus.SERVICE_UNAVAILABLE;
      var me = (Me) ((Authentication) request.getPrincipal()).getPrincipal();
      var network = clientIp.of(((ServletServerHttpRequest) request).getServletRequest());
      if (!limits.allow(RateLimiter.Action.SOCKET_OPEN, me.id()) || !registry.hasRoomFor(network)) {
        return HttpStatus.TOO_MANY_REQUESTS;
      }
      attributes.put(SocketHandler.NETWORK, network);
      return null;
    }

    @Override
    public void afterHandshake(
        ServerHttpRequest request,
        ServerHttpResponse response,
        WebSocketHandler handler,
        Exception failure) {}
  }
}
