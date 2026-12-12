package ticketday.picks;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import ticketday.database.TicketDayDatabase;
import ticketday.picks.repository.PickedNumberRepository;
import ticketday.picks.service.NumberPickService;

import java.lang.reflect.InvocationTargetException;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.mockito.Mockito.mock;

/**
 * What every step's test class shares: one draw with numbers 1000 and 2000 already sold, two players,
 * and purchases run side by side. Side by side means: two purchases start at once, on threads named
 * player-A and player-B, and each one pauses right after its first call to PickedNumberRepository
 * until the other one has made its first call too, for up to two seconds. So both purchases have
 * started their transactions and run their first statement before either goes on, every time.
 */
@SpringBootTest
@Import(NumberPicksTest.SideBySideRepository.class)
abstract class NumberPicksTest {

    static final long DRAW_ID = 1;
    static final long PLAYER_A = 1;
    static final long PLAYER_B = 2;

    private static final long PAUSE_SECONDS = 2;

    /** While set, each thread's first repository call waits here for the other thread's. */
    private static volatile CyclicBarrier firstCalls;
    private static final ThreadLocal<Boolean> PAUSED = ThreadLocal.withInitial(() -> false);

    final Logger log = LoggerFactory.getLogger(getClass());

    @Autowired
    JdbcClient jdbcClient;

    @Autowired
    NumberPickService numberPickService;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        TicketDayDatabase.register(registry, "");
    }

    /**
     * The real repository, wrapped: every call goes through to it unchanged, and while a test runs
     * purchases side by side, each thread's first call pauses afterwards for the other's.
     */
    @TestConfiguration
    static class SideBySideRepository {

        @Bean
        @Primary
        PickedNumberRepository sideBySidePickedNumberRepository(
                @Qualifier("pickedNumberRepository") PickedNumberRepository real) {
            return mock(PickedNumberRepository.class, invocation -> {
                final Object result;
                try {
                    result = invocation.getMethod().invoke(real, invocation.getArguments());
                } catch (InvocationTargetException e) {
                    throw e.getCause();
                }
                pauseAfterFirstCall();
                return result;
            });
        }
    }

    @BeforeEach
    void startWithOneDrawAndTwoNumbersSold() {
        // TRUNCATE, not DELETE: deleted entries stay in the unique key, delete-marked, until InnoDB purges
        // them, and inserting the same number again then takes extra locks to check it
        jdbcClient.sql("TRUNCATE TABLE picked_number").update();
        jdbcClient.sql("DELETE FROM ticket").update();
        jdbcClient.sql("DELETE FROM wallet").update();
        jdbcClient.sql("DELETE FROM player").update();
        jdbcClient.sql("DELETE FROM draw").update();
        jdbcClient.sql("""
                INSERT INTO draw (draw_id, game, draw_at, sales_close_at)
                VALUES (1, 'PICK_YOUR_NUMBER', '2026-11-28 19:25:00', '2026-11-28 19:00:00')""").update();
        jdbcClient.sql("""
                INSERT INTO player (player_id, email, created_at) VALUES
                (1, 'player-a@example.test', '2026-01-01 00:00:00'),
                (2, 'player-b@example.test', '2026-01-01 00:00:00'),
                (3, 'player-c@example.test', '2026-01-01 00:00:00')""").update();
        jdbcClient.sql("""
                INSERT INTO picked_number (draw_id, lucky_number, player_id, picked_at) VALUES
                (1, 1000, 3, '2026-11-28 12:00:00'),
                (1, 2000, 3, '2026-11-28 12:00:00')""").update();
    }

    @AfterEach
    void stopPausing() {
        firstCalls = null;
    }

    /** What one purchase ended with: whether the player got the numbers, or the exception it threw. */
    record Purchase(String player, Boolean picked, Throwable failure) {

        boolean deadlockVictim() {
            for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                if (cause instanceof SQLException sql && sql.getErrorCode() == 1213) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public String toString() {
            return failure == null
                    ? player + (picked ? " got the numbers" : " was told they're taken")
                    : player + " failed with " + failure.getClass().getSimpleName() + ": " + failure.getMessage();
        }
    }

    /** Runs the two purchases side by side and waits for both. */
    List<Purchase> sideBySide(Callable<Boolean> purchaseA, Callable<Boolean> purchaseB) throws InterruptedException {
        firstCalls = new CyclicBarrier(2);
        final AtomicInteger threads = new AtomicInteger();
        final ExecutorService players = Executors.newFixedThreadPool(2,
                runnable -> new Thread(runnable, threads.getAndIncrement() == 0 ? "player-A" : "player-B"));
        try {
            final Future<Boolean> a = players.submit(purchaseA);
            final Future<Boolean> b = players.submit(purchaseB);
            final List<Purchase> purchases = List.of(outcome("A", a), outcome("B", b));
            purchases.forEach(purchase -> log.info("{}", purchase));
            if (purchases.stream().anyMatch(Purchase::deadlockVictim)) {
                log.info("the latest deadlock, from SHOW ENGINE INNODB STATUS:\n{}", latestDeadlock());
            }
            return purchases;
        } finally {
            firstCalls = null;
            players.shutdownNow();
        }
    }

    /** Who owns the number in the draw, or nobody. */
    List<Long> owners(int luckyNumber) {
        return jdbcClient.sql("SELECT player_id FROM picked_number WHERE draw_id = 1 AND lucky_number = :number")
                .param("number", luckyNumber)
                .query(Long.class)
                .list();
    }

    /** The LATEST DETECTED DEADLOCK section of InnoDB's status report. */
    String latestDeadlock() {
        final String status = jdbcClient.sql("SHOW ENGINE INNODB STATUS")
                .query((rs, row) -> rs.getString("Status"))
                .single();
        final int start = status.indexOf("LATEST DETECTED DEADLOCK");
        if (start < 0) {
            return "(none)";
        }
        final int end = status.indexOf("------------\nTRANSACTIONS", start);
        return status.substring(start, end < 0 ? status.length() : end).strip();
    }

    private static Purchase outcome(String player, Future<Boolean> purchase) throws InterruptedException {
        try {
            return new Purchase(player, purchase.get(60, TimeUnit.SECONDS), null);
        } catch (java.util.concurrent.ExecutionException e) {
            return new Purchase(player, null, e.getCause());
        } catch (TimeoutException e) {
            throw new IllegalStateException("player " + player + "'s purchase didn't finish in 60 s", e);
        }
    }

    private static void pauseAfterFirstCall() {
        final CyclicBarrier barrier = firstCalls;
        if (barrier == null || PAUSED.get()) {
            return;
        }
        PAUSED.set(true);
        final Logger log = LoggerFactory.getLogger(NumberPicksTest.class);
        try {
            barrier.await(PAUSE_SECONDS, TimeUnit.SECONDS);
            log.info("both purchases have run their first statement; carrying on");
        } catch (TimeoutException | BrokenBarrierException e) {
            log.info("the other purchase is still waiting after {} s; this one carries on", PAUSE_SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
