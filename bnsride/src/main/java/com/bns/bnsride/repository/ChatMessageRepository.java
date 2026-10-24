package com.bns.bnsride.repository;

import com.bns.bnsride.model.ChatMessage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    List<ChatMessage> findByBookingIdAndIdGreaterThanOrderByIdAsc(Long bookingId, Long afterId);
}