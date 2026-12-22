package app.platform;

import org.springframework.http.HttpStatus;

/** An expected failure with a stable code the web app can act on. */
public class ApiException extends RuntimeException {
  private final HttpStatus status;
  private final String code;

  public ApiException(HttpStatus status, String code) {
    super(code, null, false, false);
    this.status = status;
    this.code = code;
  }

  public HttpStatus status() {
    return status;
  }

  public String code() {
    return code;
  }

  public static ApiException invalid() {
    return new ApiException(HttpStatus.BAD_REQUEST, "invalid_request");
  }

  public static ApiException notFound() {
    return new ApiException(HttpStatus.NOT_FOUND, "not_found");
  }

  public static ApiException conflict(String code) {
    return new ApiException(HttpStatus.CONFLICT, code);
  }

  public static ApiException slowDown() {
    return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "slow_down");
  }
}
