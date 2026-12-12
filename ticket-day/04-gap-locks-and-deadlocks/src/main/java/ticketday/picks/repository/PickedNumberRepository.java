package ticketday.picks.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import ticketday.picks.model.PickedNumber;

import java.util.Optional;

/** The numbers sold for each draw. Spring Data JPA writes the queries from the method names. */
public interface PickedNumberRepository extends JpaRepository<PickedNumber, Long> {

    /**
     * The number, if it's sold for the draw, read with a lock (SELECT ... FOR UPDATE) so that nobody
     * else can buy it while this transaction decides.
     *
     * @see <a href="https://docs.spring.io/spring-data/jpa/reference/jpa/locking.html">Spring Data JPA: locking</a>
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<PickedNumber> findByDrawIdAndLuckyNumber(long drawId, int luckyNumber);
}
