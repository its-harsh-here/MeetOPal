package app.people;

import java.io.IOException;
import java.util.Set;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** The generated names and avatars people can choose from. Shared with the web app. */
@Component
public class IdentityCatalog {
  record Lists(Set<String> adjectives, Set<String> creatures, Set<String> avatars) {}

  private final Lists lists;

  IdentityCatalog(JsonMapper json) throws IOException {
    try (var in = new ClassPathResource("contract/identities.json").getInputStream()) {
      lists = json.readValue(in, Lists.class);
    }
  }

  public boolean contains(Identity identity) {
    if (identity == null || identity.name() == null || identity.avatar() == null) return false;
    var words = identity.name().split(" ", -1);
    return words.length == 2
        && lists.adjectives().contains(words[0])
        && lists.creatures().contains(words[1])
        && lists.avatars().contains(identity.avatar());
  }
}
