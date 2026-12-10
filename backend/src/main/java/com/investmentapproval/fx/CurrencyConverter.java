package com.investmentapproval.fx;

import java.math.BigDecimal;
import java.util.List;

import com.investmentapproval.common.InvalidRequestException;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CurrencyConverter {

	private final ExchangeRateRepository rates;

	CurrencyConverter(ExchangeRateRepository rates) {
		this.rates = rates;
	}

	/**
	 * Values {@code amount} in USD. Rejects unsupported currencies and amounts with more
	 * decimals than the currency has.
	 */
	public UsdQuote quote(BigDecimal amount, String currency) {
		CurrencyRate rate = rates.findById(currency)
			.map(ExchangeRate::toRate)
			.orElseThrow(() -> new InvalidRequestException("Unsupported currency: " + currency));
		if (amount.stripTrailingZeros().scale() > rate.fractionDigits()) {
			throw new InvalidRequestException(
					currency + " amounts allow at most " + rate.fractionDigits() + " decimal places");
		}
		return new UsdQuote(amount, rate);
	}

	public List<CurrencyRate> supportedRates() {
		return rates.findAllByOrderByCurrency().stream().map(ExchangeRate::toRate).toList();
	}

}
