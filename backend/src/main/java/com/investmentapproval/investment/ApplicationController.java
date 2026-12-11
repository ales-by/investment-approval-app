package com.investmentapproval.investment;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import com.investmentapproval.identity.CurrentUser;
import com.investmentapproval.investment.ApplicationViews.CurrencyView;
import com.investmentapproval.investment.ApplicationViews.Detail;
import com.investmentapproval.investment.ApplicationViews.PageView;
import com.investmentapproval.investment.ApplicationViews.Summary;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class ApplicationController {

	private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

	private static final Sort OLDEST_FIRST = Sort.by(Sort.Order.asc("createdAt"), Sort.Order.asc("id"));

	/** Keeps page * size far below Integer.MAX_VALUE, the largest offset Spring Data accepts. */
	private static final int MAX_PAGE = 1_000_000;

	private final ApplicationService service;

	ApplicationController(ApplicationService service) {
		this.service = service;
	}

	@PostMapping("/applications")
	ResponseEntity<Detail> submit(@Valid @RequestBody NewApplication request,
			@RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey, Authentication auth) {
		Detail created = service.submit(CurrentUser.from(auth), request, idempotencyKey);
		return ResponseEntity.created(URI.create("/api/v1/applications/" + created.id())).body(created);
	}

	@GetMapping("/applications")
	PageView<Summary> list(@RequestParam(required = false) ApplicationStatus status,
			@RequestParam(defaultValue = "0") @Min(0) @Max(MAX_PAGE) int page,
			@RequestParam(defaultValue = "20") @Min(1) @Max(100) int size, Authentication auth) {
		return service.list(CurrentUser.from(auth), status, PageRequest.of(page, size, NEWEST_FIRST));
	}

	@GetMapping("/applications/awaiting-my-decision")
	PageView<Summary> awaitingMyDecision(@RequestParam(defaultValue = "0") @Min(0) @Max(MAX_PAGE) int page,
			@RequestParam(defaultValue = "20") @Min(1) @Max(100) int size, Authentication auth) {
		return service.awaitingDecision(CurrentUser.from(auth), PageRequest.of(page, size, OLDEST_FIRST));
	}

	@GetMapping("/applications/{id}")
	Detail get(@PathVariable UUID id, Authentication auth) {
		return service.get(CurrentUser.from(auth), id);
	}

	@PostMapping("/applications/{id}/decisions")
	@ResponseStatus(HttpStatus.CREATED)
	Detail decide(@PathVariable UUID id, @Valid @RequestBody NewDecision request, Authentication auth) {
		return service.decide(CurrentUser.from(auth), id, request);
	}

	@GetMapping("/currencies")
	List<CurrencyView> currencies() {
		return service.currencies();
	}

}
