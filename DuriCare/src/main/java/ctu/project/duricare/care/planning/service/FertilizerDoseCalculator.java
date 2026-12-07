package ctu.project.duricare.care.planning.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import ctu.project.duricare.care.planning.dto.Nutrients;
import ctu.project.duricare.care.planning.exception.CarePlanFailure;

/** Arithmetic only. It cannot approve a rule or infer a crop dose from telemetry. */
public final class FertilizerDoseCalculator {
    public record Product(String code, BigDecimal gramsPerTree, Nutrients fractions) {
        public Product {
            CareValue.text(code, "productCode", 160);
            if (gramsPerTree == null || gramsPerTree.signum() <= 0 || gramsPerTree.scale() > 8
                    || gramsPerTree.compareTo(new BigDecimal("1000000000")) > 0
                    || fractions.n().add(fractions.p2o5()).add(fractions.k2o()).compareTo(BigDecimal.ONE) > 0
                    || fractions.n().add(fractions.p2o5()).add(fractions.k2o()).signum() == 0
                    || fractions.n().scale() > 8 || fractions.p2o5().scale() > 8 || fractions.k2o().scale() > 8) {
                throw CarePlanFailure.invalid("product");
            }
        }
    }

    public record Result(Nutrients perTree, Nutrients total, BigDecimal totalProductGrams) {
    }

    public Result calculate(List<Product> products, long treeCount) {
        if (treeCount < 1 || treeCount > 100000 || products == null || products.isEmpty() || products.size() > 20) {
            throw CarePlanFailure.invalid("products");
        }
        Nutrients perTree = Nutrients.ZERO;
        BigDecimal grams = BigDecimal.ZERO;
        for (Product product : products) {
            perTree = perTree.plus(product.fractions().times(product.gramsPerTree()));
            grams = grams.add(product.gramsPerTree());
        }
        BigDecimal count = BigDecimal.valueOf(treeCount);
        return new Result(perTree, perTree.times(count), grams.multiply(count));
    }

    public void requireBudget(Nutrients completed, Nutrients reserved, Nutrients candidate, Nutrients ceiling) {
        if (completed.plus(reserved).plus(candidate).exceeds(ceiling)) {
            throw CarePlanFailure.conflict("CCP_BUDGET_EXCEEDED");
        }
    }

    public BigDecimal singleProductMass(BigDecimal target, BigDecimal fraction) {
        if (target.signum() < 0 || fraction.signum() <= 0 || fraction.compareTo(BigDecimal.ONE) > 0) {
            throw CarePlanFailure.invalid("fraction");
        }
        return target.divide(fraction, 8, RoundingMode.DOWN);
    }
}
