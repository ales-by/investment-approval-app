package com.investmentapproval.catalog;

import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

interface CategoryRepository extends JpaRepository<Category, Long> {

	@EntityGraph(attributePaths = "costCenters")
	List<Category> findAllByOrderByName();

}
