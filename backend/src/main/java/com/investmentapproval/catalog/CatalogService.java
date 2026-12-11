package com.investmentapproval.catalog;

import java.util.List;

import com.investmentapproval.common.InvalidRequestException;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CatalogService {

	private final CategoryRepository categories;

	private final CostCenterRepository costCenters;

	CatalogService(CategoryRepository categories, CostCenterRepository costCenters) {
		this.categories = categories;
		this.costCenters = costCenters;
	}

	/** Returns the cost center, provided it exists and belongs to the given category. */
	public CostCenter costCenterInCategory(long categoryId, long costCenterId) {
		return costCenters.findById(costCenterId)
			.filter(costCenter -> costCenter.getCategory().getId() == categoryId)
			.orElseThrow(() -> new InvalidRequestException(
					"Cost center " + costCenterId + " does not exist in category " + categoryId));
	}

	List<Category> categories() {
		return categories.findAllByOrderByName();
	}

}
