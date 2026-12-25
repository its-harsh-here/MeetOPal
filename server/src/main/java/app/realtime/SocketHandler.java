package app.realtime;

import app.chat.Chats;
import app.chat.EndReason;
import app.matching.Matching;
import app.people.Me;
import app.people.People;
import app.platform.ApiException;
import app.platform.RateLimiter;
import app.platform.RateLimiter.Action;
import app.platform.RelationshipLock;
import app.platform.SafeLog;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PongMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Receives events from pages. The sender is always the socket's owner, never part of an event. */
@Component
class SocketHandler extends TextWebSocketHandler {
  static final int PROTOCOL = 1;
  static final String NETWORK = "network";
  private static final String SOCKET = "socket";
  private static final Logger log = LoggerFactory.getLogger(SocketHandler.class);

  private final SocketRegistry registry;
  private final People people;
  private final Matching matching;
  private final Chats chats;
  private final RelationshipLock lock;
  private final RateLimiter limits;
  private final JsonMapper json;
  private final Clock clock;

  SocketHandler(
      SocketRegistry registry,
      People people,
      Matching matching,
      Chats chats,
      RelationshipLock lock,
      RateLimiter limits,
      JsonMapper json,
      Clock clock) {
    this.registry = registry;
    this.people = people;
    this.matching = matching;
    this.chats = chats;
    this.lock = lock;
    this.limits = limits;
    this.json = json;
    this.clock = clock;
  }

  @Override
  public void afterConnectionEstablished(WebSocketSession session) throws Exception {
    var me = (Me) ((Authentication) session.getPrincipal()).getPrincipal();
    var socket = new ClientSocket(me.id(), (String) session.getAttributes().get(NETWORK), session);
    session.getAttributes().put(SOCKET, socket);
    registry.register(socket);
    try {
      // Inside the lock, so this snapshot and a match made at the same moment cannot swap places.
      lock.run(() -> describeState(socket));
    } catch (RuntimeException e) {
      SafeLog.error(log, "greeting a tab failed", e);
      socket.close(CloseStatus.SERVICE_RESTARTED);
    }
  }

  private void describeState(ClientSocket socket) {
    var person = people.find(socket.person).orElse(null);
    if (person == null) {
      socket.close(SocketRegistry.SESSION_OVER);
      return;
    }
    var data = new LinkedHashMap<String, Object>();
    data.put("protocol", PROTOCOL);
    data.put("serverTime", clock.instant());
    data.put("identity", person.identity());
    data.put("state", matching.stateOf(person.id()).name().toLowerCase());
    matching.waitingSince(person.id()).ifPresent(since -> data.put("since", since));
    chats.currentFor(person.id()).ifPresent(chat -> data.put("chat", chat));
    registry.send(person.id(), "session.ready", data);
  }

  @Override
  protected void handleTextMessage(WebSocketSession session, TextMessage message) {
    var socket = (ClientSocket) session.getAttributes().get(SOCKET);
    socket.seen();
    if (!registry.isCurrent(socket)) return;
    try {
      handle(socket, ClientEvent.parse(json.readTree(message.getPayload())));
    } catch (JacksonException | IllegalArgumentException e) {
      error(socket, "invalid_request");
    } catch (ApiException e) {
      error(socket, e.code());
    } catch (RuntimeException e) {
      SafeLog.error(log, "event failed", e);
      error(socket, "try_again");
    }
  }

  private void handle(ClientSocket socket, ClientEvent event) {
    var me = socket.person;
    switch (event) {
      case ClientEvent.Join() -> join(socket);
      case ClientEvent.Leave() -> matching.leave(me);
      case ClientEvent.Send(var chatId, var messageId, var text) -> {
        if (limits.allow(Action.STRANGER_MESSAGE, me)) {
          chats.send(me, chatId, messageId, text);
        } else {
          chats.reject(me, chatId, messageId, "slow_down");
        }
      }
      case ClientEvent.Act(var chatId, var move) -> {
        // Too many moves are dropped quietly: there is nothing to fix or to send again.
        if (limits.allow(Action.CHAT_MOVE, me)) chats.move(me, chatId, move);
      }
      case ClientEvent.React(var chatId, var messageId, var reaction) -> {
        if (limits.allow(Action.CHAT_REACTION, me)) chats.react(me, chatId, messageId, reaction);
      }
      case ClientEvent.Writing(var chatId) -> {
        if (limits.allow(Action.CHAT_WRITING, me)) chats.writing(me, chatId);
      }
      case ClientEvent.StartTable(var chatId, var kind) -> {
        if (limits.allow(Action.CHAT_TABLE, me)) chats.startTable(me, chatId, kind);
      }
      case ClientEvent.PlayTable(var chatId, var round, var choice) -> {
        if (limits.allow(Action.CHAT_TABLE, me)) chats.playTable(me, chatId, round, choice);
      }
      case ClientEvent.ClearTable(var chatId) -> {
        if (limits.allow(Action.CHAT_TABLE, me)) chats.clearTable(me, chatId);
      }
      case ClientEvent.End(var chatId, var requeue) -> {
        chats.end(me, chatId, EndReason.LEFT);
        if (requeue) join(socket);
      }
      case ClientEvent.Resume(var chatId, var epoch, var lastSeq) ->
          chats.resume(me, chatId, epoch, lastSeq);
      case ClientEvent.Ping() -> {
        people.renew(me);
        registry.send(me, "pong", Map.of("serverTime", clock.instant()));
      }
    }
  }

  private void join(ClientSocket socket) {
    limits.require(Action.JOIN, socket.person);
    matching.join(socket.person);
  }

  private void error(ClientSocket socket, String code) {
    registry.send(socket.person, "error", Map.of("code", code));
  }

  @Override
  protected void handlePongMessage(WebSocketSession session, PongMessage message) {
    ((ClientSocket) session.getAttributes().get(SOCKET)).seen();
  }

  @Override
  public void handleTransportError(WebSocketSession session, Throwable error) {
    // Lost connections are normal. The close callback follows and does the work.
  }

  @Override
  public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
    var socket = (ClientSocket) session.getAttributes().get(SOCKET);
    if (socket == null || !registry.unregister(socket)) return;
    try {
      chats.detached(socket.person);
      matching.disconnected(socket.person);
    } catch (RuntimeException e) {
      SafeLog.error(log, "closing a tab failed", e);
    }
  }
}
