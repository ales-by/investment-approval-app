package com.investmentapproval.catalog;

import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

@Entity
@Table(name = "category")
public class Category {

	@Id
	private Long id;

	private String code;

	private String name;

	@OneToMany(mappedBy = "category")
	@OrderBy("name")
	private List<CostCenter> costCenters = new ArrayList<>();

	protected Category() {
	}

	public Long getId() {
		return id;
	}

	public String getCode() {
		return code;
	}

	public String getName() {
		return name;
	}

	public List<CostCenter> getCostCenters() {
		return costCenters;
	}

}
