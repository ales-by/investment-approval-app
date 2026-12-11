package com.investmentapproval.investment;

import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface ApplicationRepository
		extends JpaRepository<InvestmentApplication, UUID>, JpaSpecificationExecutor<InvestmentApplication> {

	/** Row lock: decisions on one application are serialized, so two last approvals cannot both finalize it. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select a from InvestmentApplication a where a.id = :id")
	Optional<InvestmentApplication> findForUpdate(UUID id);

	Optional<InvestmentApplication> findByIdAndRequestedBy(UUID id, String requestedBy);

	Optional<InvestmentApplication> findByRequestedByAndIdempotencyKey(String requestedBy, UUID idempotencyKey);

	@Query("""
			select a from InvestmentApplication a
			where a.status = com.investmentapproval.investment.ApplicationStatus.PENDING
			  and not exists (select d from Decision d where d.application = a and d.approver = :approver)""")
	Page<InvestmentApplication> findAwaitingDecisionBy(String approver, Pageable pageable);

}
