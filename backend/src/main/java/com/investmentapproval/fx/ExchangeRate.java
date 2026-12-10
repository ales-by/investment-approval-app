package com.investmentapproval.fx;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "exchange_rate")
class ExchangeRate {

	@Id
	private String currency;

	@Column(name = "usd_rate", nullable = false)
	private BigDecimal usdRate;

	@Column(name = "as_of", nullable = false)
	private LocalDate asOf;

	protected ExchangeRate() {
	}

	CurrencyRate toRate() {
		return new CurrencyRate(currency, usdRate);
	}

}
