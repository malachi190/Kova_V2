package com.kova.vendor.infrastructure;

import com.kova.vendor.application.BankingProvider;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Stand-in for Paystack's bank endpoints until there are keys ({@code kova.banking.provider=simulated}).
 * <p>
 * Account lookup pretends to be the bank: the holder of an account a vendor is adding is that vendor
 * (surname first, the way many banks print it), for any 10-digit number. With
 * {@code kova.banking.simulated-failures=true} (integration tests) the last digit can change that:
 * <pre>
 *   ...0  account not found
 *   ...9  belongs to someone else (name mismatch)
 *   other the vendor's own verified name
 * </pre>
 * Bank codes are Paystack's real ones, so stored data stays valid when the real client replaces this.
 */
@Component
@ConditionalOnProperty(name = "kova.banking.provider", havingValue = "simulated")
class SimulatedBankingProvider implements BankingProvider {

    static final List<Bank> BANKS = List.of(
            new Bank("044", "Access Bank"),
            new Bank("023", "Citibank Nigeria"),
            new Bank("050", "Ecobank Nigeria"),
            new Bank("070", "Fidelity Bank"),
            new Bank("011", "First Bank of Nigeria"),
            new Bank("214", "First City Monument Bank"),
            new Bank("058", "Guaranty Trust Bank"),
            new Bank("50211", "Kuda Bank"),
            new Bank("50515", "Moniepoint MFB"),
            new Bank("999992", "OPay"),
            new Bank("999991", "PalmPay"),
            new Bank("076", "Polaris Bank"),
            new Bank("221", "Stanbic IBTC Bank"),
            new Bank("232", "Sterling Bank"),
            new Bank("033", "United Bank For Africa"),
            new Bank("035", "Wema Bank"),
            new Bank("057", "Zenith Bank"));

    private final JdbcClient jdbc;
    private final boolean failures;

    SimulatedBankingProvider(JdbcClient jdbc, @Value("${kova.banking.simulated-failures:false}") boolean failures) {
        this.jdbc = jdbc;
        this.failures = failures;
    }

    @Override
    public List<Bank> banks() {
        return BANKS;
    }

    @Override
    public Optional<String> resolveAccountName(String bankCode, String accountNumber) {
        char last = accountNumber.charAt(accountNumber.length() - 1);
        if (failures && last == '0') {
            return Optional.empty();
        }
        if (failures && last == '9') {
            return Optional.of("ADEBAYO CHUKWUEMEKA BELLO");
        }
        return jdbc.sql("""
                        SELECT upper(concat_ws(' ', last_name, first_name, middle_name))
                        FROM vendor_profiles p
                        WHERE (bank_code = :bankCode AND account_number = :accountNumber AND bank_status = 'PENDING')
                           OR EXISTS (SELECT 1 FROM payout_account_changes c WHERE c.vendor_id = p.id AND c.status = 'PENDING'
                                      AND c.bank_code = :bankCode AND c.account_number = :accountNumber AND c.account_name IS NULL)
                        LIMIT 1
                        """)
                .param("bankCode", bankCode)
                .param("accountNumber", accountNumber)
                .query(String.class)
                .optional();
    }

    @Override
    public String createTransferRecipient(String accountName, String bankCode, String accountNumber) {
        return "RCP_sim_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }
}
