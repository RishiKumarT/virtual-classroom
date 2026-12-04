package com.rishi.classroom.integration;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.rishi.classroom.service.LiveKitService;

import io.livekit.server.RoomServiceClient;
import livekit.LivekitModels;
import retrofit2.Response;

@SpringBootTest
class LiveKitRoomClosureIntegrationTest {

    @Autowired
    private RoomServiceClient roomServiceClient;
    
    @Autowired
    private LiveKitService liveKitService;

    @Test
    void probeAlreadyAbsentRoom() throws IOException {

        String roomName = "a0413-probe-" + UUID.randomUUID();

        // Step 1: Create room
        var createResponse = roomServiceClient.createRoom(roomName).execute();

        System.out.println("CREATE STATUS: " + createResponse.code());

        assertTrue(createResponse.isSuccessful());

        // Step 2: Delete room
        Response<Void> firstDelete = roomServiceClient.deleteRoom(roomName).execute();

        System.out.println("FIRST DELETE STATUS: " + firstDelete.code());

        assertTrue(firstDelete.isSuccessful());

        // Step 3: Verify absence
        Response<List<LivekitModels.Room>> listResponse = roomServiceClient.listRooms(List.of(roomName)).execute();

        System.out.println("LIST STATUS: "+ listResponse.code());

        assertTrue(listResponse.isSuccessful());
        assertNotNull(listResponse.body());

        boolean roomExists = listResponse.body()
						                 .stream()
						                 .anyMatch(room -> roomName.equals(room.getName()));

        System.out.println("ROOM EXISTS: " + roomExists);

        assertFalse(roomExists);

        // Step 4: Delete the already-absent room
        Response<Void> secondDelete = roomServiceClient.deleteRoom(roomName).execute();

        System.out.println("SECOND DELETE STATUS: " + secondDelete.code());

        System.out.println("SECOND DELETE SUCCESSFUL: " + secondDelete.isSuccessful());

        if (secondDelete.errorBody() != null) {
            System.out.println("SECOND DELETE ERROR BODY: "+ secondDelete.errorBody().string());
        }
    }
    
    
    @Test
    void testRepeatedRoomClosure() throws IOException {

        String roomName = "closure-test-" + UUID.randomUUID();

        // Create a disposable LiveKit room
        var createResponse =
                roomServiceClient.createRoom(roomName).execute();

        assertTrue(createResponse.isSuccessful());

        // First closure
        assertDoesNotThrow(() -> liveKitService.closeRoom(roomName));

        System.out.println("FIRST CLOSURE: SUCCESS");

        // Verify room absence
        Response<List<LivekitModels.Room>> response =
                roomServiceClient.listRooms(List.of(roomName)).execute();

        assertTrue(response.isSuccessful());
        assertNotNull(response.body());

        assertTrue(response.body()
                           .stream()
                           .noneMatch(room -> roomName.equals(room.getName())));

        // Close the already-absent room
        assertDoesNotThrow(() -> liveKitService.closeRoom(roomName));

        System.out.println("SECOND CLOSURE: SUCCESS");

        // Repeat once more
        assertDoesNotThrow(() -> liveKitService.closeRoom(roomName));

        System.out.println("THIRD CLOSURE: SUCCESS");
    }
}