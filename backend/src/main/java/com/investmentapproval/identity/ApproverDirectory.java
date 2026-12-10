package com.investmentapproval.identity;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class ApproverDirectory {

	private final UserRepository users;

	ApproverDirectory(UserRepository users) {
		this.users = users;
	}

	@Transactional(readOnly = true)
	public int countApprovers() {
		return Math.toIntExact(users.countByRole(Role.APPROVER));
	}

}
