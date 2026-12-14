
package com.rishi.classroom.integration;

import static org.junit.jupiter.api.Assertions.*;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.rishi.classroom.model.Meeting;
import com.rishi.classroom.model.MeetingStatus;
import com.rishi.classroom.repository.MeetingRepository;

@SpringBootTest(properties = {
    "spring.datasource.hikari.maximum-pool-size=5",
    "spring.datasource.hikari.connection-timeout=5000",
    "spring.datasource.hikari.connection-init-sql="
            + "SET SESSION innodb_lock_wait_timeout = 10",
    "spring.datasource.hikari.data-source-properties.connectTimeout=5000",
    "spring.datasource.hikari.data-source-properties.socketTimeout=20000"
})
@DirtiesContext(
    classMode = DirtiesContext.ClassMode.AFTER_CLASS
)
@EnabledIfSystemProperty(
    named = "runDatabaseIntegration",
    matches = "true"
)
class MeetingPersistenceContextIntegrationTest {

    @Autowired
    private MeetingRepository meetingRepository;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private PlatformTransactionManager transactionManager;

    // ==================================================
    // TEST 1: First-level cache and entity identity
    // ==================================================

    @Test
    void shouldReuseManagedEntityWithinPersistenceContext() {

        Long meetingId = getFixtureId();

        newTransaction().executeWithoutResult(status -> {

            Meeting first = meetingRepository
                    .findById(meetingId)
                    .orElseThrow();

            Meeting second = meetingRepository
                    .findById(meetingId)
                    .orElseThrow();

            assertSame(
                    first,
                    second,
                    "The persistence context must maintain "
                    + "one managed instance per entity identity"
            );

            assertTrue(entityManager.contains(first));

            System.out.println(
                    "TEST 1: MEETING ID = " + meetingId
            );

            System.out.println(
                    "TEST 1: SAME ENTITY INSTANCE = "
                    + (first == second)
            );

            System.out.println(
                    "TEST 1: ENTITY IS MANAGED = "
                    + entityManager.contains(first)
            );

            System.out.println(
                    "TEST 1: FIRST LEVEL CACHE VERIFIED"
            );
        });
    }

    // ==================================================
    // TEST 2: Stale managed entity, detach and locked reload
    // ==================================================

    @Test
    void shouldReloadDetachedMeetingUnderWriteLock() {

        Long meetingId = getFixtureId();

        MeetingStatus originalStatus =
                readCommittedStatus(meetingId);

        MeetingStatus changedStatus =
                alternativeStatus(originalStatus);

        try {

            newTransaction().executeWithoutResult(outer -> {

                long connectionIdA =
                        getCurrentConnectionId();

                Meeting preloaded = meetingRepository
                        .findById(meetingId)
                        .orElseThrow();

                assertEquals(
                        originalStatus,
                        preloaded.getStatus()
                );

                assertTrue(entityManager.contains(preloaded));

                System.out.println(
                        "TRANSACTION A: Connection = "
                        + connectionIdA
                );

                System.out.println(
                        "TRANSACTION A: Original status = "
                        + preloaded.getStatus()
                );

                // Suspend Transaction A.
                // Transaction B updates and commits the status.

                changeStatusInIndependentTransaction(
                        meetingId,
                        originalStatus,
                        changedStatus,
                        connectionIdA
                );

                // Transaction A resumes.
                // Its previously loaded entity remains unchanged.

                assertEquals(
                        originalStatus,
                        preloaded.getStatus(),
                        "The preloaded entity has not been refreshed"
                );

                // Acquire a pessimistic write lock.

                Meeting locked = meetingRepository
                        .findByIdForUpdate(meetingId)
                        .orElseThrow();

                assertEquals(
                        connectionIdA,
                        getCurrentConnectionId()
                );

                // Hibernate reuses the existing managed entity.

                assertSame(
                        preloaded,
                        locked,
                        "The locked lookup should resolve to "
                        + "the existing managed entity instance"
                );

                assertEquals(
                        LockModeType.PESSIMISTIC_WRITE,
                        entityManager.getLockMode(locked)
                );

                System.out.println(
                        "TRANSACTION A: Status after locked lookup = "
                        + locked.getStatus()
                );

                boolean stale =
                        locked.getStatus() == originalStatus;

                System.out.println(
                        "TRANSACTION A: STALE AFTER LOCK = "
                        + stale
                );

                // Record the state before detachment.
                // Staleness is an observation of the provider's
                // behavior, not a universal JPA requirement.

                MeetingStatus statusBeforeDetach =
                        locked.getStatus();

                // Detach the previously managed entity.
                // The database lock remains held by Transaction A.

                entityManager.detach(locked);

                assertFalse(
                        entityManager.contains(locked),
                        "The old entity must no longer be managed"
                );

                // Perform another pessimistic locking lookup.

                Meeting refreshed = meetingRepository
                        .findByIdForUpdate(meetingId)
                        .orElseThrow();

                // Verify that a different Java object was loaded.

                assertNotSame(
                        locked,
                        refreshed,
                        "The fresh lookup must return "
                        + "a different entity instance"
                );

                // The detached object must remain unchanged.

                assertEquals(
                        statusBeforeDetach,
                        locked.getStatus(),
                        "The detached entity must retain "
                        + "its previous state"
                );

                // The new managed entity must contain
                // the latest committed database state.

                assertEquals(
                        changedStatus,
                        refreshed.getStatus(),
                        "Fresh locked lookup must retrieve "
                        + "the latest committed status"
                );

                assertTrue(
                        entityManager.contains(refreshed),
                        "The newly loaded entity must be managed"
                );

                assertFalse(
                        entityManager.contains(locked),
                        "The original entity must remain detached"
                );

                assertEquals(
                        LockModeType.PESSIMISTIC_WRITE,
                        entityManager.getLockMode(refreshed),
                        "The newly loaded entity must have "
                        + "a pessimistic write lock"
                );

                // Confirm that reloading did not switch transactions.

                assertEquals(
                        connectionIdA,
                        getCurrentConnectionId(),
                        "The reload must occur inside Transaction A"
                );

                System.out.println(
                        "TRANSACTION A: Old detached status = "
                        + locked.getStatus()
                );

                System.out.println(
                        "TRANSACTION A: New managed status = "
                        + refreshed.getStatus()
                );

                System.out.println(
                        "TRANSACTION A: Old entity is managed = "
                        + entityManager.contains(locked)
                );

                System.out.println(
                        "TRANSACTION A: New entity is managed = "
                        + entityManager.contains(refreshed)
                );

                System.out.println(
                        "TRANSACTION A: Lock mode = "
                        + entityManager.getLockMode(refreshed)
                );

                System.out.println(
                        "TRANSACTION A: Final connection = "
                        + getCurrentConnectionId()
                );

                // Transaction A does not need to commit any writes.

                outer.setRollbackOnly();

                System.out.println(
                        "TEST 2: DETACH AND LOCKED LOOKUP VERIFIED"
                );

            });

        } finally {

            // Transaction B committed independently.
            // Restore the original fixture state explicitly.

            restoreFixture(
                    meetingId,
                    originalStatus,
                    changedStatus
            );
        }

        assertEquals(
                originalStatus,
                readCommittedStatus(meetingId)
        );

        System.out.println(
                "TEST 2: ORIGINAL FIXTURE STATUS RESTORED"
        );
    }

