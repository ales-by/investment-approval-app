package com.investmentapproval.fx;

import java.math.BigDecimal;

/** An amount in a supported currency together with the rate used to value it in USD. */
public record UsdQuote(BigDecimal amount, CurrencyRate rate) {

	public BigDecimal amountUsd() {
		return rate.toUsd(amount);
	}

}
