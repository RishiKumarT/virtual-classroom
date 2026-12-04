package com.rishi.classroom.integration;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import com.rishi.classroom.model.Meeting;
import com.rishi.classroom.model.MeetingStatus;
import com.rishi.classroom.repository.MeetingRepository;

import jakarta.persistence.EntityManager;

@SpringBootTest
@Transactional
@EnabledIfSystemProperty(
    named = "runDatabaseIntegration",
    matches = "true"
)
class MeetingStatusPersistenceIntegrationTest {

    @Autowired
    private MeetingRepository meetingRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    void shouldPersistAndRetrieveEndingStatus() {

        // Use an existing disposable test meeting
    	String fixtureId = System.getProperty("testMeetingId");

    	assertNotNull(fixtureId,"Provide a disposable meeting ID using -DtestMeetingId");

    	Long meetingId = Long.valueOf(fixtureId);

        Meeting meeting = meetingRepository.findById(meetingId)
        								   .orElseThrow(() -> new RuntimeException("Test meeting not found"));

        MeetingStatus originalStatus = meeting.getStatus();
        
        assertNotNull(originalStatus);

        assertNotEquals(MeetingStatus.ENDING,originalStatus,"Test meeting must not already have ENDING status");

        System.out.println("ORIGINAL STATUS: " + originalStatus);

        // Change the meeting status
        meeting.setStatus(MeetingStatus.ENDING);

        meetingRepository.saveAndFlush(meeting);

        // Remove cached entities from persistence context
        entityManager.clear();

        // Retrieve the meeting again from MySQL
        Meeting reloadedMeeting = meetingRepository.findById(meetingId)
                			     				   .orElseThrow();

        assertEquals(MeetingStatus.ENDING,reloadedMeeting.getStatus());

        System.out.println("RELOADED STATUS: " + reloadedMeeting.getStatus());

        System.out.println("ENDING PERSISTENCE TEST: PASSED");
    }
}