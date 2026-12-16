package com.kova.vendor.application;

import java.util.List;
import java.util.Optional;

/**
 * Bank list, account-name lookup and payout recipients. Paystack provides all three (Phase 2 adds the
 * real client); until there are keys, the simulator stands in. Chosen by {@code kova.banking.provider}.
 */
public interface BankingProvider {

    record Bank(String code, String name) {
    }

    List<Bank> banks();

    /** The account holder's name as the bank has it, or empty if the account does not exist. */
    Optional<String> resolveAccountName(String bankCode, String accountNumber);

    /** Registers the account for payouts; returns the recipient code transfers will use. */
    String createTransferRecipient(String accountName, String bankCode, String accountNumber);
}
