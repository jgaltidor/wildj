package io.github.jgaltidor.wildj.api;

/** The definition-site variance of a type parameter, as VarJ writes it. */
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
}