    // ==================================================
    // TEST 3: Fresh locked lookup
    // ==================================================

    @Test
    void shouldReadLatestStatusWhenLockedLookupIsFirstEntityLoad() {

        Long meetingId = getFixtureId();

        MeetingStatus originalStatus =
                readCommittedStatus(meetingId);

        MeetingStatus changedStatus =
                alternativeStatus(originalStatus);

        try {

            newTransaction().executeWithoutResult(outer -> {

                long connectionIdA =
                        getCurrentConnectionId();

                // Establish an ordinary consistent read
                // WITHOUT loading a managed Meeting entity.

                MeetingStatus snapshotStatus =
                        entityManager.createQuery(
                                """
                                SELECT m.status
                                FROM Meeting m
                                WHERE m.id = :id
                                """,
                                MeetingStatus.class
                        )
                        .setParameter("id", meetingId)
                        .getSingleResult();

                assertEquals(
                        originalStatus,
                        snapshotStatus
                );

                System.out.println(
                        "TRANSACTION A: Connection = "
                        + connectionIdA
                );

                System.out.println(
                        "TRANSACTION A: Snapshot status = "
                        + snapshotStatus
                );

                // Transaction B commits a newer status.

                changeStatusInIndependentTransaction(
                        meetingId,
                        originalStatus,
                        changedStatus,
                        connectionIdA
                );

                // Repeat the ordinary scalar read.

                MeetingStatus repeatedSnapshotStatus =
                        entityManager.createQuery(
                                """
                                SELECT m.status
                                FROM Meeting m
                                WHERE m.id = :id
                                """,
                                MeetingStatus.class
                        )
                        .setParameter("id", meetingId)
                        .getSingleResult();

                System.out.println(
                        "TRANSACTION A: Repeated snapshot = "
                        + repeatedSnapshotStatus
                );

                // This assertion assumes MySQL's verified
                // REPEATABLE READ isolation level.

                assertEquals(
                        originalStatus,
                        repeatedSnapshotStatus,
                        "An ordinary consistent read should "
                        + "return the original transaction snapshot"
                );

                // First managed Meeting entity lookup.
                // A locking read should retrieve current state.

                Meeting locked = meetingRepository
                        .findByIdForUpdate(meetingId)
                        .orElseThrow();

                assertEquals(
                        changedStatus,
                        locked.getStatus(),
                        "First locked entity lookup must "
                        + "read current committed state"
                );

                assertTrue(entityManager.contains(locked));

                assertEquals(
                        LockModeType.PESSIMISTIC_WRITE,
                        entityManager.getLockMode(locked)
                );

                assertEquals(
                        connectionIdA,
                        getCurrentConnectionId()
                );

                System.out.println(
                        "TRANSACTION A: Fresh locked status = "
                        + locked.getStatus()
                );

                System.out.println(
                        "TRANSACTION A: Lock mode = "
                        + entityManager.getLockMode(locked)
                );

                outer.setRollbackOnly();

                System.out.println(
                        "TEST 3: FRESH LOCKED LOOKUP VERIFIED"
                );

            });

        } finally {

            restoreFixture(
                    meetingId,
                    originalStatus,
                    changedStatus
            );
        }

        assertEquals(
                originalStatus,
                readCommittedStatus(meetingId)
        );

        System.out.println(
                "TEST 3: ORIGINAL FIXTURE STATUS RESTORED"
        );
    }

