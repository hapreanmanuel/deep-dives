package ticketday.picks.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ticketday.picks.model.PickedNumber;
import ticketday.picks.repository.PickedNumberRepository;

import java.time.LocalDateTime;
import java.util.List;

/** Sells numbers in the pick-your-number game: each number once per draw. */
@Service
public class NumberPickService {

    private final PickedNumberRepository pickedNumberRepository;

    public NumberPickService(PickedNumberRepository pickedNumberRepository) {
        this.pickedNumberRepository = pickedNumberRepository;
    }

    /**
     * Steps 1 to 3: one purchase of one or more numbers, all or nothing. Returns true when the player got
     * every number, false when any of them was taken; a taken number is an answer for the player, not an
     * error. As given, it checks each number with a locking read, then saves them all, in one
     * transaction at the server's default level, REPEATABLE READ.
     *
     * @see <a href="https://dev.mysql.com/doc/refman/8.4/en/innodb-locking.html">InnoDB locking</a>
     * @see <a href="https://dev.mysql.com/doc/refman/8.4/en/innodb-deadlocks.html">Deadlocks in InnoDB</a>
     * @see <a href="https://docs.spring.io/spring-framework/reference/data-access/transaction/declarative/rolling-back.html">Spring: rolling back a declarative transaction</a>
     * @see org.springframework.transaction.support.TransactionTemplate
     */
    @Transactional
    public boolean pick(long drawId, long playerId, List<Integer> luckyNumbers) {
        for (int luckyNumber : luckyNumbers) {
            if (pickedNumberRepository.findByDrawIdAndLuckyNumber(drawId, luckyNumber).isPresent()) {
                return false;
            }
        }
        final LocalDateTime now = LocalDateTime.now();
        for (int luckyNumber : luckyNumbers) {
            pickedNumberRepository.save(new PickedNumber(drawId, luckyNumber, playerId, now));
        }
        return true;
    }
}
