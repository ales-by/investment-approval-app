package com.investmentapproval.catalog;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/categories")
class CatalogController {

	private final CatalogService catalog;

	CatalogController(CatalogService catalog) {
		this.catalog = catalog;
	}

	@GetMapping
	List<CategoryView> categories() {
		return catalog.categories().stream().map(CategoryView::from).toList();
	}

	record CategoryView(long id, String code, String name, List<CostCenterView> costCenters) {

		static CategoryView from(Category category) {
			return new CategoryView(category.getId(), category.getCode(), category.getName(),
					category.getCostCenters().stream().map(CostCenterView::from).toList());
		}

	}

	record CostCenterView(long id, String code, String name) {

		static CostCenterView from(CostCenter costCenter) {
			return new CostCenterView(costCenter.getId(), costCenter.getCode(), costCenter.getName());
		}

	}

}
