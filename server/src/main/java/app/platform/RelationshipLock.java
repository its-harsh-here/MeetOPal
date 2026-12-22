package app.platform;

import java.util.function.Supplier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Every change to who may talk to whom runs inside this lock, so such changes have one total order.
 * The lock is released when the transaction ends.
 */
@Component
public class RelationshipLock {
  private static final long KEY = 1;
  private final TransactionTemplate transactions;
  private final JdbcClient db;

  RelationshipLock(PlatformTransactionManager transactions, JdbcClient db) {
    this.transactions = new TransactionTemplate(transactions);
    this.db = db;
  }

  public <T> T locked(Supplier<T> work) {
    return transactions.execute(status -> {
      db.sql("select pg_advisory_xact_lock(?)").param(KEY).query((row, n) -> 0).single();
      return work.get();
    });
  }

  public void run(Runnable work) {
    locked(() -> {
      work.run();
      return null;
    });
  }
}
