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

### Phase 1 (Answers to Questions regarding phase 1 build)
- Yes i agree with that suggestion, like i said before, we will only introduce SMS verification at a later time
- We can simply take in the users phone number and store it, when we are ready for verifications, we will prompt already existing users to verify their numbers
- The app should start and report
- No lets use the normal convention of Spring with `application-local.yml`, i just wasnt familiar with it, but lets create a `.env.example` and place the needed credentials there -- obviously without the actual values.
- For this, i just want a modern UI that appeals to a younger audience, something that stands out
- You can install this skill if it helps you build this better: npx skills add https://github.com/anthropics/skills --skill frontend-design
- I am delegating all the choices to you for Logo, colors, and fonts (Jus make sure to include a touch og green -- its my fave color)
- Yes i agress for the last point/question.

### Phase 2
- Begin phase 2, escrow engine
- Skip sms notification, implement the rest.
- Work on the listing page for displayed to the seller and buyer,, seller should have a more detailed dashboard that covers adding a listing and other seller related features.