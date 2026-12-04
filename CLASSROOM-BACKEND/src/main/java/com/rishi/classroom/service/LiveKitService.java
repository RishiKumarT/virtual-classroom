package com.rishi.classroom.service;

import com.rishi.classroom.dto.LiveKit.JoinMeetingResponse;

public interface LiveKitService {
	JoinMeetingResponse generateToken(Long userId, String userName, String roomName);
	
	void muteParticipantAudio(String roomName, String participantIdentity);
	
	void disableParticipantVideo(String roomName, String participantIdentity);
	
	int disableAllParticipantVideos(String roomName, String ownerIdentity);
	
	// Closes the specified LiveKit media room and disconnects its connected participants
	// Normal return indicates that LiveKit accepted the closure request or the specified room was confirmed to be absent.
	void closeRoom(String roomName);
}
