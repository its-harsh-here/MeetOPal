package app.platform;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Serves the web app from this server, for hosts where everything runs in one container. Off unless
 * a folder is given: in production the edge serves these files. It sends the headers of the same
 * {@code _headers} file the edge uses.
 */
@Component
@ConditionalOnExpression("!'${app.web-root:}'.isBlank()")
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
class StaticSite extends OncePerRequestFilter {
  private static final Map<String, String> TYPES =
      Map.of(
          "html", "text/html;charset=utf-8",
          "js", "text/javascript;charset=utf-8",
          "css", "text/css;charset=utf-8",
          "svg", "image/svg+xml",
          "png", "image/png",
          "webmanifest", "application/manifest+json",
          "woff2", "font/woff2");

  private final Path root;
  private final Path index;
  private final Map<String, String> headers = new LinkedHashMap<>();

  StaticSite(AppProperties properties) throws IOException {
    root = Path.of(properties.webRoot()).toRealPath();
    index = root.resolve("index.html");
    if (!Files.isRegularFile(index)) throw new IOException("the web app folder has no index.html");
    boolean everywhere = false;
    for (var line : Files.readAllLines(root.resolve("_headers"))) {
      if (line.startsWith("/")) everywhere = line.equals("/*");
      int colon = line.indexOf(':');
      if (everywhere && line.startsWith("  ") && colon > 0) {
        headers.put(line.substring(2, colon).strip(), line.substring(colon + 1).strip());
      }
    }
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    var path = request.getRequestURI();
    return !(request.getMethod().equals("GET") || request.getMethod().equals("HEAD"))
        || path.equals("/ws")
        || path.startsWith("/api/")
        || path.equals("/ops")
        || path.startsWith("/ops/")
        || path.startsWith("/actuator/");
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    var path = request.getServletPath();
    var file = find(path);
    boolean asset = path.startsWith("/assets/");
    if (file == null && asset) {
      response.setStatus(404); // An old page asking for a file of an earlier version.
      return;
    }
    if (file == null) file = index; // The web app has its own pages and its own "not found".
    headers.forEach(response::setHeader);
    if (asset) response.setHeader("Cache-Control", "public, max-age=31536000, immutable");
    if (request.isSecure() || "https".equals(request.getHeader("X-Forwarded-Proto"))) {
      response.setHeader("Strict-Transport-Security", "max-age=31536000");
    }
    response.setContentType(TYPES.get(extension(file)));
    response.setContentLengthLong(Files.size(file));
    if (request.getMethod().equals("GET")) Files.copy(file, response.getOutputStream());
  }

  /** Only files of a known type inside the folder. Null for anything else. */
  private Path find(String path) {
    try {
      var file = root.resolve(path.substring(1)).normalize();
      return file.startsWith(root)
              && TYPES.containsKey(extension(file))
              && Files.isRegularFile(file)
              && file.toRealPath().startsWith(root)
          ? file
          : null;
    } catch (InvalidPathException | IOException e) {
      return null;
    }
  }

  private static String extension(Path file) {
    var name = String.valueOf(file.getFileName());
    return name.substring(name.lastIndexOf('.') + 1);
  }
}
