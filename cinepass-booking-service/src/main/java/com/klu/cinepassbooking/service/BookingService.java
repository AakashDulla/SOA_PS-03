package com.klu.cinepassbooking.service;

import com.klu.cinepassbooking.dto.PaymentRequest;
import com.klu.cinepassbooking.model.Booking;
import com.klu.cinepassbooking.repo.BookingRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
public class BookingService {

    @Autowired
    BookingRepository bookingRepository;

    @Autowired
    RestTemplate restTemplate;

    @Value("${show.service.url:http://CINEPASS-SHOW-SERVICE/api/shows}")
    private String showServiceUrl;

    @Value("${booking.price-per-seat:14.00}")
    private double pricePerSeat;

    @Value("${booking.booking-fee-per-seat:1.50}")
    private double bookingFeePerSeat;

    private static final Set<String> SUPPORTED_PAYMENT_METHODS = Set.of("UPI", "CARD");

    // Anti-Bot in-flight concurrency lock per user
    private final java.util.concurrent.ConcurrentHashMap<Long, Long> activeUserBookings = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * High-Concurrency Ticket Booking & Rush-Time Fair Allocation Engine.
     * 
     * Algorithm Rules:
     * 1. Fair Anti-Hoarding Quota: Maximum 6 seats per transaction during high demand.
     * 2. Anti-Bot Concurrency Throttling: Prevents parallel automated script spamming per user.
     * 3. Database Atomic Reservation: Conditional row-level lock decrement on PostgreSQL.
     */
    @Transactional
    public Object createBooking(Booking booking) {
        if (booking.getSeatsBooked() == null || booking.getSeatsBooked() <= 0) {
            Map<String, Object> error = new HashMap<>();
            error.put("code", 400);
            error.put("message", "Seats booked must be at least 1");
            return error;
        }

        // Rule 1: Anti-Scalping & Fair Rush-Hour Quota (Max 6 seats per transaction)
        if (booking.getSeatsBooked() > 6) {
            Map<String, Object> error = new HashMap<>();
            error.put("code", 400);
            error.put("message", "Fair Booking Policy: Maximum 6 tickets allowed per transaction during high demand.");
            return error;
        }

        // Rule 2: Anti-Bot In-Flight User Lock (Rate limit spam from same user ID)
        if (booking.getUserId() == null || booking.getShowId() == null) {
            Map<String, Object> error = new HashMap<>();
            error.put("code", 400);
            error.put("message", "User ID and show ID are required");
            return error;
        }

        Long userId = booking.getUserId();
        Long lastRequestTime = activeUserBookings.get(userId);
        long now = System.currentTimeMillis();
        if (lastRequestTime != null && (now - lastRequestTime) < 400) {
            Map<String, Object> rateLimit = new HashMap<>();
            rateLimit.put("code", 429);
            rateLimit.put("message", "Rush throttle: Parallel rapid requests detected. Please wait a moment.");
            return rateLimit;
        }
        activeUserBookings.put(userId, now);

        try {
            // Call Show Service to reserve seats atomically
            String url = showServiceUrl + "/" + booking.getShowId() + "/book?seats=" + booking.getSeatsBooked();
            ResponseEntity<Map> response = restTemplate.postForEntity(url, null, Map.class);

            if (response.getStatusCode() == HttpStatus.OK) {
                booking.setBookingStatus("PENDING_PAYMENT");
                booking.setTotalAmount(calculateTotalAmount(booking.getSeatsBooked()));
                try {
                    return bookingRepository.save(booking);
                } catch (RuntimeException dbEx) {
                    // Seats were already reserved in Show Service; give them back so inventory is not leaked.
                    releaseSeatsQuietly(booking.getShowId(), booking.getSeatsBooked());
                    throw dbEx;
                }
            } else {
                Map<String, Object> conflict = new HashMap<>();
                conflict.put("code", 409);
                conflict.put("message", "Insufficient seats available");
                return conflict;
            }
        } catch (HttpClientErrorException.Conflict ex) {
            Map<String, Object> conflict = new HashMap<>();
            conflict.put("code", 409);
            conflict.put("message", "Insufficient seats available for Show #" + booking.getShowId());
            return conflict;
        } catch (Exception ex) {
            Map<String, Object> err = new HashMap<>();
            err.put("code", 500);
            err.put("message", "Show Service communication error: " + ex.getMessage());
            return err;
        } finally {
            // Clean up old entries from activeUserBookings map periodically
            if (activeUserBookings.size() > 500) {
                activeUserBookings.entrySet().removeIf(e -> (now - e.getValue()) > 5000);
            }
        }
    }

