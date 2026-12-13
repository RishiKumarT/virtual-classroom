package com.rishi.classroom.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import com.rishi.classroom.model.Meeting;
import com.rishi.classroom.repository.MeetingRepository;

@SpringBootTest
@Transactional
@EnabledIfSystemProperty(
        named = "runDatabaseIntegration",
        matches = "true"
)
class MeetingRepositoryLockIntegrationTest {

    @Autowired
    private MeetingRepository meetingRepository;
    

    @Test
    void shouldRetrieveExistingMeetingWithPessimisticWriteLock() {

        // Arrange
        String fixtureId = System.getProperty("testMeetingId");

        assertNotNull(fixtureId,"Provide a disposable meeting ID using -DtestMeetingId");

        Long meetingId = Long.valueOf(fixtureId);

        // Act
        Optional<Meeting> result = meetingRepository.findByIdForUpdate(meetingId);

        // Assert
        assertTrue(result.isPresent(),"Test meeting must exist");

        Meeting meeting = result.orElseThrow();

        assertEquals(meetingId, meeting.getId());

        System.out.println("LOCKED MEETING ID: " + meeting.getId());

        System.out.println("MEETING STATUS: " + meeting.getStatus());

        System.out.println("LOCKED MEETING RETRIEVAL TEST: PASSED");
    }
    
    
    
    @Test
    void shouldReturnEmptyWhenMeetingDoesNotExist() {

        // Arrange
        String fixtureId = System.getProperty("missingMeetingId");

        assertNotNull(fixtureId,"Provide a nonexistent meeting ID using -DmissingMeetingId");

        Long meetingId = Long.valueOf(fixtureId);

        // Act
        Optional<Meeting> result = meetingRepository.findByIdForUpdate(meetingId);

        // Assert
        assertTrue(result.isEmpty(),"Expected no meeting for ID: " + meetingId);

        System.out.println("MISSING MEETING ID: " + meetingId);

        System.out.println("RESULT PRESENT: " + result.isPresent());

        System.out.println("MISSING MEETING LOCK TEST: PASSED");
    }   
}