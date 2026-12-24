package com.trs.data;

import java.util.Objects;

/** A paid action must either commit or return its payment exactly once. */
public final class PaymentTransaction implements AutoCloseable {
    private final Runnable refund;
    private boolean closed;

    public PaymentTransaction(Runnable refund) {
        this.refund = Objects.requireNonNull(refund);
    }

    public void commit() {
        if (closed) throw new IllegalStateException("Payment already completed");
        closed = true;
    }

    @Override
    public void close() {
        if (!closed) {
            closed = true;
            refund.run();
        }
    }
}
