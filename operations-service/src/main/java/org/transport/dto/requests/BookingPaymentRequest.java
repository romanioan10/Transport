package org.transport.dto.requests;

import jakarta.validation.constraints.*;
import org.transport.model.PaymentStatus;
import java.math.BigDecimal;

public record BookingPaymentRequest(
        @NotNull @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal priceAmount,
        @NotBlank @Pattern(regexp = "[A-Z]{3}") String currency,
        @NotNull PaymentStatus paymentStatus) {}
