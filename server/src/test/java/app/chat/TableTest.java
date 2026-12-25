package app.chat;

import static org.assertj.core.api.Assertions.assertThat;

import app.chat.Table.Kind;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TableTest {
  private final Table table =
      new Table(
          new Table.Texts(
              List.of("q1", "q2", "q3"),
              List.of(List.of("a", "b"), List.of("c", "d"), List.of("e", "f"))),
          new Random(7));

  @Test
  void aHiddenChoiceIsOnlyShownWhenBothHaveChosen() {
    table.start(Kind.RATHER, 0);
    assertThat(table.play(0, 1, 1)).isTrue();
    assertThat(table.viewFor(0)).returns(1, Table.View::mine).returns(null, Table.View::theirs);
    assertThat(table.viewFor(1))
        .returns(null, Table.View::theirs)
        .returns(true, Table.View::theyChose);
    assertThat(table.play(0, 1, 0)).as("no second thoughts").isFalse();
    assertThat(table.play(1, 1, 2)).as("no such option").isFalse();
    assertThat(table.play(1, 1, 0)).isTrue();
    assertThat(table.viewFor(0).theirs()).isZero();
    assertThat(table.viewFor(1).theirs()).isEqualTo(1);
  }

  @ParameterizedTest
  @CsvSource({"0,1,1", "1,2,1", "2,0,1", "1,0,-1", "2,1,-1", "0,2,-1", "0,0,0", "1,1,0", "2,2,0"})
  void foxBeatsFrogBeatsBeeBeatsFox(int first, int second, int firstResult) {
    table.start(Kind.SNAP, 0);
    table.play(1, 1, second);
    table.play(0, 1, first);
    assertThat(table.viewFor(0).result()).isEqualTo(firstResult);
    assertThat(table.viewFor(1).result()).isEqualTo(-firstResult);
    assertThat(table.viewFor(0).myWins()).isEqualTo(Math.max(0, firstResult));
  }

  @Test
  void threeInARowWinsAndTheOtherStartsNext() {
    table.start(Kind.TRIO, 0);
    assertThat(table.play(1, 1, 0)).as("not their turn").isFalse();
    for (var move : new int[][] {{0, 0}, {1, 3}, {0, 1}, {1, 4}}) {
      assertThat(table.play(move[0], 1, move[1])).isTrue();
    }
    assertThat(table.play(0, 1, 3)).as("taken").isFalse();
    assertThat(table.play(0, 1, 9)).as("off the board").isFalse();
    assertThat(table.play(0, 1, 2)).isTrue();
    assertThat(table.viewFor(0).result()).isEqualTo(1);
    assertThat(table.viewFor(1).board()).containsExactly(-1, -1, -1, 1, 1, 0, 0, 0, 0);
    assertThat(table.play(1, 1, 5)).as("over").isFalse();
    table.start(Kind.TRIO, 0);
    assertThat(table.viewFor(1).myTurn()).isTrue();
    assertThat(table.viewFor(1).theirWins()).as("the score stays").isEqualTo(1);
    table.start(Kind.SNAP, 0);
    assertThat(table.viewFor(1).theirWins()).as("a new game starts at zero").isZero();
  }

  @Test
  void aFullBoardIsADraw() {
    table.start(Kind.TRIO, 0);
    int[] squares = {0, 1, 2, 4, 3, 5, 7, 6, 8};
    for (int i = 0; i < 9; i++) assertThat(table.play(i % 2, 1, squares[i])).isTrue();
    assertThat(table.viewFor(0).result()).isZero();
  }

  @Test
  void aLateChoiceDoesNotCountForTheNextRound() {
    table.start(Kind.SNAP, 0);
    table.start(Kind.SNAP, 1);
    assertThat(table.play(0, 1, 0)).isFalse();
    assertThat(table.viewFor(0).mine()).isNull();
  }

  @Test
  void theSameQuestionNeverComesTwiceInARow() {
    String last = null;
    for (int i = 0; i < 200; i++) {
      table.start(Kind.QUESTION, i % 2);
      var text = table.viewFor(0).text();
      assertThat(text).isNotEqualTo(last).isEqualTo(table.viewFor(1).text());
      last = text;
    }
    table.clear();
    assertThat(table.viewFor(0)).isNull();
  }
}
