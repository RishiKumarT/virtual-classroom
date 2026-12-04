package com.rishi.classroom.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.rishi.classroom.config.LiveKitProperties;

import io.livekit.server.RoomServiceClient;
import livekit.LivekitModels;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Response;


@ExtendWith(MockitoExtension.class)
class LiveKitServiceImplTest {

    @Mock
    private RoomServiceClient roomServiceClient;

    @Mock
    private Call<Void> deleteCall;
    
    @Mock
    private Call<List<LivekitModels.Room>> listCall;

    private LiveKitServiceImpl liveKitService;

    @BeforeEach
    void setUp() {

        liveKitService = new LiveKitServiceImpl(new LiveKitProperties(), roomServiceClient);
    }

    @Test
    void shouldCloseRoomSuccessfullyWithoutLookup() throws IOException {

        // Arrange
        String roomName = "meeting-42";

        when(roomServiceClient.deleteRoom(roomName)).thenReturn(deleteCall);

        when(deleteCall.execute()).thenReturn(Response.<Void>success(null));

        // Act and Assert
        assertDoesNotThrow(() -> liveKitService.closeRoom(roomName));

        // Verify interactions
        verify(roomServiceClient, times(1)).deleteRoom(roomName);

        verify(deleteCall, times(1)).execute();

        verify(roomServiceClient, never()).listRooms(anyList());

        verify(roomServiceClient, never()).listRooms();
    }
    
    @ParameterizedTest
    @ValueSource(ints = {401, 403, 500})
    void shouldThrowWhenDeletionFails(int statusCode)throws IOException {

        // Arrange
        String roomName = "meeting-42";

        when(roomServiceClient.deleteRoom(roomName)).thenReturn(deleteCall);

        when(deleteCall.execute()).thenReturn(Response.error(statusCode,ResponseBody.create(null, "Provider error")));

        // Act
        RuntimeException exception = assertThrows(RuntimeException.class,() -> liveKitService.closeRoom(roomName));

        // Assert
        assertTrue(exception.getMessage().contains(String.valueOf(statusCode)));

        verify(roomServiceClient).deleteRoom(roomName);
        verify(deleteCall).execute();

        verify(roomServiceClient, never()).listRooms(anyList());
        verify(roomServiceClient, never()).listRooms();
    }
    
    
    @Test
    void shouldReturnNormallyWhenRoomIsAbsent() throws IOException {

        String roomName = "meeting-42";

        when(roomServiceClient.deleteRoom(roomName)).thenReturn(deleteCall);

        when(deleteCall.execute())
                .thenReturn(Response.error(404,ResponseBody.create(null, "Room not found")));

        when(roomServiceClient.listRooms(List.of(roomName))).thenReturn(listCall);

        when(listCall.execute()).thenReturn(Response.success(List.of()));

        assertDoesNotThrow(() -> liveKitService.closeRoom(roomName));

        verify(roomServiceClient).deleteRoom(roomName);
        verify(deleteCall).execute();

        verify(roomServiceClient).listRooms(List.of(roomName));
        verify(listCall).execute();
    }
    
    
    @Test
    void shouldThrowWhenRoomStillExists() throws IOException {

        String roomName = "meeting-42";

        LivekitModels.Room room = LivekitModels.Room.newBuilder()
							                        .setName(roomName)
							                        .build();

        when(roomServiceClient.deleteRoom(roomName)).thenReturn(deleteCall);

        when(deleteCall.execute()).thenReturn(Response.error(404,ResponseBody.create(null, "Not found")));

        when(roomServiceClient.listRooms(List.of(roomName))).thenReturn(listCall);

        when(listCall.execute()).thenReturn(Response.success(List.of(room)));

        RuntimeException exception = assertThrows(RuntimeException.class,() -> liveKitService.closeRoom(roomName));

        assertTrue(exception.getMessage().contains("404"));

        verify(roomServiceClient).deleteRoom(roomName);
        verify(deleteCall).execute();
        verify(roomServiceClient).listRooms(List.of(roomName));
        verify(listCall).execute();
    }
    
    @Test
    void shouldThrowWhenRoomLookupFails() throws IOException {

        String roomName = "meeting-42";

        when(roomServiceClient.deleteRoom(roomName)).thenReturn(deleteCall);

        when(deleteCall.execute()).thenReturn(Response.error(404,ResponseBody.create(null, "Room not found")));

        when(roomServiceClient.listRooms(List.of(roomName))).thenReturn(listCall);

        when(listCall.execute()).thenReturn(Response.error(503,ResponseBody.create(null, "Service unavailable")));

        RuntimeException exception = assertThrows(RuntimeException.class, () -> liveKitService.closeRoom(roomName));

        assertTrue(exception.getMessage().contains("503"));

        verify(roomServiceClient).listRooms(List.of(roomName));
        verify(listCall).execute();
    }
    
    
    
    @Test
    void shouldThrowWhenLookupBodyIsNull() throws IOException {

        String roomName = "meeting-42";

        when(roomServiceClient.deleteRoom(roomName)).thenReturn(deleteCall);

        when(deleteCall.execute()).thenReturn(Response.error(404,ResponseBody.create(null, "Room not found")));

        when(roomServiceClient.listRooms(List.of(roomName))).thenReturn(listCall);

        when(listCall.execute()).thenReturn(Response.<List<LivekitModels.Room>>success(null));

        RuntimeException exception = assertThrows(RuntimeException.class, () -> liveKitService.closeRoom(roomName)
        );

        assertTrue(exception.getMessage().contains("body"));

        verify(roomServiceClient).listRooms(List.of(roomName));
        verify(listCall).execute();
    }
    
    
    @Test
    void shouldPreserveIOExceptionDuringDeletion()
            throws IOException {

        String roomName = "meeting-42";

        IOException originalException = new IOException("Connection refused");

        when(roomServiceClient.deleteRoom(roomName)).thenReturn(deleteCall);

        when(deleteCall.execute()).thenThrow(originalException);

        RuntimeException exception = assertThrows(RuntimeException.class,() -> liveKitService.closeRoom(roomName));

        assertSame(originalException, exception.getCause());

        verify(roomServiceClient).deleteRoom(roomName);
        verify(deleteCall).execute();

        verify(roomServiceClient, never()).listRooms(anyList());
        verify(roomServiceClient, never()).listRooms();
    }
    
    @Test
    void shouldPreserveIOExceptionDuringLookup() throws IOException {

        String roomName = "meeting-42";

        IOException originalException = new IOException("Connection timed out");

        when(roomServiceClient.deleteRoom(roomName)).thenReturn(deleteCall);

        when(deleteCall.execute()).thenReturn(Response.error(404,ResponseBody.create(null, "Room not found")));

        when(roomServiceClient.listRooms(List.of(roomName))).thenReturn(listCall);

        when(listCall.execute()).thenThrow(originalException);

        RuntimeException exception = assertThrows(RuntimeException.class,() -> liveKitService.closeRoom(roomName));

        assertSame(originalException, exception.getCause());

        verify(roomServiceClient).deleteRoom(roomName);
        verify(deleteCall).execute();
        verify(roomServiceClient).listRooms(List.of(roomName));
        verify(listCall).execute();
    }
    
    
}