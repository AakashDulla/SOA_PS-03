package com.klu.cinepassbooking.repo;

import com.klu.cinepassbooking.model.Booking;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface BookingRepository extends JpaRepository<Booking, Long> {
    List<Booking> findByUserId(Long userId);
    List<Booking> findByShowId(Long showId);

    /**
     * Atomic CONFIRMED -> CANCELLED transition. Returns 1 only for the single caller that wins,
     * so concurrent cancel requests can never refund the same seats twice.
     */
    @Modifying(clearAutomatically = true)
    @Query("UPDATE Booking b SET b.bookingStatus = 'CANCELLED' WHERE b.bookingId = :id AND b.bookingStatus = 'CONFIRMED'")
    int markCancelled(@Param("id") Long id);

    /**
     * Atomic compare-and-set on the seat count. Succeeds only if the booking still has
     * {@code oldSeats} and is CONFIRMED, so concurrent updates cannot double-adjust inventory.
     */
    @Modifying(clearAutomatically = true)
    @Query("UPDATE Booking b SET b.seatsBooked = :newSeats WHERE b.bookingId = :id AND b.seatsBooked = :oldSeats AND b.bookingStatus = 'CONFIRMED'")
    int updateSeatsIfUnchanged(@Param("id") Long id, @Param("oldSeats") Integer oldSeats, @Param("newSeats") Integer newSeats);
}
