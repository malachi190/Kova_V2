package com.kova.vendor.infrastructure;

import com.kova.vendor.application.KycProvider;
import com.kova.vendor.application.KycProviderUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Stand-in KYC provider until a sandbox key exists ({@code kova.kyc.provider=simulated}). Any 11-digit
 * BVN is a MATCH (owner decision: testing with made-up numbers). With
 * {@code kova.kyc.simulated-failures=true} (integration tests) the last digit picks the answer instead:
 * <pre>
 *   ...0  NOT_FOUND
 *   ...9  NO_MATCH   (name or date of birth differ)
 *   ...8  provider unavailable: the check is retried, then parked in the DLQ
 *   other MATCH
 * </pre>
 */
@Component
@ConditionalOnProperty(name = "kova.kyc.provider", havingValue = "simulated")
class SimulatedKycProvider implements KycProvider {

    private static final Logger log = LoggerFactory.getLogger(SimulatedKycProvider.class);

    private final boolean failures;

    SimulatedKycProvider(@Value("${kova.kyc.simulated-failures:false}") boolean failures) {
        this.failures = failures;
    }

    @Override
    public String name() {
        return "simulated";
    }

    @Override
    public Result verifyBvn(BvnCheck check) {
        char last = check.bvn().charAt(check.bvn().length() - 1);
        String reference = "SIM-" + java.util.UUID.randomUUID();
        log.info("Simulated BVN check {} → {}", check, failures ? "rule '" + last + "'" : "match");
        if (!failures) {
            return new Result(Outcome.MATCH, reference, null);
        }
        return switch (last) {
            case '0' -> new Result(Outcome.NOT_FOUND, reference, "Simulated: BVN not found");
            case '9' -> new Result(Outcome.NO_MATCH, reference, "Simulated: details do not match");
            case '8' -> throw new KycProviderUnavailableException("Simulated: provider unavailable");
            default -> new Result(Outcome.MATCH, reference, null);
        };
    }
}
