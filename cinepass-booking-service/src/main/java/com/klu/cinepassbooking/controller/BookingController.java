package com.klu.cinepassbooking.controller;

import com.klu.cinepassbooking.dto.PaymentRequest;
import com.klu.cinepassbooking.model.Booking;
import com.klu.cinepassbooking.service.BookingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/bookings")
@Tag(name = "Booking API", description = "Ticket booking, seat allocation, concurrency control, and cancellation APIs")
public class BookingController {

    @Autowired
    BookingService bookingService;

    @PostMapping
    @Operation(summary = "Book cinema tickets (High-Concurrency Safe)")
    public ResponseEntity<Object> createBooking(
            @Valid @RequestBody Booking booking,
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId) {
        if (booking.getUserId() == null && headerUserId != null && !headerUserId.trim().isEmpty()) {
            try {
                booking.setUserId(Long.parseLong(headerUserId));
            } catch (NumberFormatException ignored) {}
        }
        if (booking.getUserId() == null) {
            booking.setUserId(1L); // Default fallback demo user
        }
        Object result = bookingService.createBooking(booking);
        if (result instanceof Map<?, ?> map) {
            Object codeObj = map.get("code");
            int code = (codeObj instanceof Number) ? ((Number) codeObj).intValue() : 500;
            return new ResponseEntity<>(result, HttpStatus.valueOf(code));
        }
        return new ResponseEntity<>(result, HttpStatus.CREATED);
    }

    @GetMapping
    @Operation(summary = "Get all bookings")
    public ResponseEntity<List<Booking>> getAllBookings() {
        return ResponseEntity.ok(bookingService.getAllBookings());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get booking status by ID")
    public ResponseEntity<Booking> getBookingById(@PathVariable("id") Long id) {
        Booking booking = bookingService.getBookingById(id);
        if (booking != null) {
            return ResponseEntity.ok(booking);
        }
        return ResponseEntity.notFound().build();
    }

    @GetMapping("/user/{userId}")
    @Operation(summary = "Get all bookings for a user")
    public ResponseEntity<List<Booking>> getBookingsByUserId(@PathVariable("userId") Long userId) {
        return ResponseEntity.ok(bookingService.getBookingsByUserId(userId));
    }

    @GetMapping("/show/{showId}")
    @Operation(summary = "Get all bookings for a show")
    public ResponseEntity<List<Booking>> getBookingsByShowId(@PathVariable("showId") Long showId) {
        return ResponseEntity.ok(bookingService.getBookingsByShowId(showId));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a booking's seat count (adjusts show inventory by the difference)")
    public ResponseEntity<Object> updateBooking(
            @PathVariable("id") Long id,
            @RequestBody Map<String, Integer> body) {
        Object result = bookingService.updateBooking(id, body.get("seatsBooked"));
        if (result instanceof Map<?, ?> map) {
            Object codeObj = map.get("code");
            int code = (codeObj instanceof Number) ? ((Number) codeObj).intValue() : 500;
            return new ResponseEntity<>(result, HttpStatus.valueOf(code));
        }
        return ResponseEntity.ok(result);
    }

    @PostMapping("/{id}/pay")
    @Operation(summary = "Pay for a PENDING_PAYMENT booking (UPI or Card)",
            description = "Generates a transaction ID and confirms the booking. Pass simulateFailure=true to simulate a declined payment, which releases the held seats.")
    public ResponseEntity<Object> payForBooking(@PathVariable("id") Long id, @Valid @RequestBody PaymentRequest request) {
        Object result = bookingService.processPayment(id, request);
        if (result instanceof Map<?, ?> map) {
            Object codeObj = map.get("code");
            int code = (codeObj instanceof Number) ? ((Number) codeObj).intValue() : 500;
            return new ResponseEntity<>(result, HttpStatus.valueOf(code));
        }
        return ResponseEntity.ok(result);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Cancel booking and release seats back to inventory")
    public ResponseEntity<Object> cancelBooking(@PathVariable("id") Long id) {
        Object result = bookingService.cancelBooking(id);
        if (result instanceof Map<?, ?> map) {
            Object codeObj = map.get("code");
            int code = (codeObj instanceof Number) ? ((Number) codeObj).intValue() : 500;
            return new ResponseEntity<>(result, HttpStatus.valueOf(code));
        }
        return ResponseEntity.ok(result);
    }
}