    private double calculateTotalAmount(int seatsBooked) {
        return Math.round((seatsBooked * (pricePerSeat + bookingFeePerSeat)) * 100.0) / 100.0;
    }

    public Booking getBookingById(Long id) {
        return bookingRepository.findById(id).orElse(null);
    }

    public List<Booking> getAllBookings() {
        return bookingRepository.findAll();
    }

    public List<Booking> getBookingsByUserId(Long userId) {
        return bookingRepository.findByUserId(userId);
    }

    public List<Booking> getBookingsByShowId(Long showId) {
        return bookingRepository.findByShowId(showId);
    }

    /**
     * Update the seat count of a CONFIRMED booking and adjust show inventory by the difference.
     * Increasing seats reserves the extra seats in Show Service; decreasing releases them.
     * The seat change is claimed with a compare-and-set first, and rolled back if inventory fails.
     */
    @Transactional
    public Object updateBooking(Long id, Integer newSeats) {
        if (newSeats == null || newSeats <= 0) {
            return serviceResponse(400, "Seats booked must be at least 1");
        }
        if (newSeats > 6) {
            return serviceResponse(400, "Fair Booking Policy: Maximum 6 tickets allowed per transaction during high demand.");
        }

        Optional<Booking> opt = bookingRepository.findById(id);
        if (opt.isEmpty()) {
            return serviceResponse(404, "Booking not found");
        }
        Booking existing = opt.get();
        if (!"CONFIRMED".equals(existing.getBookingStatus())) {
            return serviceResponse(400, "Only CONFIRMED bookings can be updated");
        }

        Integer oldSeats = existing.getSeatsBooked();
        int delta = newSeats - oldSeats;
        if (delta == 0) {
            return existing;
        }

        // Claim the change atomically; fails if a concurrent request already changed the seats.
        int claimed = bookingRepository.updateSeatsIfUnchanged(id, oldSeats, newSeats);
        if (claimed == 0) {
            return serviceResponse(409, "Booking was modified by another request. Please retry.");
        }

        try {
            adjustShowSeats(existing.getShowId(), delta);
        } catch (HttpClientErrorException.Conflict ex) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return serviceResponse(409, "Insufficient seats available for Show #" + existing.getShowId());
        } catch (Exception ex) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return serviceError("Show Service communication error: " + ex.getMessage());
        }

        return bookingRepository.findById(id).orElse(existing);
    }

    /** Positive delta reserves seats in Show Service; negative delta releases them. */
    private void adjustShowSeats(Long showId, int delta) {
        String url = delta > 0
                ? showServiceUrl + "/" + showId + "/book?seats=" + delta
                : showServiceUrl + "/" + showId + "/cancel?seats=" + (-delta);
        restTemplate.postForEntity(url, null, Map.class);
    }

    /**
     * Process payment for a PENDING_PAYMENT booking (UPI or Card). On success the booking moves to
     * CONFIRMED. With simulateFailure=true it moves to FAILED instead and the held seats are released
     * back to Show Service, mirroring a real gateway declining the charge.
     * The PENDING_PAYMENT -> {CONFIRMED|FAILED} transition is claimed atomically, so a duplicate
     * Pay Now click (or a retry) can never charge/process the same booking twice.
     */
    @Transactional
    public Object processPayment(Long id, PaymentRequest request) {
        if (request.getPaymentMethod() == null || !SUPPORTED_PAYMENT_METHODS.contains(request.getPaymentMethod().trim().toUpperCase())) {
            return serviceResponse(400, "Unsupported payment method. Use UPI or CARD.");
        }
        String method = request.getPaymentMethod().trim().toUpperCase();

        Optional<Booking> opt = bookingRepository.findById(id);
        if (opt.isEmpty()) {
            return serviceResponse(404, "Booking not found");
        }
        Booking existing = opt.get();
        if (!"PENDING_PAYMENT".equals(existing.getBookingStatus())) {
            return serviceResponse(409, "Booking is not awaiting payment (current status: " + existing.getBookingStatus() + ")");
        }

        String transactionId = "TXN-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();

        if (request.isSimulateFailure()) {
            int claimed = bookingRepository.processPayment(id, "FAILED", method, transactionId);
            if (claimed == 0) {
                return serviceResponse(409, "Booking was already processed");
            }
            // Payment declined: release the seats held since booking creation.
            releaseSeatsQuietly(existing.getShowId(), existing.getSeatsBooked());

            Map<String, Object> failure = new HashMap<>();
            failure.put("code", 402);
            failure.put("message", "Payment declined. Seats have been released back to inventory.");
            failure.put("bookingId", id);
            failure.put("bookingStatus", "FAILED");
            failure.put("transactionId", transactionId);
            failure.put("paymentMethod", method);
            return failure;
        }

        int claimed = bookingRepository.processPayment(id, "CONFIRMED", method, transactionId);
        if (claimed == 0) {
            return serviceResponse(409, "Booking was already processed");
        }
        return bookingRepository.findById(id).orElse(existing);
    }

    @Transactional
    public Object cancelBooking(Long id) {
        Optional<Booking> opt = bookingRepository.findById(id);
        if (opt.isEmpty()) {
            Map<String, Object> err = new HashMap<>();
            err.put("code", 404);
            err.put("message", "Booking not found");
            return err;
        }

        Booking existing = opt.get();
        String statusBeforeCancel = existing.getBookingStatus();

        // Atomic status flip: only one concurrent cancel request can win, preventing double refunds.
        int updated = bookingRepository.markCancelled(id);
        if (updated == 0) {
            Map<String, Object> err = new HashMap<>();
            err.put("code", 400);
            err.put("message", "CANCELLED".equals(statusBeforeCancel)
                    ? "Booking is already cancelled"
                    : "Only CONFIRMED or PENDING_PAYMENT bookings can be cancelled");
            return err;
        }

        // Refund seats to Show Service
        try {
            String url = showServiceUrl + "/" + existing.getShowId() + "/cancel?seats=" + existing.getSeatsBooked();
            ResponseEntity<Map> response = restTemplate.postForEntity(url, null, Map.class);
            if (!response.getStatusCode().is2xxSuccessful()) {
                TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
                return serviceError("Show Service could not release seats");
            }
        } catch (Exception e) {
            // Roll back the CANCELLED flag so the booking stays CONFIRMED and can be retried.
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return serviceError("Show Service communication error: " + e.getMessage());
        }

        return bookingRepository.findById(id).orElse(existing);
    }

    private void releaseSeatsQuietly(Long showId, Integer seats) {
        try {
            restTemplate.postForEntity(showServiceUrl + "/" + showId + "/cancel?seats=" + seats, null, Map.class);
        } catch (Exception ignored) {
            // best-effort compensation
        }
    }

    private Map<String, Object> serviceError(String message) {
        Map<String, Object> error = new HashMap<>();
        error.put("code", 502);
        error.put("message", message);
        return error;
    }

    private Map<String, Object> serviceResponse(int code, String message) {
        Map<String, Object> response = new HashMap<>();
        response.put("code", code);
        response.put("message", message);
        return response;
    }
}

