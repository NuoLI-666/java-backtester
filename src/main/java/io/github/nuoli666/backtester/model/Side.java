package io.github.nuoli666.backtester.model;

/** Order side; {@link #sign()} is +1 for buys and -1 for sells. */
public enum Side {
    BUY(1),
    SELL(-1);

    private final int sign;

    Side(int sign) {
        this.sign = sign;
    }

    public int sign() {
        return sign;
    }

    public Side opposite() {
        return this == BUY ? SELL : BUY;
    }
}
