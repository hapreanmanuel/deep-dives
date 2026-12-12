package ticketday.picks;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class Step3LockOrderTest extends NumberPicksTest {

    @Test
    void twoPurchasesOfTheSameTwoNumbersInOppositeOrder() throws InterruptedException {
        // Given - 1234 and 1500 are free

        // When - player A buys 1234 and 1500, and player B buys 1500 and 1234, side by side: the order the
        // player filled them in
        final List<Purchase> purchases = sideBySide(
                () -> numberPickService.pick(DRAW_ID, PLAYER_A, List.of(1234, 1500)),
                () -> numberPickService.pick(DRAW_ID, PLAYER_B, List.of(1500, 1234)));

        // Then - one player gets both numbers, the other is told they're taken and gets neither
        for (Purchase purchase : purchases) {
            if (purchase.failure() != null) {
                fail(purchase.deadlockVictim() ? """
                        Player %s's purchase failed: MySQL found a deadlock between the two purchases and rolled \
                        one back. The deadlock report is logged above. Hint: if each transaction holds one of the \
                        two numbers and waits for the other, a retry might go through, but it would hide the \
                        cause. What decides the order in which a purchase takes its numbers?\
                        """.formatted(purchase.player()) : purchase.toString());
            }
        }
        assertTrue(purchases.get(0).picked() ^ purchases.get(1).picked(), "exactly one purchase goes through: " + purchases);
        final long winner = purchases.get(0).picked() ? PLAYER_A : PLAYER_B;
        assertEquals(List.of(winner), owners(1234));
        assertEquals(List.of(winner), owners(1500), "a purchase is all or nothing");
    }
}
