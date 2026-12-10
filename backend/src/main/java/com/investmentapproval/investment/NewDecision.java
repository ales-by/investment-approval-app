package com.investmentapproval.investment;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

record NewDecision(@NotNull DecisionType type, @Size(max = 1000) String comment) {
}
