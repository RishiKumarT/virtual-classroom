package com.rishi.classroom.dto;

import static org.junit.jupiter.api.Assertions.*;

import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.JsonTest;

import com.rishi.classroom.dto.Meeting.MeetingResponse;
import com.rishi.classroom.dto.Meeting.MeetingStatusResponse;
import com.rishi.classroom.model.MeetingStatus;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@JsonTest
class MeetingStatusJsonTest {

    @Autowired
    private JsonMapper jsonMapper;

    static Stream<Arguments> meetingStatuses() {

        return Stream.of(
            Arguments.of(MeetingStatus.SCHEDULED, "SCHEDULED"),
            Arguments.of(MeetingStatus.LIVE, "LIVE"),
            Arguments.of(MeetingStatus.ENDED, "ENDED"),
            Arguments.of(MeetingStatus.CANCELLED, "CANCELLED"),
            Arguments.of(MeetingStatus.ENDING, "ENDING")
        );
    }

    @ParameterizedTest
    @MethodSource("meetingStatuses")
    void shouldSerializeMeetingStatus(MeetingStatus status,String expectedStatus) throws Exception {

        // Arrange
        MeetingResponse meetingResponse = MeetingResponse.builder()
									                     .status(status)
									                     .build();

        MeetingStatusResponse statusResponse = MeetingStatusResponse.builder()
												                    .status(status)
												                    .build();

        // Act
        String meetingJson = jsonMapper.writeValueAsString(meetingResponse);

        String statusJson = jsonMapper.writeValueAsString(statusResponse);

        // Parse JSON
        JsonNode meetingNode = jsonMapper.readTree(meetingJson);

        JsonNode statusNode = jsonMapper.readTree(statusJson);

     // Assert MeetingResponse
        assertTrue(meetingNode.path("status").isString());

        assertEquals(expectedStatus,meetingNode.path("status").stringValue());

        // Assert MeetingStatusResponse
        assertTrue(statusNode.path("status").isString());

        assertEquals(expectedStatus,statusNode.path("status").stringValue());
    }
}