    // ==================================================
    // HELPER 1: Independent transaction
    // ==================================================

    private TransactionTemplate newTransaction() {

        TransactionTemplate template =
                new TransactionTemplate(transactionManager);

        template.setPropagationBehavior(
                TransactionDefinition.PROPAGATION_REQUIRES_NEW
        );

        template.setTimeout(30);

        return template;
    }

    // ==================================================
    // HELPER 2: Read committed fixture status
    // ==================================================

    private MeetingStatus readCommittedStatus(Long meetingId) {

        return newTransaction().execute(status -> {

            Meeting meeting = meetingRepository
                    .findById(meetingId)
                    .orElseThrow();

            assertNotNull(
                    meeting.getStatus(),
                    "Fixture status must not be null"
            );

            return meeting.getStatus();
        });
    }

    // ==================================================
    // HELPER 3: Select a different temporary status
    // ==================================================

    private MeetingStatus alternativeStatus(
            MeetingStatus original
    ) {

        return original == MeetingStatus.ENDING
                ? MeetingStatus.LIVE
                : MeetingStatus.ENDING;
    }

    // ==================================================
    // HELPER 4: Commit status change independently
    // ==================================================

    private void changeStatusInIndependentTransaction(
            Long meetingId,
            MeetingStatus expectedStatus,
            MeetingStatus changedStatus,
            long outerConnectionId
    ) {

        newTransaction().executeWithoutResult(status -> {

            long innerConnectionId =
                    getCurrentConnectionId();

            assertNotEquals(
                    outerConnectionId,
                    innerConnectionId,
                    "The suspended and inner transactions "
                    + "must use different connections"
            );

            Meeting meeting = meetingRepository
                    .findByIdForUpdate(meetingId)
                    .orElseThrow();

            assertEquals(
                    expectedStatus,
                    meeting.getStatus()
            );

            meeting.setStatus(changedStatus);

            meetingRepository.saveAndFlush(meeting);

            System.out.println(
                    "TRANSACTION B: Connection = "
                    + innerConnectionId
            );

            System.out.println(
                    "TRANSACTION B: Updating status to "
                    + changedStatus
            );

        });

        System.out.println(
                "TRANSACTION B: COMMIT COMPLETED"
        );
    }

    // ==================================================
    // HELPER 5: Restore original fixture status
    // ==================================================

    private void restoreFixture(
            Long meetingId,
            MeetingStatus originalStatus,
            MeetingStatus temporaryStatus
    ) {

        newTransaction().executeWithoutResult(status -> {

            Meeting meeting = meetingRepository
                    .findByIdForUpdate(meetingId)
                    .orElseThrow();

            MeetingStatus currentStatus =
                    meeting.getStatus();

            if (currentStatus == originalStatus) {
                return;
            }

            assertEquals(
                    temporaryStatus,
                    currentStatus,
                    "Unexpected fixture modification; "
                    + "refusing to overwrite its status"
            );

            meeting.setStatus(originalStatus);

            meetingRepository.saveAndFlush(meeting);
        });
    }

    // ==================================================
    // HELPER 6: Current MySQL connection ID
    // ==================================================

    private long getCurrentConnectionId() {

        Number result = (Number) entityManager
                .createNativeQuery("SELECT CONNECTION_ID()")
                .getSingleResult();

        return result.longValue();
    }

    // ==================================================
    // HELPER 7: Configurable fixture
    // ==================================================

    private Long getFixtureId() {

        String property =
                System.getProperty("testMeetingId");

        assertNotNull(
                property,
                "Provide -DtestMeetingId"
        );

        Long meetingId = Long.valueOf(property);

        assertTrue(
                meetingId > 0,
                "Meeting ID must be positive"
        );

        return meetingId;
    }
}
