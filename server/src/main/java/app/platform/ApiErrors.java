package app.platform;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Turns every failure into the same problem shape. Never echoes input or exception messages. */
@RestControllerAdvice
public class ApiErrors {
  private static final Logger log = LoggerFactory.getLogger(ApiErrors.class);

  public record Problem(int status, String code) {}

  @ExceptionHandler
  ResponseEntity<Problem> expected(ApiException e) {
    return problem(e.status(), e.code());
  }

  @ExceptionHandler({
    CannotCreateTransactionException.class,
    DataAccessResourceFailureException.class
  })
  ResponseEntity<Problem> databaseUnavailable(Exception e) {
    log.warn("database unavailable type={}", e.getClass().getSimpleName());
    return problem(HttpStatus.SERVICE_UNAVAILABLE, "try_again");
  }

  @ExceptionHandler
  ResponseEntity<Problem> unexpected(Exception e) {
    if (e instanceof ErrorResponse known && known.getStatusCode().is4xxClientError()) {
      var status = HttpStatus.valueOf(known.getStatusCode().value());
      return problem(status, status == HttpStatus.NOT_FOUND ? "not_found" : "invalid_request");
    }
    if (e instanceof org.springframework.http.converter.HttpMessageNotReadableException) {
      return problem(HttpStatus.BAD_REQUEST, "invalid_request");
    }
    SafeLog.error(log, "request failed", e);
    return problem(HttpStatus.INTERNAL_SERVER_ERROR, "internal");
  }

  private static ResponseEntity<Problem> problem(HttpStatus status, String code) {
    return ResponseEntity.status(status)
        .header("Content-Type", "application/problem+json")
        .body(new Problem(status.value(), code));
  }

  /** For filters, which run outside the controller layer. */
  public static void write(HttpServletResponse response, HttpStatus status, String code)
      throws IOException {
    response.setStatus(status.value());
    response.setContentType("application/problem+json");
    response.getWriter().write("{\"status\":%d,\"code\":\"%s\"}".formatted(status.value(), code));
  }
}
