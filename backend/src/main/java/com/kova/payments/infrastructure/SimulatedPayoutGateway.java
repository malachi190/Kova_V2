package com.kova.payments.infrastructure;

import com.kova.payments.api.PayoutGateway;
import com.kova.shared.money.Money;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Transfer stand-in, used while payout accounts come from the banking simulator. Transfers succeed at
 * once, except when {@link #nextOutcome} is set (tests).
 */
public class SimulatedPayoutGateway implements PayoutGateway {

    private final Map<String, TransferStatus> transfers = new ConcurrentHashMap<>();
    private volatile TransferStatus nextOutcome = TransferStatus.SUCCESS;

    @Override
    public TransferStatus transfer(String reference, Money amount, String recipientCode, String reason) {
        return transfers.computeIfAbsent(reference, r -> nextOutcome);
    }

    @Override
    public TransferStatus status(String reference) {
        return transfers.getOrDefault(reference, TransferStatus.NOT_FOUND);
    }

    /** Test hook: what the next new transfer reports. */
    public void nextOutcome(TransferStatus status) {
        this.nextOutcome = status;
    }

    /** Test hook: a pending transfer finishes (as a webhook would announce). */
    public void settle(String reference, TransferStatus status) {
        transfers.put(reference, status);
    }

    @Override
    public String name() {
        return "simulated";
    }
}
