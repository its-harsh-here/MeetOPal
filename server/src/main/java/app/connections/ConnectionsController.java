package app.connections;

import app.chat.Recents;
import app.people.Identity;
import app.people.Me;
import app.platform.ApiException;
import app.platform.MessageText;
import app.platform.RateLimiter;
import app.platform.RateLimiter.Action;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
class ConnectionsController {
  record RecentView(UUID encounterId, Identity partner, Instant endedAt, String state) {}

  record RequestView(UUID id, Identity from, Identity own, Instant expiresAt) {}

  record ConnectionView(UUID id, Identity partner, Identity own, Instant lastAt) {}

  record MessageView(UUID messageId, boolean mine, String text, Instant at, Instant expiresAt) {
    static MessageView of(ConnectionMessages.Stored message, UUID me) {
      return new MessageView(
          message.messageId(),
          message.sender().equals(me),
          message.text(),
          message.at(),
          message.expiresAt());
    }
  }

  record Conversation(ConnectionView connection, Instant serverTime, List<MessageView> messages) {}

  record Ask(UUID encounterId) {}

  record NewMessage(UUID clientMessageId, String text) {}

  private final Recents recents;
  private final Connections connections;
  private final ConnectionMessages messages;
  private final RateLimiter limits;
  private final java.time.Clock clock;

  ConnectionsController(
      Recents recents,
      Connections connections,
      ConnectionMessages messages,
      RateLimiter limits,
      java.time.Clock clock) {
    this.recents = recents;
    this.connections = connections;
    this.messages = messages;
    this.limits = limits;
    this.clock = clock;
  }

  @GetMapping("/recents")
  List<RecentView> recents(@AuthenticationPrincipal Me me) {
    return recents.of(me.id()).stream()
        .map(r ->
            new RecentView(
                r.encounterId(),
                r.partnerIdentity(),
                r.endedAt(),
                connections.stateOf(me.id(), r).name().toLowerCase()))
        .toList();
  }

  @GetMapping("/requests")
  List<RequestView> requests(@AuthenticationPrincipal Me me) {
    return connections.incoming(me.id()).stream()
        .map(r -> new RequestView(r.id(), r.from(), r.own(), r.expiresAt()))
        .toList();
  }

  @PostMapping("/requests")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void ask(@AuthenticationPrincipal Me me, @RequestBody Ask request) {
    if (request.encounterId() == null) throw ApiException.invalid();
    limits.require(Action.CONNECTION_REQUEST, me.id());
    connections.ask(me.id(), request.encounterId());
  }

  @PostMapping("/requests/{id}/accept")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void accept(@AuthenticationPrincipal Me me, @PathVariable UUID id) {
    connections.accept(me.id(), id);
  }

  @PostMapping("/requests/{id}/decline")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void decline(@AuthenticationPrincipal Me me, @PathVariable UUID id) {
    connections.decline(me.id(), id);
  }

  @GetMapping("/connections")
  List<ConnectionView> connections(@AuthenticationPrincipal Me me) {
    return connections.of(me.id()).stream().map(this::view).toList();
  }

  @DeleteMapping("/connections/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void remove(@AuthenticationPrincipal Me me, @PathVariable UUID id) {
    connections.remove(me.id(), id);
  }

  @GetMapping("/connections/{id}/messages")
  Conversation read(@AuthenticationPrincipal Me me, @PathVariable UUID id) {
    var connection = connections.find(me.id(), id).orElseThrow(ApiException::notFound);
    return new Conversation(
        view(connection),
        clock.instant(),
        messages.read(me.id(), id).stream().map(m -> MessageView.of(m, me.id())).toList());
  }

  @PostMapping("/connections/{id}/messages")
  MessageView send(
      @AuthenticationPrincipal Me me, @PathVariable UUID id, @RequestBody NewMessage message) {
    var text = MessageText.clean(message.text()).orElseThrow(ApiException::invalid);
    if (message.clientMessageId() == null) throw ApiException.invalid();
    if (MessageText.tooLong(text)) {
      throw new ApiException(HttpStatus.CONTENT_TOO_LARGE, "too_long");
    }
    limits.require(Action.CONNECTED_MESSAGE, me.id());
    return MessageView.of(messages.send(me.id(), id, message.clientMessageId(), text), me.id());
  }

  private ConnectionView view(Connections.Connection c) {
    return new ConnectionView(c.id(), c.partnerIdentity(), c.own(), messages.lastAt(c.id()));
  }
}
