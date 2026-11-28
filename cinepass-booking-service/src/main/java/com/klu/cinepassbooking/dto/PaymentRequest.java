package com.klu.cinepassbooking.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Request body for POST /api/bookings/{id}/pay.
 * simulateFailure lets the frontend/tests exercise the FAILED payment path on demand.
 */
public class PaymentRequest {

    @NotBlank(message = "Payment method is required")
    private String paymentMethod; // "UPI" or "CARD"

    private boolean simulateFailure = false;

    public PaymentRequest() {
    }

    public PaymentRequest(String paymentMethod, boolean simulateFailure) {
        this.paymentMethod = paymentMethod;
        this.simulateFailure = simulateFailure;
    }

    public String getPaymentMethod() {
        return paymentMethod;
    }

    public void setPaymentMethod(String paymentMethod) {
        this.paymentMethod = paymentMethod;
    }

    public boolean isSimulateFailure() {
        return simulateFailure;
    }

    public void setSimulateFailure(boolean simulateFailure) {
        this.simulateFailure = simulateFailure;
    }
}
