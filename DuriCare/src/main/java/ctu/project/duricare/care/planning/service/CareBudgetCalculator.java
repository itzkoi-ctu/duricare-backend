package ctu.project.duricare.care.planning.service;

import ctu.project.duricare.care.planning.dto.Nutrients;
import ctu.project.duricare.care.planning.exception.CarePlanFailure;

/** Exact nutrient arithmetic; a replacement releases scheduled reservations, never completed contributions. */
public final class CareBudgetCalculator {
    public record Calculation(Nutrients reservedAfterRelease, Nutrients projected) {
    }

    public Calculation calculate(Nutrients completed, Nutrients reserved, Nutrients released, Nutrients candidate,
            Nutrients ceiling) {
        if (released.exceeds(reserved)) {
            throw new CarePlanFailure(422, "CPB_LEDGER_INCOMPLETE");
        }
        var remaining = new Nutrients(reserved.n().subtract(released.n()), reserved.p2o5().subtract(released.p2o5()),
                reserved.k2o().subtract(released.k2o()));
        new FertilizerDoseCalculator().requireBudget(completed, remaining, candidate, ceiling);
        return new Calculation(remaining, completed.plus(remaining).plus(candidate));
    }
}
