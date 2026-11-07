package com.bns.bnsride.controller;

import com.bns.bnsride.model.*;
import com.bns.bnsride.repository.BookingRepository;
import com.bns.bnsride.service.NotificationService;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CommuteBookingTest {
    final BookingRepository bookings=mock(BookingRepository.class);
    final NotificationService notices=mock(NotificationService.class);
    final BookingController controller=new BookingController(null,null,bookings,notices,null);
    @Test void fullOrDuplicateRequestDoesNotWriteOrNotify(){
        var driver=new User();driver.setId(1L);
        var rider=new User();rider.setId(2L);
        var t=new Trip();t.setId(3L);t.setDriver(driver);t.setDepartureTime(LocalDateTime.now().plusDays(1));
        assertTrue(controller.requestSeat(t,rider,"Surda").getStatusCode().is4xxClientError());
        t.setAvailableSeats(1);
        when(bookings.existsByTripIdAndPassengerId(3L,2L)).thenReturn(true);
        assertTrue(controller.requestSeat(t,rider,"Surda").getStatusCode().is4xxClientError());
        verify(bookings,never()).save(any());verifyNoInteractions(notices);
        assertEquals(1,t.getAvailableSeats());
    }
}
