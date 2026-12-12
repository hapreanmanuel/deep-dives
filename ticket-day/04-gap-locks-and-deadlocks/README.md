# Gap locks and deadlocks

**On draw day, players buying free numbers in the pick-your-number game got errors at checkout, and
the error log filled with deadlocks.**

## Scope

- **Topics:** gap and next-key locks, insert intention locks, deadlocks and reading InnoDB's deadlock
  report, unique keys as the check, Spring's rollback-only transactions, lock order
- **Tools:** MySQL (Testcontainers), Spring Boot, Spring Data JPA with Hibernate (`JpaRepository`,
  `@Lock`, `@Transactional`, `TransactionTemplate`), JUnit 5, `SHOW ENGINE INNODB STATUS`
- **Not covered:** deadlocks from scans without a good index (locks-on-scanned-rows), retrying
  deadlocks with `@Retryable`, optimistic locking

## The problem

In the pick-your-number game, a player buys numbers from 0000 to 9999 for a draw, and each number is
sold once. The purchase is written the way most teams write "reserve it if it's free": read the
number with a lock, and if nobody has it, save it. On a quiet day it works. On draw day, thousands of
players buy at the same moment, mostly numbers that are free, and some of them get an error instead
of their number.

The database is right to refuse those purchases: they deadlocked. The question is why two purchases
of different free numbers wait for each other at all, and what to change so they don't.

## Terms

- **Record lock:** a lock on one index entry, the row as that index sees it.
- **Gap lock:** a lock on the space between two index entries, so that nothing can be inserted
  there. Gap locks only stop inserts: two transactions can hold a gap lock on the same gap at once.
- **Next-key lock:** a record lock plus a gap lock on the gap before the record. At `REPEATABLE READ`,
  InnoDB's locking reads take next-key locks on what they scan.
- **Insert intention lock:** what an `INSERT` asks for on the gap it inserts into. Two inserts into
  the same gap don't block each other, but an insert waits for any gap lock another transaction
  holds there.
- **Deadlock:** two transactions each wait for a lock the other holds. InnoDB notices at once, picks
  one as the **victim**, rolls it back with error 1213, and lets the other carry on.
- **Unique key:** an index that refuses a second row with the same values. The database checks it on
  every insert, with its own locks, whatever the application read before.
- **Spring's translation of errors:** Spring turns the driver's `SQLException` into its own exception
  hierarchy. A deadlock becomes a `CannotAcquireLockException`, a duplicate key a
  `DataIntegrityViolationException` (more exactly, its subclass `DuplicateKeyException`).
- **Rollback-only:** when a runtime exception leaves a method that takes part in a Spring
  transaction, Spring marks the whole transaction rollback-only, even if a caller catches the
  exception. Committing it later fails with `UnexpectedRollbackException`.
- **`@Transactional` and `TransactionTemplate`:** two ways to run code in a Spring transaction. The
  annotation works through a proxy, so it applies only when the method is called from another bean;
  the template runs a block of code in a transaction wherever it's called.
- **IDENTITY ids in Hibernate:** an entity whose id the database generates (`AUTO_INCREMENT`) is
  inserted at `save()`, not at commit, because Hibernate needs the id at once.

## Reading a deadlock report

`SHOW ENGINE INNODB STATUS` returns one long text report; its `LATEST DETECTED DEADLOCK` section
describes the last deadlock, and the tests log it whenever one happens. For each of the two
transactions it shows:

- the statement it was running when the deadlock happened;
- `HOLDS THE LOCK(S)`: the locks it held, each with the index, the mode, and the index entry it's on;
- `WAITING FOR THIS LOCK TO BE GRANTED`: the lock it waited for.

The lock mode says what kind of lock: `lock_mode X` alone is a next-key lock, `locks rec but not gap`
a record lock, `locks gap before rec` a gap lock, and `insert intention` the insert's lock on a gap.
The index entry is listed field by field in hex; integers have their sign bit flipped, so
`800007d0` is 2000. At the end, `WE ROLL BACK TRANSACTION (n)` names the victim.

The report answers the question that decides the fix: did the two transactions lock the same rows in
a different order, or lock gaps that both then insert into, or lock far more than they needed? Each
calls for a different change. A retry makes the error go away for the player, and leaves the cause in
place.

