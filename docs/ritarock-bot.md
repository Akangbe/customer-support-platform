# RitaRock WhatsApp ordering bot

A rule-based bot for RitaRock's NYSC and NERD customers. It answers on
RitaRock's WhatsApp number, quotes prices, takes the customer's details,
creates an order and sends RitaRock's bank details. Staff check each payment
screenshot and confirm or reject it. There is no AI: every reply comes from
fixed rules in `bot/BotService.java`, so it costs nothing per message.

Not in this version: AI replies, automatic payment confirmation, WhatsApp
Flows, reminder templates, analytics.

## How the flow works

The bot answers only in workspaces where `tenant.bot_enabled` is true (see
"Turning it on"). For every customer message it reads where that chat is up
to (table `bot_session`), works out the reply, and saves the next step.

```
"Hi" ─► NYSC services ─► pick a service ─► where? ─► medical? ─► quote ─► form link ─► customer fills the form ─► bank details
    └─► NERD registration ─► quote ─► form as a message ─► details and documents in the chat ─► "done" ─► bank details
                                                                     │
                     customer sends a screenshot ─► PAYMENT_TO_CHECK ─► staff confirm ─► PAID
                                                                       └► staff reject ─► customer asked to resend
```

### NYSC

1. The customer picks a service from a list: direct posting, in-camp
   redeployment, out-camp redeployment, in-camp PPA posting, relocation,
   medical fitness and report.
2. **Where:** "Lagos or Abuja" or "Another state". For "Another state" they
   type the state; spelling slips and "kano state" are accepted. PPA posting
   shows a list of the states RitaRock covers, each with its price.
3. **Medical professional?** Yes uses the medical price, which is one price
   for any state.
   - In-camp and out-camp redeployment are not offered to medical
     professionals. The bot says so and offers a person.
4. **Quote:** for example "Direct posting (Other states): ₦120,000. Shall we
   go ahead?"
5. The order is created (number like `RR-10003`) and the bot sends a link to
   a secure form (`/f/nysc/<token>`). The link needs no login, works once
   and expires after 7 days; the database stores only a hash of it. It
   asks for:
   - full name, course, state of origin, preferred state;
   - the **call-up number** for direct posting, the **state code** for
     redeployment and PPA posting;
   - the customer's NYSC portal email and password.

   Preferred state lists only the states the quoted price covers.
6. When the form is submitted, the bot sends the amount and bank details.

**The portal password** is asked for only in the form, never in the chat:

- it is encrypted in the database, like every other answer;
- the order page hides it. An Owner or Admin can open it with **Show**, and
  each view goes in the audit log. Agents cannot open it;
- it is deleted when the order is moved to Done or cancelled;
- the customer's phone keeps a draft of the form, but not the password.

Relocation and medical fitness have no prices yet, so the bot hands those
customers to a person.

### Typing instead of tapping

Customers can type the answer to any question (`bot/TypedReply.java`):

- "NYSC" or "NERD", also inside a first message such as "Hi, I want NYSC";
- a service name ("direct posting", "out camp", "PPA");
- a state name;
- "yes", "ok", "continue" to go ahead, and "no" to go back to the menu.

The lists are fixed. "Redeployment" alone is asked again, because it does not
say which camp. "Ok" is not taken as a yes to "Are you a medical
professional?", because that answer sets the price.

### NERD

1. The bot quotes the registration price and creates the order.
2. It sends RitaRock's form as a chat message (`bot/NerdChatForm.java`). The
   customer copies it, fills it in, sends it back, and sends their 5
   documents in the same chat, in any order.
   - Photos sent now are documents. The bot does not take them as a payment
     screenshot, even if another order is waiting for one.
   - The bot does not answer each file.
3. The customer taps "I've sent everything" or types "done", and the bot
   sends the bank details.
   - If no filled form or no file has come, the bot says what is missing,
     once. If the customer says "done" again, it carries on.
4. Staff read the details and documents in the chat (**Open chat** on the
   order page). The bot does not check the answers or count the documents.

NIN numbers and documents therefore stay in the chat history, on WhatsApp
and in the Inbox, where everyone on the team can see them.

**The web form** (`/f/nerd/<token>`) is no longer sent. Links already sent
work until they are used or expire, 7 days after they were sent. The page
code also serves the NYSC form.

### Payment

- **Screenshot received:** an image sent while an order awaits payment moves
  it to **Payment to check**. It then sits at the top of the Orders queue.
- **Confirm payment** (order page): the order becomes **Paid**, and the
  customer gets "Your payment for RR-10003 is confirmed".
