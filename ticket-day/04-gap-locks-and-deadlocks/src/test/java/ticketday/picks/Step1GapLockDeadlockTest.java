package ticketday.picks;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Step1GapLockDeadlockTest extends NumberPicksTest {

    @Test
    void twoPlayersBuyTwoDifferentFreeNumbersAtOnce() throws InterruptedException {
        // Given - 1234 and 1235 are free, both between the sold 1000 and 2000

        // When - player A buys 1234 and player B buys 1235, side by side
        final List<Purchase> purchases = sideBySide(
                () -> numberPickService.pick(DRAW_ID, PLAYER_A, List.of(1234)),
                () -> numberPickService.pick(DRAW_ID, PLAYER_B, List.of(1235)));

        // Then - both get their number: nobody else wanted it
        for (Purchase purchase : purchases) {
            assertTrue(purchase.failure() == null && purchase.picked(), purchase.deadlockVictim() ? """
                    Player %s's purchase failed: MySQL found a deadlock between the two purchases and rolled \
                    one back, though they wanted different numbers that were both free. The deadlock report is \
                    logged above. Hint: read which lock each transaction held, and which one it waited for, \
                    "locks gap before rec" and "insert intention" among them. What does a locking read lock \
                    when the row it looks for doesn't exist, and does the purchase need that read at all?\
                    """.formatted(purchase.player()) : purchase.toString());
        }
        assertEquals(List.of(PLAYER_A), owners(1234));
        assertEquals(List.of(PLAYER_B), owners(1235));
    }
}
