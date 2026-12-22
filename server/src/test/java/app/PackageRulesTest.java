package app;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/** Enforces the package arrows in ARCHITECTURE.md section 4. */
class PackageRulesTest {
  private static final Map<String, Set<String>> ALLOWED =
      Map.of(
          "platform", Set.of(),
          "people", Set.of("platform"),
          "chat", Set.of("people", "platform"),
          "connections", Set.of("chat", "people", "platform"),
          "matching", Set.of("chat", "connections", "people", "platform"),
          "safety", Set.of("chat", "connections", "people", "platform"),
          "realtime", Set.of("matching", "chat", "people", "platform"));

  private static final JavaClasses CLASSES =
      new ClassFileImporter()
          .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
          .importPackages("app");

  @Test
  void packagesFollowTheAllowedArrows() {
    assertThat(CLASSES).isNotEmpty();
    var violations = new TreeSet<String>();
    for (JavaClass source : CLASSES) {
      var from = module(source);
      if (from.isEmpty()) continue;
      assertThat(ALLOWED).containsKey(from);
      source
          .getDirectDependenciesFromSelf()
          .forEach(dependency -> {
            var to = module(dependency.getTargetClass());
            if (!to.isEmpty() && !to.equals(from) && !ALLOWED.get(from).contains(to)) {
              violations.add(dependency.getDescription());
            }
          });
    }
    assertThat(violations).isEmpty();
  }

  @Test
  void onlyRealtimeKnowsAboutSockets() {
    var violations =
        CLASSES.stream()
            .filter(c -> !module(c).equals("realtime"))
            .flatMap(c -> c.getDirectDependenciesFromSelf().stream())
            .filter(d ->
                d.getTargetClass().getPackageName().startsWith("org.springframework.web.socket"))
            .map(Object::toString)
            .toList();
    assertThat(violations).isEqualTo(List.of());
  }

  private static String module(JavaClass type) {
    var name = type.getPackageName();
    return name.startsWith("app.") ? name.substring(4).split("\\.")[0] : "";
  }
}