## What you write

`NumberPickService.pick`, in `service`: one purchase of one or more numbers, all or nothing. The
entity `PickedNumber` is in `model`, the repository `PickedNumberRepository` in `repository`. The
table, `picked_number`, has a unique key on the draw and the number. The test classes and Hibernate's
SQL log, with the thread that sent each statement, show what happens.

## How the tests work

Each test runs two purchases **side by side**: they start at once, on threads named `player-A` and
`player-B`, and each one pauses right after its first call to `PickedNumberRepository` until the
other has made its first call too, for up to two seconds. So both transactions have run their first
statement before either goes on, every time, and the race happens on cue. A purchase that waits for a
lock past those two seconds lets the other carry on; the log says so.

The test wraps the real repository for this; the production code has no hooks. Each test starts with
one draw, numbers 1000 and 2000 already sold, and two players.

## Steps

Each step removes one reason two purchases can trip over each other:

1. **Gap lock deadlock:** two purchases of different free numbers deadlock.
2. **Taken number:** a taken number is an answer, not an error, and a purchase with one keeps
   nothing; two purchases of the same number: one gets it.
3. **Lock order:** two purchases of the same two numbers, listed in opposite orders.

### 1. Gap lock deadlock

*Lesson:* a locking read of a row that doesn't exist locks the gap where it would be. Gap locks don't
block each other, so two purchases both get one on the same gap; then each insert waits for the
other's gap lock, and neither can go on. A check that's about inserting doesn't need a read that
locks.

*Look at:* the deadlock report the test logs, and the `for update` in Hibernate's SQL log.
`PickedNumberRepository`'s `@Lock` is where it comes from.

### 2. Taken number

*Lesson:* once the database's unique key decides who gets a number, the losing purchase ends in an
exception, and a Spring transaction that has seen one can only roll back. Where the exception is
caught decides whether the player gets "taken" or an error, and where the transaction starts and
ends decides whether a purchase that loses one number keeps none.

*Look at:* the exception each purchase ends with, logged by the test, and Spring's rollback rules
for declarative transactions, linked in `pick`'s Javadoc. Two of the tests run one purchase alone,
with nothing beside it: a taken number, and a free and a taken number together.

### 3. Lock order

*Lesson:* two transactions that lock the same rows in a different order can each hold one and wait
for the other. The deadlock report shows it as each transaction holding the record the other is
waiting for. The fix is in the order, not in the error handling.

*Look at:* the deadlock report again: which number each transaction held, and which it waited for.

## Investigation path

Deadlock errors in the logs, or requests failing with "Deadlock found when trying to get lock":

- **How often:** `information_schema.INNODB_METRICS` counts deadlocks (`lock_deadlocks`); a rising
  count after a release points at the code it changed.
- **Every report, not only the latest:** `innodb_print_all_deadlocks = ON` writes each deadlock's
  report to the error log.
- **Locks while it happens:** `performance_schema.data_locks` and `data_lock_waits` show each
  transaction's locks, gaps included, and who waits for whom.
- **The code paths in the report:** the two statements in the report lead to the code; look for
  locking reads before inserts (`@Lock`, `FOR UPDATE`, `FOR SHARE`), and for rows taken in an order
  that depends on the input.
- **Rows deleted and inserted again:** a deleted row stays in a unique key, delete-marked, until
  InnoDB purges it. Inserting the same values again takes shared gap locks to check for the
  duplicate, and two such inserts at once can deadlock. Code that deletes and recreates rows by
  their unique values (a "replace all" save) meets this under load.
- **What's left:** some deadlocks are part of running many transactions at once. Those are retried,
  safely when the whole transaction is retried, and counted so that a rising rate still shows.

Related scenarios: isolation-levels (locking reads and gap locks at `REPEATABLE READ`),
locks-on-scanned-rows (what a statement locks when it has no good index), hot-rows (many
transactions on one row).

## Findings

`./mvnw test -pl 04-gap-locks-and-deadlocks -am` logs each purchase's statements, how it ended, and
the deadlock report when there is one.

### What surprised me

<!-- Fill in. -->

### Takeaway

<!-- Fill in: what you'd tell a teammate who's about to write "reserve it if it's free". -->
