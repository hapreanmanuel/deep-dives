package ticketday.picks;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.UnexpectedRollbackException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class Step2TakenNumberTest extends NumberPicksTest {

    @Test
    void aNumberSoldEarlierIsTakenWithoutAnError() {
        // Given - 1000 was sold earlier, to another player

        // When - player A tries to buy it
        final boolean picked = numberPickService.pick(DRAW_ID, PLAYER_A, List.of(1000));

        // Then - the answer is "taken", and the number stays with its owner
        assertFalse(picked);
        assertEquals(List.of(3L), owners(1000));
    }

    @Test
    void aPurchaseWithOneTakenNumberKeepsNone() {
        // Given - 1234 is free, 2000 was sold earlier, to another player

        // When - player A buys 1234 and 2000 in one purchase
        final boolean picked = numberPickService.pick(DRAW_ID, PLAYER_A, List.of(1234, 2000));

        // Then - the purchase is refused as a whole: player A doesn't keep 1234
        assertFalse(picked);
        assertEquals(List.of(), owners(1234), """
                Player A was told the purchase didn't go through, and still owns 1234: a purchase is all or \
                nothing, and this one kept half. Hint: the two saves only roll back together if they ran in one \
                transaction. Does pick's work run in one, the way it's called?""");
    }

    @Test
    void twoPlayersBuyTheSameFreeNumberAtOnce() throws InterruptedException {
        // Given - 1234 is free

        // When - players A and B both buy it, side by side
        final List<Purchase> purchases = sideBySide(
                () -> numberPickService.pick(DRAW_ID, PLAYER_A, List.of(1234)),
                () -> numberPickService.pick(DRAW_ID, PLAYER_B, List.of(1234)));

        // Then - one gets it, and the other is told it's taken, without an error
        for (Purchase purchase : purchases) {
            if (purchase.failure() != null) {
                fail(explain(purchase));
            }
        }
        assertTrue(purchases.get(0).picked() ^ purchases.get(1).picked(), "exactly one player gets 1234: " + purchases);
        final long winner = purchases.get(0).picked() ? PLAYER_A : PLAYER_B;
        assertEquals(List.of(winner), owners(1234));
    }

    private static String explain(Purchase purchase) {
        if (purchase.deadlockVictim()) {
            return """
                    Player %s's purchase failed: MySQL found a deadlock between the two purchases of 1234 and \
                    rolled one back. The deadlock report is logged above; step 1's hint applies here too.\
                    """.formatted(purchase.player());
        }
        if (purchase.failure() instanceof UnexpectedRollbackException) {
            return """
                    Player %s got an error instead of "taken": %s. The duplicate number was caught, but the \
                    transaction it happened in had already been marked to roll back, and Spring says so at \
                    commit. Hint: once a statement fails inside a Spring transaction, the transaction can only \
                    roll back. Where can the "taken" answer be decided so the failure ends the transaction \
                    first?""".formatted(purchase.player(), purchase.failure().getMessage());
        }
        if (purchase.failure() instanceof DataIntegrityViolationException) {
            return """
                    Player %s got a duplicate-key error instead of "taken": the unique key refused the second \
                    sale of 1234, which is right, but the error reached the player. Hint: which exception does \
                    Spring turn a duplicate key into, and where can it be caught?\
                    """.formatted(purchase.player());
        }
        return purchase.toString();
    }
}
