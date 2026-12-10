package com.investmentapproval.fx;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;

/** USD value of one unit of {@code currency}. */
public record CurrencyRate(String currency, BigDecimal usdRate) {

	public int fractionDigits() {
		return Currency.getInstance(currency).getDefaultFractionDigits();
	}

	/** Exact product, never rounded: approval rules must see the true USD value. */
	public BigDecimal toUsd(BigDecimal amount) {
		return amount.multiply(usdRate);
	}

	/** Largest amount in this currency whose USD value does not exceed {@code usd}. */
	public BigDecimal fromUsdRoundedDown(BigDecimal usd) {
		return usd.divide(usdRate, fractionDigits(), RoundingMode.FLOOR);
	}

}
