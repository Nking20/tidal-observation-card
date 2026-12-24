package com.trs.data;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class PaymentTransactionTest {
    @Test
    void failedRewardReturnsThePaidAmount() {
        AtomicInteger balance = new AtomicInteger(20);
        balance.addAndGet(-7);
        try (PaymentTransaction payment = new PaymentTransaction(() -> balance.addAndGet(7))) {
            // A provider can refuse a grant after payment; returning leaves the receipt uncommitted.
        }
        assertEquals(20, balance.get());
    }

    @Test
    void successfulRewardKeepsThePayment() {
        AtomicInteger balance = new AtomicInteger(13);
        try (PaymentTransaction payment = new PaymentTransaction(() -> balance.addAndGet(7))) {
            payment.commit();
        }
        assertEquals(13, balance.get());
    }

    @Test
    void exceptionDuringDeliveryReturnsPayment() {
        AtomicInteger refunds = new AtomicInteger();
        assertThrows(IllegalStateException.class, () -> {
            try (PaymentTransaction payment = new PaymentTransaction(refunds::incrementAndGet)) {
                throw new IllegalStateException("Reward provider failed");
            }
        });
        assertEquals(1, refunds.get());
    }

    @Test
    void repeatedCloseCannotRefundTwice() {
        AtomicInteger refunds = new AtomicInteger();
        PaymentTransaction payment = new PaymentTransaction(refunds::incrementAndGet);
        payment.close();
        payment.close();
        assertEquals(1, refunds.get());
        assertThrows(IllegalStateException.class, payment::commit);
    }

    @Test
    void failedRefundCallbackIsNotAppliedAgain() {
        AtomicInteger attempts = new AtomicInteger();
        PaymentTransaction payment = new PaymentTransaction(() -> {
            attempts.incrementAndGet();
            throw new IllegalStateException("Refund has been queued for recovery");
        });
        assertThrows(IllegalStateException.class, payment::close);
        payment.close();
        assertEquals(1, attempts.get());
    }
}
