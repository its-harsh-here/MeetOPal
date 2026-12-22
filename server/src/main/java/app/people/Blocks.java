package app.people;

import app.platform.Pair;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Who may never meet. Call inside the relationship lock when the answer decides something. */
@Component
public class Blocks {
  private final JdbcClient db;

  Blocks(JdbcClient db) {
    this.db = db;
  }

  /** True if either person blocked the other. */
  public boolean between(UUID a, UUID b) {
    var pair = Pair.of(a, b);
    return db.sql("select exists(select 1 from block where low_id = ? and high_id = ?)")
        .param(pair.low())
        .param(pair.high())
        .query(Boolean.class)
        .single();
  }
}
