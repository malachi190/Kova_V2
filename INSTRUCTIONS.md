## Take note of these instructions, this file will hold every prompt entry throughout our work on Kova
### All questions, prompts and notes will be answered through this file, it will serve as a history or backlog of commands for me to review as we build. You are not allowed to write to this file, only i am allowed to do so.

### Open Questions before we begin with phase 0
- Yes initialize git here and connect it to `malachi190/Kova_V2`
- Let it stay as a PENDING_PAYMENT with a flag.
- REFUNDED when paystack confirms (You will have to explain this to me in better context so i understand though 'Refund ledger entry' i mean).
- No the Kova's fees shouldnt be kept for either reasons. But we would deduct paystacks fee regardless because of the transfer.
- Use the most stable version of Springboot.
- It should be price only, for either of those scenarios. The idea is this, if we are at fault, you get your money back with no fees, if you are at fault (or in this case, request to cancel), we take our fee, including paystack's fee.
- Go ahead and begin phase 0.

### Phase 1
- Begin phase 1, which sets up user identity management
- Create the interface for KycProvider so it works with any third party service
- Focus only on user + roles along with the rest (frontend setup)
- We will work on Kyc implementation once i can get test sandbox api we can work with, or rather, we can just simulate it for now.
- This is still only a non-funded practice project which can also be a real product in the future
- So lets simulate it, until i am able to get the credentials to test on a real provider.