package com.rishi.classroom.dto.Announcement;

import java.time.LocalDateTime;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class AnnouncementResponse {
	private Long id;
    private Long roomId;

    private UserSummaryResponse createdBy;

    private String title;
    private String content;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
