package com.rishi.classroom.service;

import java.util.List;

import com.rishi.classroom.dto.Announcement.AnnouncementResponse;
import com.rishi.classroom.dto.Announcement.CreateAnnouncementRequest;
import com.rishi.classroom.model.Announcement;

public interface AnnouncementService {
	
	AnnouncementResponse createAnnouncement(Long roomId, Long userId, CreateAnnouncementRequest request);
	
	AnnouncementResponse getAnnouncement(Long announcementId);
	
	String deleteAnnouncement(Long announcementId, Long userId);
	
	AnnouncementResponse updateAnnouncement(Long announcementId, Long userId, CreateAnnouncementRequest request);
	
	List<AnnouncementResponse> getAnnouncementsByRoom(Long roomId);

}
