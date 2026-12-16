# 0006. External providers behind interfaces, simulated until there are keys

- Status: accepted
- Date: 2026-12-16

## Context
KYC (EaseID / Dojah / Prembly) and bank lookups and payout recipients (Paystack) need
accounts and keys that the project does not have yet (owner instruction, Phase 1). Onboarding still has
to work end to end, locally and in tests.

## Decision
- Each provider is an interface owned by the module that uses it: `KycProvider` and `BankingProvider`
  (vendor), `EmailSender` (notifications); `SmsSender` joins it when SMS is added (owner decision: later).
- The implementation is chosen by config with `@ConditionalOnProperty`: `kova.kyc.provider`,
  `kova.banking.provider`. Today: `simulated`, `simulated`.
- Simulators are deterministic so every path can be tried by hand: the last digit of the BVN or account
  number picks the outcome (SYSTEM.md §8.4).
- Temporary provider failures throw (`KycProviderUnavailableException`) so the queue retries; definite
  answers are returned as values.

## Consequences
- Adding a real provider is one new class plus a config value; services and tests do not change.
- Integration tests exercise the real flow (worker, retries, DLQ, emails) without network access.
- Production must set real providers; the simulators must never be enabled there (SYSTEM.md §24).
