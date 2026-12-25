package app.chat;

import java.util.List;
import java.util.Random;

/**
 * What two people have in front of them besides their conversation: a question, or a small game.
 * Everything on it is chosen from fixed lists, and the server alone knows a hidden choice until
 * both have chosen. Not safe for use by several threads; its chat's lock protects it.
 */
final class Table {
  enum Kind {
    /** One question for both. */
    QUESTION,
    /** Two options. Choices are shown once both have chosen. */
    RATHER,
    /** Fox chases frog, frog eats bee, bee stings fox. */
    SNAP,
    /** Three in a row on nine squares. */
    TRIO
  }

  /** What one of the two may see. Fields that do not apply to the kind are null. */
  record View(
      Kind kind,
      int round,
      String text,
      List<String> options,
      Integer mine,
      Integer theirs,
      boolean theyChose,
      List<Integer> board,
      Boolean myTurn,
      /** 1 if the viewer won, -1 if the other did, 0 for a draw, null while undecided. */
      Integer result,
      int myWins,
      int theirWins) {}

  record Texts(List<String> questions, List<List<String>> dilemmas) {}

  private static final int NONE = -1;
  private static final int[][] LINES = {
    {0, 1, 2}, {3, 4, 5}, {6, 7, 8}, {0, 3, 6}, {1, 4, 7}, {2, 5, 8}, {0, 4, 8}, {2, 4, 6}
  };

  private final Texts texts;
  private final Random random;
  private Kind kind;
  private int round;
  private int text = NONE;
  private final int[] chosen = {NONE, NONE};
  private final int[] wins = {0, 0};
  private final int[] board = new int[9];
  private int turn;
  private int starter;
  private Integer winner;

  Table(Texts texts, Random random) {
    this.texts = texts;
    this.random = random;
  }

  /** Puts something new on the table, or the next round of what is there. */
  void start(Kind next, int seat) {
    if (next != kind) {
      wins[0] = wins[1] = 0;
      starter = seat;
    } else {
      starter = 1 - starter; // Take turns going first.
    }
    kind = next;
    round++;
    winner = null;
    chosen[0] = chosen[1] = NONE;
    turn = starter;
    java.util.Arrays.fill(board, NONE);
    text =
        switch (next) {
          case QUESTION -> another(texts.questions().size());
          case RATHER -> another(texts.dilemmas().size());
          case SNAP, TRIO -> NONE;
        };
  }

  /** Never the same one twice in a row. */
  private int another(int size) {
    int pick = random.nextInt(size - 1);
    return pick >= text && text != NONE ? pick + 1 : pick;
  }

  void clear() {
    kind = null;
    wins[0] = wins[1] = 0;
  }

  /** Returns false if the choice is not possible now, such as one meant for an earlier round. */
  boolean play(int seat, int forRound, int choice) {
    if (kind == null || forRound != round || winner != null) return false;
    return switch (kind) {
      case QUESTION -> false;
      case RATHER -> choose(seat, choice, 2);
      case SNAP -> {
        if (!choose(seat, choice, 3)) yield false;
        if (bothChose()) {
          // Each option beats the one after it.
          int step = Math.floorMod(chosen[1] - chosen[0], 3);
          finish(step == 0 ? NONE : step == 1 ? 0 : 1);
        }
        yield true;
      }
      case TRIO -> mark(seat, choice);
    };
  }

  private boolean choose(int seat, int choice, int options) {
    if (choice < 0 || choice >= options || chosen[seat] != NONE) return false;
    chosen[seat] = choice;
    return true;
  }

  private boolean mark(int seat, int square) {
    if (seat != turn || square < 0 || square >= board.length || board[square] != NONE) return false;
    board[square] = seat;
    turn = 1 - turn;
    for (var line : LINES) {
      if (board[line[0]] == seat && board[line[1]] == seat && board[line[2]] == seat) {
        finish(seat);
        return true;
      }
    }
    if (java.util.Arrays.stream(board).noneMatch(s -> s == NONE)) finish(NONE);
    return true;
  }

  private boolean bothChose() {
    return chosen[0] != NONE && chosen[1] != NONE;
  }

  private void finish(int seat) {
    winner = seat;
    if (seat != NONE) wins[seat]++;
  }

  /** Null when the table is empty. */
  View viewFor(int seat) {
    if (kind == null) return null;
    int other = 1 - seat;
    boolean open = kind == Kind.TRIO;
    return new View(
        kind,
        round,
        kind == Kind.QUESTION ? texts.questions().get(text) : null,
        kind == Kind.RATHER ? texts.dilemmas().get(text) : null,
        chosen[seat] == NONE ? null : chosen[seat],
        bothChose() ? chosen[other] : null,
        chosen[other] != NONE,
        open
            ? java.util.Arrays.stream(board)
                .map(s -> s == NONE ? 0 : s == seat ? 1 : -1)
                .boxed()
                .toList()
            : null,
        open ? winner == null && turn == seat : null,
        winner == null ? null : winner == NONE ? 0 : winner == seat ? 1 : -1,
        wins[seat],
        wins[other]);
  }
}
