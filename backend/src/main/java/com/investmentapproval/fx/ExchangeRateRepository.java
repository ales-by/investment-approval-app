package com.investmentapproval.fx;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

interface ExchangeRateRepository extends JpaRepository<ExchangeRate, String> {

	List<ExchangeRate> findAllByOrderByCurrency();

}
