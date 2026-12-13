package com.rishi.classroom.integration;

import static org.junit.jupiter.api.Assertions.*;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

import javax.sql.DataSource;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.rishi.classroom.model.Meeting;
import com.rishi.classroom.repository.MeetingRepository;

@SpringBootTest(properties = {
    "spring.datasource.hikari.maximum-pool-size=5",
    "spring.datasource.hikari.minimum-idle=3",
    "spring.datasource.hikari.connection-timeout=5000",
    "spring.datasource.hikari.connection-init-sql="
            + "SET SESSION innodb_lock_wait_timeout = 20",
    "spring.datasource.hikari.data-source-properties.connectTimeout=5000",
    "spring.datasource.hikari.data-source-properties.socketTimeout=25000"
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@EnabledIfSystemProperty(
        named = "runDatabaseIntegration",
        matches = "true"
)
class MeetingRepositoryLockContentionIntegrationTest {

    @Autowired
    private MeetingRepository meetingRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private DataSource dataSource;

    private static final int ACQUISITION_TIMEOUT = 10;
    private static final int HOLDER_TIMEOUT = 35;
    private static final int OBSERVATION_TIMEOUT = 5;
    private static final int FUTURE_TIMEOUT = 30;

    private static final String LOCK_WAIT_SQL = """
        SELECT requested.LOCK_DATA
        FROM performance_schema.data_lock_waits AS waits

        JOIN performance_schema.threads AS requester
            ON requester.THREAD_ID =
               waits.REQUESTING_THREAD_ID

        JOIN performance_schema.threads AS blocker
            ON blocker.THREAD_ID =
               waits.BLOCKING_THREAD_ID

        JOIN performance_schema.data_locks AS requested
            ON requested.ENGINE = waits.ENGINE
            AND requested.ENGINE_LOCK_ID =
                waits.REQUESTING_ENGINE_LOCK_ID

        WHERE requester.PROCESSLIST_ID = ?
          AND blocker.PROCESSLIST_ID = ?
          AND requested.OBJECT_SCHEMA = ?
          AND requested.OBJECT_NAME = 'meetings'
          AND requested.INDEX_NAME = 'PRIMARY'
          AND requested.LOCK_TYPE = 'RECORD'
          AND requested.LOCK_STATUS = 'WAITING'
        """;

    // =====================================================
    // TEST 1: Independent worker transaction
    // =====================================================

    @Test
    void shouldAcquireAndReleaseMeetingLockInWorkerTransaction()
            throws Exception {

        Long meetingId = getFixtureId("testMeetingId");

        ExecutorService executor = Executors.newFixedThreadPool(1);

        CountDownLatch lockAcquired = new CountDownLatch(1);
 
        CountDownLatch releaseA = new CountDownLatch(1);

        AtomicLong connectionIdA = new AtomicLong(-1);

        try {
            Future<Long> futureA = executor.submit(createLockHolder(meetingId,connectionIdA,lockAcquired,releaseA));

            assertTrue(lockAcquired.await(ACQUISITION_TIMEOUT,TimeUnit.SECONDS));

            assertTrue(connectionIdA.get() > 0);
            assertFalse(futureA.isDone());

            releaseA.countDown();

            assertEquals(meetingId,futureA.get(FUTURE_TIMEOUT,TimeUnit.SECONDS));

            System.out.println("TEST 1: INDEPENDENT WORKER TRANSACTION PASSED");

        } finally {
            releaseA.countDown();
            shutdownExecutor(executor);
        }
    }

    // =====================================================
    // TEST 2: Actual MySQL contention on the same meeting
    // =====================================================

    @Test
    void shouldBlockCompetingTransactionOnSameMeeting() throws Exception {

        Long meetingId = getFixtureId("testMeetingId");

        ExecutorService executor = Executors.newFixedThreadPool(2);

        CountDownLatch lockAcquired = new CountDownLatch(1);

        CountDownLatch releaseA = new CountDownLatch(1);

        CountDownLatch workerBReady = new CountDownLatch(1);

        AtomicLong connectionIdA = new AtomicLong(-1);
        AtomicLong connectionIdB = new AtomicLong(-1);

        try {

            Future<Long> futureA = executor.submit(createLockHolder(meetingId,connectionIdA,lockAcquired,releaseA));

            assertTrue(lockAcquired.await(ACQUISITION_TIMEOUT,TimeUnit.SECONDS),"Worker A failed to acquire its lock");

            Future<Long> futureB = executor.submit(createCompetingWorker(meetingId,connectionIdB,workerBReady));

            assertTrue(workerBReady.await(ACQUISITION_TIMEOUT,TimeUnit.SECONDS),"Worker B failed to initialize");

            assertTrue(connectionIdA.get() > 0);
            assertTrue(connectionIdB.get() > 0);

            assertNotEquals(connectionIdA.get(),connectionIdB.get());

            System.out.println("MAIN: Independent connections verified");

            System.out.println("MAIN: Observing MySQL lock contention");

            boolean contentionObserved = awaitMeetingLockWait(connectionIdB.get(),connectionIdA.get(),meetingId);

            assertTrue(contentionObserved,"MySQL did not report the expected lock wait");

            assertFalse(futureA.isDone(),"Worker A must still hold the transaction");

            assertFalse(futureB.isDone(),"Worker B must still be waiting");

            System.out.println("MAIN: ACTUAL MYSQL CONTENTION VERIFIED");

            System.out.println("MAIN: Releasing Worker A");

            releaseA.countDown();

            assertEquals(meetingId,futureA.get(FUTURE_TIMEOUT,TimeUnit.SECONDS));

            assertEquals(meetingId,futureB.get(FUTURE_TIMEOUT,TimeUnit.SECONDS));

            System.out.println("MAIN: Both transactions completed");

            System.out.println("TEST 2: SAME MEETING CONTENTION PASSED");

        } finally {
            releaseA.countDown();
            shutdownExecutor(executor);
        }
    }

    // =====================================================
    // TEST 3: Independent meetings should not block
    // =====================================================

    @Test
    void shouldAllowConcurrentLocksOnDifferentMeetings()
            throws Exception {

        Long meetingIdA = getFixtureId("testMeetingId");
        Long meetingIdB = getFixtureId("secondMeetingId");

        assertNotEquals(
                meetingIdA,
                meetingIdB,
                "Different meeting fixtures are required"
        );

        ExecutorService executor =
                Executors.newFixedThreadPool(2);

        CountDownLatch lockAcquired =
                new CountDownLatch(1);

        CountDownLatch releaseA =
                new CountDownLatch(1);

        CountDownLatch workerBReady =
                new CountDownLatch(1);

        AtomicLong connectionIdA = new AtomicLong(-1);
        AtomicLong connectionIdB = new AtomicLong(-1);

        try {

            Future<Long> futureA = executor.submit(
                    createLockHolder(
                            meetingIdA,
                            connectionIdA,
                            lockAcquired,
                            releaseA
                    )
            );

            assertTrue(
                    lockAcquired.await(
                            ACQUISITION_TIMEOUT,
                            TimeUnit.SECONDS
                    )
            );

            Future<Long> futureB = executor.submit(
                    createCompetingWorker(
                            meetingIdB,
                            connectionIdB,
                            workerBReady
                    )
            );

            assertTrue(
                    workerBReady.await(
                            ACQUISITION_TIMEOUT,
                            TimeUnit.SECONDS
                    )
            );

            assertTrue(connectionIdA.get() > 0);
            assertTrue(connectionIdB.get() > 0);

            assertNotEquals(
                    connectionIdA.get(),
                    connectionIdB.get()
            );

            // Worker B must complete BEFORE releasing A.

            assertEquals(
                    meetingIdB,
                    futureB.get(
                            5,
                            TimeUnit.SECONDS
                    )
            );

            assertFalse(
                    futureA.isDone(),
                    "Worker A must still be holding its lock"
            );

            assertEquals(1L, releaseA.getCount());

            System.out.println(
                    "MAIN: Worker B locked a different meeting "
                    + "while Worker A retained its lock"
            );

            releaseA.countDown();

            assertEquals(
                    meetingIdA,
                    futureA.get(
                            FUTURE_TIMEOUT,
                            TimeUnit.SECONDS
                    )
            );

            System.out.println(
                    "TEST 3: DIFFERENT MEETING CONCURRENCY PASSED"
            );

        } finally {

            releaseA.countDown();
            shutdownExecutor(executor);
        }
    }

    // =====================================================
    // HELPER 1: Create lock holder
    // =====================================================

    private Callable<Long> createLockHolder(
            Long meetingId,
            AtomicLong connectionId,
            CountDownLatch lockAcquired,
            CountDownLatch releaseA
    ) {

        return () -> {

            TransactionTemplate template =
                    new TransactionTemplate(transactionManager);

            template.setTimeout(60);

            Long result = template.execute(status -> {

                verifySessionLockTimeout();

                connectionId.set(getCurrentConnectionId());

                System.out.println(
                        "WORKER A: Connection ID = "
                        + connectionId.get()
                );

                Meeting meeting = meetingRepository
                        .findByIdForUpdate(meetingId)
                        .orElseThrow();

                assertEquals(meetingId, meeting.getId());

                System.out.println(
                        "WORKER A: Lock acquired for meeting "
                        + meetingId
                );

                lockAcquired.countDown();

                try {

                    assertTrue(
                            releaseA.await(
                                    HOLDER_TIMEOUT,
                                    TimeUnit.SECONDS
                            ),
                            "Worker A release timed out"
                    );

                } catch (InterruptedException e) {

                    Thread.currentThread().interrupt();

                    throw new IllegalStateException(
                            "Worker A interrupted",
                            e
                    );
                }

                return meeting.getId();
            });

            System.out.println(
                    "WORKER A: Transaction completed"
            );

            return result;
        };
    }

    // =====================================================
    // HELPER 2: Create competing worker
    // =====================================================

    private Callable<Long> createCompetingWorker(
            Long meetingId,
            AtomicLong connectionId,
            CountDownLatch workerReady
    ) {

        return () -> {

            TransactionTemplate template =
                    new TransactionTemplate(transactionManager);

            template.setTimeout(40);

            Long result = template.execute(status -> {

                verifySessionLockTimeout();

                connectionId.set(getCurrentConnectionId());

                System.out.println(
                        "WORKER B: Connection ID = "
                        + connectionId.get()
                );

                System.out.println(
                        "WORKER B: Attempting lock for meeting "
                        + meetingId
                );

                workerReady.countDown();

                Meeting meeting = meetingRepository
                        .findByIdForUpdate(meetingId)
                        .orElseThrow();

                assertEquals(meetingId, meeting.getId());

                System.out.println(
                        "WORKER B: Lock acquired for meeting "
                        + meetingId
                );

                return meeting.getId();
            });

            System.out.println(
                    "WORKER B: Transaction completed"
            );

            return result;
        };
    }

    // =====================================================
    // HELPER 3: Observe actual database contention
    // =====================================================

    private boolean awaitMeetingLockWait(
            long requesterId,
            long blockerId,
            Long meetingId
    ) throws SQLException, InterruptedException {

        try (
            Connection connection =
                    dataSource.getConnection();

            PreparedStatement statement =
                    connection.prepareStatement(LOCK_WAIT_SQL)
        ) {

            long observerId;

            try (
                PreparedStatement idStatement =
                        connection.prepareStatement(
                                "SELECT CONNECTION_ID()"
                        )
            ) {

                idStatement.setQueryTimeout(2);

                try (ResultSet rs =
                             idStatement.executeQuery()) {

                    assertTrue(rs.next());

                    observerId = rs.getLong(1);
                }
            }

            assertNotEquals(observerId, requesterId);
            assertNotEquals(observerId, blockerId);

            System.out.println(
                    "OBSERVER: Connection ID = " + observerId
            );

            String schema = connection.getCatalog();

            assertNotNull(
                    schema,
                    "Observer database catalog must be available"
            );

            statement.setLong(1, requesterId);
            statement.setLong(2, blockerId);
            statement.setString(3, schema);

            statement.setQueryTimeout(2);

            long deadline =
                    System.nanoTime()
                    + TimeUnit.SECONDS.toNanos(
                            OBSERVATION_TIMEOUT
                    );

            while (System.nanoTime() - deadline < 0) {

                try (ResultSet rs =
                             statement.executeQuery()) {

                    while (rs.next()) {

                        String lockData =
                                rs.getString("LOCK_DATA");

                        if (meetingId.toString()
                                .equals(lockData)) {

                            System.out.println(
                                    "OBSERVER: Requester = "
                                    + requesterId
                            );

                            System.out.println(
                                    "OBSERVER: Blocker = "
                                    + blockerId
                            );

                            System.out.println(
                                    "OBSERVER: Locked meeting = "
                                    + lockData
                            );

                            return true;
                        }
                    }
                }

                TimeUnit.MILLISECONDS.sleep(100);
            }

            return false;
        }
    }

    // =====================================================
    // HELPER 4: Get current MySQL connection ID
    // =====================================================

    private long getCurrentConnectionId() {

        Number result = (Number) entityManager
                .createNativeQuery("SELECT CONNECTION_ID()")
                .getSingleResult();

        return result.longValue();
    }

    // =====================================================
    // HELPER 5: Verify session-level timeout
    // =====================================================

    private void verifySessionLockTimeout() {

        Number result = (Number) entityManager
                .createNativeQuery(
                        "SELECT @@SESSION.innodb_lock_wait_timeout"
                )
                .getSingleResult();

        assertEquals(
                20,
                result.intValue(),
                "Test-specific MySQL lock timeout was not applied"
        );
    }

    // =====================================================
    // HELPER 6: Read configurable fixture IDs
    // =====================================================

    private Long getFixtureId(String propertyName) {

        String fixtureId = System.getProperty(propertyName);

        assertNotNull(
                fixtureId,
                "Provide -D" + propertyName
        );

        Long id = Long.valueOf(fixtureId);

        assertTrue(
                id > 0,
                "Meeting ID must be positive"
        );

        return id;
    }

    // =====================================================
    // HELPER 7: Executor cleanup
    // =====================================================

    private void shutdownExecutor(
            ExecutorService executor
    ) throws InterruptedException {

        executor.shutdown();

        try {

            if (!executor.awaitTermination(
                    35,
                    TimeUnit.SECONDS
            )) {

                executor.shutdownNow();

                assertTrue(
                        executor.awaitTermination(
                                10,
                                TimeUnit.SECONDS
                        ),
                        "Executor failed to terminate"
                );
            }

        } catch (InterruptedException e) {

            executor.shutdownNow();

            Thread.currentThread().interrupt();

            throw e;
        }
    }
}