- **Reject** needs a reason. The reason goes to the customer, and their next
  screenshot is accepted.
- **Moving an order on:** after Paid, staff move it by hand through
  In progress, Submitted and Done, or cancel it.
- **Audit log:** every action is recorded, with who did it and when.

### Handing over to a person

The bot stops and the chat goes to the Inbox with **high priority** when:

- the customer types `agent`, `person`, `human` or `staff`, or taps "Talk to
  a person";
- they answer the same question wrongly twice;
- the service has no price.

The customer is told: "This is noted! A member of our team will reply to you
here shortly. Thank you."

Closing the conversation resets the bot, so the next message starts fresh.

### When a person has the chat, and how the bot comes back

A person has the chat when the bot handed it over, when someone claimed it,
or when someone on the team wrote in it, claimed or not. The bot then stops
answering, so that it never talks over staff. The customer gets it back:

| The customer… | Nobody has claimed the chat | Someone claimed the chat |
|---|---|---|
| taps a bot button, or types `menu` | at once | 2 hours after staff last wrote |
| sends only a greeting ("Hi", "Good morning sir") | at once if no person has written; otherwise 30 minutes after they last did | 2 hours after staff last wrote |
| sends a payment screenshot while an order waits for it | taken as the payment, unless the bot handed over and a person wrote in the last 30 minutes | taken as the payment 2 hours after staff last wrote |
| writes anything else | left for the team. After 2 hours with no message from anyone, the bot says the team has it and shows the services | left for the team |

When staff write or claim again, the bot steps back again. A customer who
asked for a person and then called the bot back is still waiting for one: staff
keep getting notifications of what they type until someone replies.

On a number shared with another use (`bot_trigger` is set), none of this
applies: there the bot stays silent after a hand-off, or while the chat is
claimed, until the conversation is closed. "Hi" may be meant for the other use.

### Returning customers

- A greeting from a customer with an open order says where that order stands:
  a fresh form link (for NERD, the form message again), the bank details, or "still checking your payment".
  Anyone else gets the menu.
- A greeting in the middle of the questions shows the menu. It does not count
  as a wrong answer.
- A main menu button or a service works from any old message.
- A first message that names a service ("I need direct posting") goes straight
  to it.
- An order can have several form links. The first form submitted closes them all.
- A screenshot sent after going back to the menu still reaches the order, if
  only one order is waiting for payment.

At any point, `menu`, `start` or `restart` goes back to the first question.

## Editing prices

**Settings → Prices** (Owner or Admin only):

- **Change a price:** edit the amount. The bot uses the new amount from the
  next customer on. Orders already created keep the price they were quoted.
- **Stop offering something:** switch its price off. The bot no longer lists
  it, and customers who ask are handed to a person.
