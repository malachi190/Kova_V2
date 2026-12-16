## Take note of these instructions, this file will hold every prompt entry throughout our work on Kova
### All questions, prompts and notes will be answered through this file, it will serve as a history or backlog of commands for me to review as we build. You are not allowed to write to this file, only i am allowed to do so.

### Open Questions before we begin with v1
1. Yes initialize git here and connect it to `malachi190/Kova_V2`
2. Let it stay as a PENDING_PAYMENT with a flag.
3. REFUNDED when paystack confirms (You will have to explain this to me in better context so i understand though 'Refund ledger entry' i mean).
4. No the Kova's fees shouldnt be kept for either reasons. But we would deduct paystacks fee regardless because of the transfer.
5. Use the most stable version of Springboot.
6. It should be price only, for either of those scenarios. The idea is this, if we are at fault, you get your money back with no fees, if you are at fault (or in this case, request to cancel), we take our fee, including paystack's fee.
7. Go ahead and begin phase 0.