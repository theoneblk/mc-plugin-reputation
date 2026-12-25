package dev.example.reputation.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.example.reputation.domain.AmendsKind;
import dev.example.reputation.domain.CategoryRegistry;
import dev.example.reputation.domain.LedgerChange;
import dev.example.reputation.domain.ReputationTarget;
import dev.example.reputation.domain.KnownSettlements;
import dev.example.reputation.service.AmendsBook;
import dev.example.reputation.service.BountyBook;
import dev.example.reputation.service.BountyBook.Bounty;
import dev.example.reputation.service.BountyBook.Reward;
import dev.example.reputation.service.DailyLimiter;
import dev.example.reputation.service.HistoryService;
import dev.example.reputation.service.ReputationLedger;
import dev.example.reputation.service.ReputationService;
import dev.example.reputation.service.TextThings;
import dev.example.reputation.service.VisitTracker;
import dev.example.reputation.storage.H2ReputationRepository;
import dev.example.reputation.storage.ReputationRepository;
import dev.example.worldcore.api.SaveQueue;
import dev.example.worldcore.api.StorageException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PersistenceFlushTaskTest {

    private final UUID target = UUID.randomUUID();
    private final UUID placer = UUID.randomUUID();
    private final BountyBook bounties = new BountyBook();
    private final ReputationService service = new ReputationService(CategoryRegistry.defaults(),
            new KnownSettlements("riverside"), new ReputationLedger(),
            new HistoryService());
    private final AmendsBook amends = new AmendsBook(TextThings.INSTANCE, problem -> {
    });
    /** The repository methods that currently fail. */
    private final Set<String> broken = ConcurrentHashMap.newKeySet();
    private final AtomicInteger bountyWrites = new AtomicInteger();

    @TempDir
    Path dir;

    private H2ReputationRepository database;
    private SaveQueue storage;
    private PersistenceFlushTask flush;

    @BeforeEach
    void open() throws Exception {
        Logger quiet = Logger.getAnonymousLogger();
        quiet.setUseParentHandlers(false);
        database = new H2ReputationRepository(dir.resolve("reputation"));
        storage = new SaveQueue(ForkJoinPool.commonPool(), quiet);
        flush = new PersistenceFlushTask(service, new VisitTracker(), new DailyLimiter(), amends, bounties, failing(),
                storage, Runnable::run, quiet);
    }

    @AfterEach
    void close() {
        storage.finish(10);
        database.close();
    }

    /** The database, except that writes fail while they are {@link #broken}. */
    private ReputationRepository failing() {
        return (ReputationRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {ReputationRepository.class}, (proxy, method, args) -> {
                    if (method.getName().equals("saveBounties")) {
                        bountyWrites.incrementAndGet();
                    }
                    if (broken.contains(method.getName())) {
                        throw new StorageException("disk full");
                    }
                    try {
                        return method.invoke(database, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
    }

    /** Waits until everything is done that was submitted so far. */
    private void settle() throws InterruptedException {
        CountDownLatch done = new CountDownLatch(1);
        storage.execute(done::countDown);
        assertTrue(done.await(10, TimeUnit.SECONDS));
    }

    @Test
    void aFailedBountySaveIsRetriedByAFlushWithNothingElseToSave() throws Exception {
        bounties.add(target, placer, new Reward(5, 0));
        broken.add("saveBounties");
        flush.saveBounties();
        settle();
        assertEquals(List.of(), database.loadBounties());
        broken.clear();

        flush.run();
        settle();
        assertEquals(List.of(new Bounty(target, placer, new Reward(5, 0))), database.loadBounties());

        flush.run();
        settle();
        assertEquals(2, bountyWrites.get(), "nothing left to retry");
    }

    @Test
    void aBackupHasEveryChangeOrFails() throws Exception {
        bounties.add(target, placer, new Reward(5, 0));
        service.adjust(placer, ReputationTarget.settlement("riverside"), "trust", 5, "trade", 1L);
        broken.add("saveChanges");
        CompletableFuture<Void> failed = flush.backUpTo(dir.resolve("failed.zip"));
        ExecutionException e = assertThrows(ExecutionException.class, () -> failed.get(10, TimeUnit.SECONDS));
        assertEquals("disk full", e.getCause().getMessage());
        assertFalse(Files.exists(dir.resolve("failed.zip")));
        settle();

        broken.clear();
        CompletableFuture<Void> done = flush.backUpTo(dir.resolve("backup.zip"));
        done.get(10, TimeUnit.SECONDS);
        assertEquals(1, database.loadLedgerEntries().size());
        assertTrue(Files.size(dir.resolve("backup.zip")) > 0);
    }

    @Test
    void aBackupWaitsForTheWriteUnderWay() throws Exception {
        CountDownLatch hold = new CountDownLatch(1);
        storage.execute(() -> {
            try {
                hold.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        service.adjust(placer, ReputationTarget.settlement("riverside"), "trust", 5, "trade", 1L);
        flush.run();
        CompletableFuture<Void> done = flush.backUpTo(dir.resolve("backup.zip"));
        assertFalse(done.isDone());
        hold.countDown();
        done.get(10, TimeUnit.SECONDS);
        assertEquals(1, database.loadLedgerEntries().size());
        assertTrue(Files.size(dir.resolve("backup.zip")) > 0);
    }

    @Test
    void aBountyRetryThatFailsIsTriedAgainAndSavesTheLatestState() throws Exception {
        bounties.add(target, placer, new Reward(5, 0));
        broken.add("saveBounties");
        flush.saveBounties();
        settle();
        flush.run();
        settle();
        bounties.add(target, placer, new Reward(3, 0));
        broken.clear();

        flush.run();
        settle();
        assertEquals(List.of(new Bounty(target, placer, new Reward(8, 0))), database.loadBounties());
    }

    @Test
    void aBountyRetryDoesNotDependOnTheScoresBeingSaved() throws Exception {
        bounties.add(target, placer, new Reward(5, 0));
        broken.add("saveBounties");
        flush.saveBounties();
        settle();
        broken.clear();
        broken.add("saveChanges");
        service.adjust(placer, ReputationTarget.settlement("riverside"), "trust", 5, "trade", 1L);

        flush.run();
        settle();
        assertEquals(1, database.loadBounties().size());
        assertEquals(List.of(), database.loadLedgerEntries());

        broken.clear();
        flush.run();
        settle();
        assertEquals(1, database.loadLedgerEntries().size());
    }

    @Test
    void amendsWhoseSaveFailedAreSavedLaterAsTheyAreByThen() throws Exception {
        long now = System.currentTimeMillis();
        List<LedgerChange> cost = List.of(new LedgerChange(placer, ReputationTarget.settlement("riverside"), "trust",
                -3, "theft"));
        amends.owe(placer, "riverside", AmendsKind.RETURNED_ITEMS, Map.of("diamond", 3), cost, now, now + 60_000);
        amends.owe(target, "riverside", AmendsKind.RETURNED_ITEMS, Map.of("dirt", 1), cost, now, now + 60_000);
        broken.add("saveChanges");
        flush.run();
        settle();
        assertEquals(List.of(), database.loadAmends(now));

        amends.repay(placer, "riverside", AmendsKind.RETURNED_ITEMS, Map.of("diamond", 1), now);
        amends.repay(target, "riverside", AmendsKind.RETURNED_ITEMS, Map.of("dirt", 1), now);
        broken.clear();
        flush.run();
        settle();

        AmendsBook restarted = new AmendsBook(TextThings.INSTANCE, problem -> {
        });
        restarted.load(database.loadAmends(now));
        assertEquals(List.of(new AmendsBook.Owed(AmendsKind.RETURNED_ITEMS, Map.of("diamond", 2), now + 60_000)),
                restarted.owed(placer, "riverside", now));
        assertEquals(List.of(), restarted.owed(target, "riverside", now));
    }
}
