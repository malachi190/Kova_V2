# 0006. External providers behind interfaces, simulated until there are keys

- Status: accepted
- Date: 2026-12-16

## Context
KYC (EaseID / Dojah / Prembly), bank lookups and payout recipients (Paystack), and SMS (Termii) all need
accounts and keys that the project does not have yet (owner instruction, Phase 1). Onboarding still has
to work end to end, locally and in tests.

## Decision
- Each provider is an interface owned by the module that uses it: `KycProvider` and `BankingProvider`
  (vendor), `SmsSender` and `EmailSender` (notifications).
- The implementation is chosen by config with `@ConditionalOnProperty`: `kova.kyc.provider`,
  `kova.banking.provider`, `kova.sms.provider`. Today: `simulated`, `simulated`, `mailpit`.
- Simulators are deterministic so every path can be tried by hand: the last digit of the BVN or account
  number picks the outcome (SYSTEM.md §8.4). The SMS simulator delivers to Mailpit as an email.
- Temporary provider failures throw (`KycProviderUnavailableException`) so the queue retries; definite
  answers are returned as values.

## Consequences
- Adding a real provider is one new class plus a config value; services and tests do not change.
- Integration tests exercise the real flow (worker, retries, DLQ, emails) without network access.
- Production must set real providers; the simulators must never be enabled there (SYSTEM.md §24).
