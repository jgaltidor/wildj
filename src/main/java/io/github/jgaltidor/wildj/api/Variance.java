package io.github.jgaltidor.wildj.api;

/**
 * The definition-site variance of a type parameter, as VarJ writes it, and
 * the operators of the variance lattice (VarJ's {@code backend.Val}).
 *
 * <p>The lattice: {@code o} (invariant) is the bottom, {@code *} (bivariant)
 * the top, and {@code +} and {@code -} are in between and unordered. A
 * smaller variance is more restrictive.
 */
public enum Variance {
    COVARIANT("+", "covariant"),
    CONTRAVARIANT("-", "contravariant"),
    INVARIANT("o", "invariant"),
    BIVARIANT("*", "bivariant");

    private final String symbol;
    private final String description;

    Variance(String symbol, String description) {
        this.symbol = symbol;
        this.description = description;
    }

    public String symbol() {
        return symbol;
    }

    public String description() {
        return description;
    }

    /** Whether this is at most {@code other} in the lattice. */
    public boolean isAtMost(Variance other) {
        return this == other || this == INVARIANT || other == BIVARIANT;
    }

    /** The least upper bound (⊔). */
    public Variance join(Variance other) {
        if (isAtMost(other)) {
            return other;
        }
        if (other.isAtMost(this)) {
            return this;
        }
        return BIVARIANT; // + and -
    }

    /** The greatest lower bound (⊓). */
    public Variance meet(Variance other) {
        if (isAtMost(other)) {
            return this;
        }
        if (other.isAtMost(this)) {
            return other;
        }
        return INVARIANT; // + and -
    }

    /**
     * {@code this ⊗ other}: the variance of a position of variance
     * {@code other} inside a position of variance {@code this}.
     */
    public Variance transform(Variance other) {
        return switch (this) {
            case COVARIANT -> other;
            case CONTRAVARIANT -> other.flip();
            case INVARIANT -> INVARIANT;
            case BIVARIANT -> BIVARIANT;
        };
    }

    /** Swaps {@code +} and {@code -}; {@code o} and {@code *} stay. */
    public Variance flip() {
        return switch (this) {
            case COVARIANT -> CONTRAVARIANT;
            case CONTRAVARIANT -> COVARIANT;
            default -> this;
        };
    }
}
