
package com.rishi.classroom.integration;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rishi.classroom.service.LiveKitService;

import io.livekit.server.RoomServiceClient;
import livekit.LivekitModels;
import retrofit2.Response;

@SpringBootTest
@EnabledIfSystemProperty(
        named = "runLiveKitIntegration",
        matches = "true"
)
class LiveKitRoomClosureIntegrationTest {

    @Autowired
    private RoomServiceClient roomServiceClient;

    @Autowired
    private LiveKitService liveKitService;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void probeAlreadyAbsentRoom() throws IOException {

        String roomName = "a0413-probe-" + UUID.randomUUID();

        // Step 1: Create room
        var createResponse = roomServiceClient.createRoom(roomName).execute();

        assertTrue(createResponse.isSuccessful());

        // Step 2: Delete room
        Response<Void> firstDelete = roomServiceClient.deleteRoom(roomName).execute();

        assertTrue(firstDelete.isSuccessful());

        // Step 3: Verify room absence
        Response<List<LivekitModels.Room>> listResponse = roomServiceClient.listRooms(List.of(roomName)).execute();

        assertTrue(listResponse.isSuccessful());
        assertNotNull(listResponse.body());

        boolean roomExists = listResponse.body()
						                 .stream()
						                 .anyMatch(room -> roomName.equals(room.getName()));

        assertFalse(roomExists);

        // Step 4: Delete the already-absent room
        Response<Void> secondDelete = roomServiceClient.deleteRoom(roomName).execute();

        // Verify HTTP 404 response
        assertEquals(404, secondDelete.code());

        // Verify structured provider error
        assertNotNull(secondDelete.errorBody());

        JsonNode errorResponse = objectMapper.readTree(secondDelete.errorBody().string());

        assertEquals("not_found",errorResponse.path("code").asText());
    }

    @Test
    void testRepeatedRoomClosure() throws IOException {

        String roomName = "closure-test-" + UUID.randomUUID();

        // Create a disposable LiveKit room
        var createResponse = roomServiceClient.createRoom(roomName).execute();

        assertTrue(createResponse.isSuccessful());

        // First closure
        assertDoesNotThrow(() -> liveKitService.closeRoom(roomName));

        // Verify room absence
        Response<List<LivekitModels.Room>> response = roomServiceClient.listRooms(List.of(roomName)).execute();

        assertTrue(response.isSuccessful());
        assertNotNull(response.body());

        assertTrue(response.body()
			               .stream()
			               .noneMatch(room -> roomName.equals(room.getName())));

        // Close the already-absent room
        assertDoesNotThrow(() -> liveKitService.closeRoom(roomName));

        // Repeat once more
        assertDoesNotThrow(() -> liveKitService.closeRoom(roomName));
    }
}
