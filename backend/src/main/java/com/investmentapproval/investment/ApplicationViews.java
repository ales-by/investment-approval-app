package com.investmentapproval.investment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import com.investmentapproval.catalog.CostCenter;

import org.springframework.data.domain.Page;

/** Response bodies. Entities never leave the service layer. */
final class ApplicationViews {

	private ApplicationViews() {
	}

	record Summary(UUID id, String title, BigDecimal amount, String currency, BigDecimal amountUsd,
			ApplicationStatus status, int approvals, int requiredApprovals, String requestedBy, Instant createdAt) {

		static Summary from(InvestmentApplication a) {
			return new Summary(a.getId(), a.getTitle(), a.getAmount(), a.getCurrency(), a.amountUsd(), a.getStatus(),
					a.approvals(), a.getRequiredApprovals(), a.getRequestedBy(), a.getCreatedAt());
		}

	}

	record Detail(UUID id, String title, String description, BigDecimal amount, String currency, BigDecimal usdRate,
			BigDecimal amountUsd, Ref category, Ref costCenter, ApplicationStatus status, int approvals,
			int requiredApprovals, String requestedBy, Instant createdAt, Instant finalizedAt,
			List<DecisionView> decisions) {

		static Detail from(InvestmentApplication a) {
			CostCenter costCenter = a.getCostCenter();
			return new Detail(a.getId(), a.getTitle(), a.getDescription(), a.getAmount(), a.getCurrency(),
					a.getUsdRate(), a.amountUsd(),
					new Ref(costCenter.getCategory().getId(), costCenter.getCategory().getCode(),
							costCenter.getCategory().getName()),
					new Ref(costCenter.getId(), costCenter.getCode(), costCenter.getName()), a.getStatus(),
					a.approvals(), a.getRequiredApprovals(), a.getRequestedBy(), a.getCreatedAt(), a.getFinalizedAt(),
					a.getDecisions().stream().map(DecisionView::from).toList());
		}

	}

	record Ref(long id, String code, String name) {
	}

	record DecisionView(String approver, DecisionType type, String comment, Instant createdAt) {

		static DecisionView from(Decision d) {
			return new DecisionView(d.getApprover(), d.getType(), d.getComment(), d.getCreatedAt());
		}

	}

	record PageView<T>(List<T> items, int page, int size, long totalElements, int totalPages) {

		static <E, T> PageView<T> from(Page<E> page, Function<E, T> mapper) {
			return new PageView<>(page.getContent().stream().map(mapper).toList(), page.getNumber(), page.getSize(),
					page.getTotalElements(), page.getTotalPages());
		}

	}

	record CurrencyView(String code, BigDecimal usdRate, BigDecimal maxAmount) {
	}

}
