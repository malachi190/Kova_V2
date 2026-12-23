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

### Phase 2 (Answers to questions regarding phase 2 build)
1. Use these test keys from my paystack account : [keys removed by Claude; stored in backend/.env, which git ignores]
- Once you've read the keys you are allowed to edit this file and remove them for me.
- Also note the webhook signing secret: [removed by Claude]
- Delete this too when done. (from this file)
2. Yes build the disputed order state, i moved it because i felt it was too many things to handle in phase 2 and can be handled in other phases.
3. No, you can move the admin screens back to phase 2 in that case, as it is needed to test these other features, undo the changes i made apart from this "- CD to VPS (systemd + Caddy), Grafana Cloud", leave it where it is.
4. We can use cloudflare R2, i have an account and will paste in the credentials
- Cloudflare token: [removed by Claude]
- Cloudflare credentials for s3 clients: [removed by Claude; stored in backend/.env]
5. Yes i support this... Only generate pdf receipts when the button is clicked via email, we can cut out file storage for receipts.
6. Yes i agree... ask for delivery address upon checkout
7. Yes homepage should be the newest listings, even when we do add search, it would be in the main page alongside the latest listings grid.
- Lastly sellers should also be able to see other listings in the app just as well as buyers, a seller can be a buyer too you know.
- New Token for kova: [removed by Claude]
- Access key: [removed by Claude; in backend/.env]
- Secret key: [removed by Claude; in backend/.env]
- Public access url: [in backend/.env]


### UI changes needed
- I like the design choices we have currently but it doesnt quite look like its a mrketplace, the homepage looks like a landing page with some links on top of it, visit jiji.ng for example, im not saying Kova has to look exactly like jiji, i want this one to look better designed with better UX.
- So the idea that i want is this -- when a new user visits the homepage, it should have a big searchbar in the hero follwed by our brand name and message etc.
- But the main page should hold recent listings and categories of listings (similar to jiji, but we would take a different approach on placements)
- Right now it just looks like a landing page with a few links on top, it doesnt look like what a marketplace should look like.
- Lets fix that, change it from looking like one big landing page with a few listings, to an actual marketplace.
- All the extra information can be in the footer.
- Build this like a dashboard but without the links on a sidebar, the links can be placed eleswhere.
- Just surprise me, based on what i have shared so far... listings should matter more.