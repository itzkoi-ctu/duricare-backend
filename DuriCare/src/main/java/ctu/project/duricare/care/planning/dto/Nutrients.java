package ctu.project.duricare.care.planning.dto;

import java.math.BigDecimal;

/** N, P2O5, K2O masses, always on the same explicitly chosen per-tree or Zone basis. */
public record Nutrients(BigDecimal n, BigDecimal p2o5, BigDecimal k2o) {
    public static final Nutrients ZERO = new Nutrients(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);

    public Nutrients {
        if (n == null || p2o5 == null || k2o == null || n.signum() < 0 || p2o5.signum() < 0 || k2o.signum() < 0) {
            throw new IllegalArgumentException("Nonnegative exact nutrients required");
        }
    }

    public Nutrients plus(Nutrients other) {
        return new Nutrients(n.add(other.n), p2o5.add(other.p2o5), k2o.add(other.k2o));
    }

    public Nutrients times(BigDecimal count) {
        return new Nutrients(n.multiply(count), p2o5.multiply(count), k2o.multiply(count));
    }

    public boolean exceeds(Nutrients ceiling) {
        return n.compareTo(ceiling.n) > 0 || p2o5.compareTo(ceiling.p2o5) > 0 || k2o.compareTo(ceiling.k2o) > 0;
    }
}