- **Add a price:** choose the service, the option ("Lagos or Abuja", "Other
  states" or a state name for PPA) and whether it is the medical price.
  - Adding a price for relocation or medical fitness makes the bot stop
    handing those off. Try it in the simulator first.
- **Bank details:** edit them on the same screen. The account number must be
  10 digits.

Each change is recorded in the audit log.

## Using the simulator

**Bot simulator** in the side menu (Owner or Admin) runs the real bot code
in a chat window, without WhatsApp:

- Type as a customer ("Hi"). Tap the reply buttons, or open lists with their
  button.
- Orders it creates are real orders in your workspace, for the pretend
  customer **+999 000 000 001**. Cancel them when you are done. Nothing
  is ever sent to WhatsApp for that number.
- The right-hand panel shows where the bot is, what it has collected, and
  the order with a link to it.
- **Send a fake payment screenshot** stands in for a customer's screenshot.
  Then confirm or reject it on the order page; the bot's reply appears in
  the chat within a few seconds.
- **Skip the form** fills the NYSC form with sample answers.
- **Send a filled sample form** sends a filled NERD form as a message. The
  photo icon then stands in for a document, until you type "done".
- **Reset chat** starts over.

## Turning it on (once, by hand)

1. Deploy the backend. Flyway migration `V24` adds the tables.
2. Set these on the backend:
   - `PUBLIC_FORM_URL_TEMPLATE`: the address of the form page, for example
     `https://<frontend>/f/nerd/%s`. NYSC links use the same address with
     `/f/nysc/` in place of `/f/nerd/`.
   - `PUBLIC_FORM_MAX_FILE_SIZE`: largest upload, default 25MB.
3. Run the seed script for RitaRock's workspace. It loads the prices and
   bank details and sets the `RR` order prefix. It does **not** switch the
   bot on: customers keep reaching people.

   ```
   psql "$DATABASE_URL" -v tenant_id=<RitaRock tenant uuid> -f scripts/seed-ritarock-bot.sql
   ```

   Pass the id as it is, without quotes. It is safe to run twice: it leaves
   prices already there alone.
4. Orders, Prices and the Bot simulator now appear for that workspace, and
   only for workspaces with prices. Check the prices, then walk a NYSC order
   and a NERD order through the simulator.
5. Switch the bot on. From the next message, customers get the bot:

   ```
   UPDATE tenant SET bot_enabled = TRUE WHERE id = '<RitaRock tenant uuid>';
   ```

To switch the bot off, set it back to `FALSE`. Messages then go to the Inbox
as before. Orders, Prices and the simulator stay, so existing orders can
still be worked on.

## Sharing a number

Until RitaRock has its own number, the bot runs on a number that also sends
another business's notifications and codes. Two workspace settings keep the
two apart (migration `V25`, set by hand):

- **`bot_trigger`**: the bot starts only on a chat whose message contains
  this word. Case, spaces and punctuation are ignored, so "Hi RitaRock" and
  "rita rock" both count. Once a chat has started, it carries on without
  the word. Everyone else who writes to the number, such as someone
  replying to a notification, is left alone: their messages go to the
  Inbox as before, and no bot state is kept for them.
- **`bot_display_name`**: the name in the bot's greeting ("Welcome to …")
  and on the NERD form, instead of the workspace's own name.

```
UPDATE tenant SET bot_trigger = 'RitaRock', bot_display_name = 'RitaRock EduConsult' WHERE id = '<uuid>';
```

Customers reach the bot through a link that fills the word in for them:
`https://wa.me/<number, digits only>?text=Hi%20RitaRock`.

Things to know:

- **A returning customer must mention the word again.** This applies once
  their conversation has been closed, because closing it resets the bot.
- **The simulator ignores the trigger.** It always starts.
- **Customers see the number's WhatsApp profile name**, not the display
  name. The greeting is what tells them who they are talking to.
- **The orders stay in the workspace that owns the number.** Moving to
  RitaRock's own number later means a workspace for RitaRock. Orders made
  until then remain where they are.

Clearing both settings (`NULL`) returns the bot to answering every chat.

## Testing

- **Backend:** these tests run against Postgres in Docker (Testcontainers):
  - `bot/BotQuoteTest`: every price path.
  - `bot/BotOrderFlowTest`: payment, hand-off and roles.
  - `bot/NerdChatFormTest`: the NERD form and documents in the chat.
  - `order/NerdFormTest`: the old NERD web form, for links already sent.
  - `order/NyscFormTest`: the questions per service, and who can see the
    portal password.
  - `bot/TypedReplyTest` and `bot/BotTypedReplyTest`: typed answers.
  - `order/OrderTenantIsolationTest`.
  - `whatsapp/BotWebhookTest` and `whatsapp/MetaInteractivePayloadTest`:
    real Meta webhook and payload formats.
  - `bot/StateMatchTest`.
  - `bot/BotStatusTest`: which workspaces see the bot screens.
  - `bot/TriggerMatchTest`, plus the shared-number case in
    `whatsapp/BotWebhookTest`.

  Run `./mvnw test`.
- **Frontend:** `e2e/ritarock-bot.spec.ts` (Playwright). It walks the
  simulator to a confirmed NYSC order, takes a NERD order through the chat form, and
  checks a workspace without the bot does not see its screens. It
  needs the backend running with WhatsApp in mock mode, and the frontend in
  `http` mode, then `npm run test:e2e`. `E2E_BASE_URL` overrides
  `http://localhost:3005`.

Each test makes its own workspace, so the tests can run against a database
that already has data.

## Open questions (TODOs in the code)

| Question | Where | Until answered |
|---|---|---|
| Prices for relocation and medical fitness & report | `scripts/seed-ritarock-bot.sql`, `BotService.nyscService` | A person handles these |
| Does ₦170,000 for medical professionals apply in every state? | `scripts/seed-ritarock-bot.sql` | One medical price for any state |
| Is "Bank78" the real bank name? | `scripts/seed-ritarock-bot.sql` | Shown as "Bank78" |
| Which details PPA posting needs | `NyscFormDefinition.fieldsFor` | Same form as redeployment |
| Largest document a customer may upload | `application.yml` `app.forms.max-file-size` | 25MB |
