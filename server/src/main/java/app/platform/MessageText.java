package app.platform;

import java.util.Optional;

/** Rules for text one person sends to another. */
public final class MessageText {
  private MessageText() {}

  /**
   * Removes control characters and the invisible characters that reorder text, which can make a
   * message display as something it is not. Line breaks stay. Empty if nothing visible is left.
   */
  public static Optional<String> clean(String raw) {
    if (raw == null) return Optional.empty();
    var text = new StringBuilder(raw.length());
    raw.replace("\r\n", "\n")
        .codePoints()
        .filter(c -> c == '\n' || !(Character.isISOControl(c) || reorders(c) || broken(c)))
        .forEach(text::appendCodePoint);
    var clean = text.toString().strip();
    return clean.isEmpty() ? Optional.empty() : Optional.of(clean);
  }

  public static boolean tooLong(String text) {
    return text.codePointCount(0, text.length()) > Params.MESSAGE_MAX;
  }

  private static boolean reorders(int c) {
    return (c >= 0x202A && c <= 0x202E) || (c >= 0x2066 && c <= 0x2069);
  }

  private static boolean broken(int c) {
    return c >= 0xD800 && c <= 0xDFFF;
  }
}
