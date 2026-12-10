package com.investmentapproval.investment;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.investmentapproval.catalog.CatalogService;
import com.investmentapproval.catalog.CostCenter;
import com.investmentapproval.common.NotFoundException;
import com.investmentapproval.fx.CurrencyConverter;
import com.investmentapproval.fx.UsdQuote;
import com.investmentapproval.identity.ApproverDirectory;
import com.investmentapproval.identity.CurrentUser;
import com.investmentapproval.identity.Role;
import com.investmentapproval.investment.ApplicationViews.CurrencyView;
import com.investmentapproval.investment.ApplicationViews.Detail;
import com.investmentapproval.investment.ApplicationViews.PageView;
import com.investmentapproval.investment.ApplicationViews.Summary;
import com.investmentapproval.notification.OutboxWriter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ApplicationService {

	private static final Logger log = LoggerFactory.getLogger(ApplicationService.class);

	private final ApplicationRepository applications;

	private final CurrencyConverter converter;

	private final CatalogService catalog;

	private final ApproverDirectory approvers;

	private final OutboxWriter outbox;

	private final MeterRegistry meters;

	private final Clock clock;

	ApplicationService(ApplicationRepository applications, CurrencyConverter converter, CatalogService catalog,
			ApproverDirectory approvers, OutboxWriter outbox, MeterRegistry meters, Clock clock) {
		this.applications = applications;
		this.converter = converter;
		this.catalog = catalog;
		this.approvers = approvers;
		this.outbox = outbox;
		this.meters = meters;
		this.clock = clock;
	}

	@Transactional
	Detail submit(CurrentUser requester, NewApplication request) {
		UsdQuote quote = converter.quote(request.amount(), request.currency());
		CostCenter costCenter = catalog.costCenterInCategory(request.categoryId(), request.costCenterId());
		InvestmentApplication application = applications.save(InvestmentApplication.submit(request.title(),
				request.description(), quote, costCenter, requester.username(), approvers.countApprovers(),
				clock.instant()));
		try (var ignored = MDC.putCloseable("applicationId", application.getId().toString())) {
			log.info("Application created by {}: {} {} ({} USD), {} approvals required", requester.username(),
					application.getAmount(), application.getCurrency(), application.amountUsd(),
					application.getRequiredApprovals());
		}
		meters.counter("ia.created").increment();
		return Detail.from(application);
	}

	@Transactional
	Detail decide(CurrentUser approver, UUID id, NewDecision request) {
		try (var ignored = MDC.putCloseable("applicationId", id.toString())) {
			InvestmentApplication application = applications.findForUpdate(id)
				.orElseThrow(() -> notFound(id));
			Optional<ApplicationFinalized> finalized = application.decide(approver.username(), request.type(),
					request.comment(), clock.instant());
			meters.counter("ia.decisions", "type", request.type().name()).increment();
			log.info("{} recorded {} on application {}", approver.username(), request.type(), id);
			finalized.ifPresent(event -> {
				outbox.append(event.eventId(), ApplicationFinalized.TYPE, event.applicationId(), event);
				meters.counter("ia.finalized", "status", event.status().name()).increment();
				log.info("Application {} finalized as {}", id, event.status());
			});
			return Detail.from(application);
		}
	}

	@Transactional(readOnly = true)
	Detail get(CurrentUser user, UUID id) {
		Optional<InvestmentApplication> application = user.is(Role.APPROVER) ? applications.findById(id)
				: applications.findByIdAndRequestedBy(id, user.username());
		return application.map(Detail::from).orElseThrow(() -> notFound(id));
	}

	/** Requesters see only their own applications; approvers see all. */
	@Transactional(readOnly = true)
	PageView<Summary> list(CurrentUser user, ApplicationStatus status, PageRequest page) {
		Specification<InvestmentApplication> spec = Specification.unrestricted();
		if (user.is(Role.REQUESTER)) {
			spec = spec.and((root, query, cb) -> cb.equal(root.get("requestedBy"), user.username()));
		}
		if (status != null) {
			spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
		}
		return PageView.from(applications.findAll(spec, page), Summary::from);
	}

	@Transactional(readOnly = true)
	PageView<Summary> awaitingDecision(CurrentUser approver, PageRequest page) {
		return PageView.from(applications.findAwaitingDecisionBy(approver.username(), page), Summary::from);
	}

	@Transactional(readOnly = true)
	List<CurrencyView> currencies() {
		BigDecimal capacityUsd = ApprovalPolicy.capacityUsd(approvers.countApprovers());
		return converter.supportedRates()
			.stream()
			.map(rate -> new CurrencyView(rate.currency(), rate.usdRate(), rate.fromUsdRoundedDown(capacityUsd)))
			.toList();
	}

	private static NotFoundException notFound(UUID id) {
		return new NotFoundException("Application " + id + " not found");
	}

}
