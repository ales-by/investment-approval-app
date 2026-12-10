package com.investmentapproval.investment;

import java.math.BigDecimal;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** Request body for creating an application. The requester comes from the token, never from the body. */
record NewApplication(@NotBlank @Size(max = 200) String title, @NotBlank @Size(max = 4000) String description,
		@NotNull @Positive @Digits(integer = 17, fraction = 2) BigDecimal amount,
		@NotNull @Pattern(regexp = "[A-Z]{3}") String currency, @NotNull Long categoryId,
		@NotNull Long costCenterId) {
}
