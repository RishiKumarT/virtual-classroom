package com.rishi.classroom.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.rishi.classroom.model.Meeting;
import com.rishi.classroom.model.Room;

import jakarta.persistence.LockModeType;

@Repository
public interface MeetingRepository extends JpaRepository<Meeting, Long> {
	
	List<Meeting> findByRoomOrderByScheduledStartTimeDesc(Room room);
	
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT m FROM Meeting m WHERE m.id = :meetingId")
	Optional<Meeting> findByIdForUpdate(@Param("meetingId") Long meetingId);
}
