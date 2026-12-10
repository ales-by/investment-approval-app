package com.investmentapproval.identity;

import org.springframework.data.jpa.repository.JpaRepository;

interface UserRepository extends JpaRepository<AppUser, String> {

	long countByRole(Role role);

}
