package com.kova.vendor.application;

import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * Checks a vendor's BVN with an identity-verification company (SYSTEM.md §8.3). Kova talks only to this
 * interface, so EaseID, Dojah or Prembly (or the simulator) can be swapped by config:
 * {@code kova.kyc.provider}.
 * <p>
 * Implementations throw {@link KycProviderUnavailableException} for temporary problems (timeouts, 5xx):
 * the check is then retried by the message queue. A definite answer is returned as a {@link Result}.
 */
public interface KycProvider {

    /** Short id stored with the result, e.g. {@code simulated}, {@code dojah}. */
    String name();

    Result verifyBvn(BvnCheck check);

    record BvnCheck(String bvn, String firstName, @Nullable String middleName, String lastName,
                    LocalDate dateOfBirth) {

        @Override
        public String toString() {
            return "BvnCheck[bvn=*******" + bvn.substring(bvn.length() - 4) + "]"; // never log a BVN
        }
    }

    enum Outcome {
        /** BVN exists and the name and date of birth match it. */
        MATCH,
        /** BVN exists but the name or date of birth do not match. */
        NO_MATCH,
        NOT_FOUND
    }

    /** @param reference the provider's id for this check, for support and disputes */
    record Result(Outcome outcome, @Nullable String reference, @Nullable String detail) {
    }
}
