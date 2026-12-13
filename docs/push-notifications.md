# Staff push notifications and the installable app

Staff can add Relaydesk to a phone's home screen or a desktop, and get a
notification when a customer needs them, even with the app closed. This is
separate from `/api/v1/notifications/send`, which sends WhatsApp messages to
customers and is not touched by any of this.

## Who is told what

| Event | Who hears | Switch in Settings > Notifications |
|---|---|---|
| A customer writes in an assigned chat | The assigned person | Messages in my chats |
| A customer writes in a chat nobody has | Everyone on the workspace's staff | Messages nobody has taken |
| A chat is given to someone | That person, unless they took it themselves | Chats assigned to me |
| The bot passes a chat on | The assigned person, or all staff | Bot needs a person |
| A payment screenshot arrives | The order's assignee, or all staff | Payment screenshots |

- While the bot is answering a chat, its messages notify nobody.
- A message that makes the bot hand over gives one notification, not two.
- Everything is on until a person turns it off. The simulator never notifies.
- Only active staff of the same tenant are considered. `CLIENT` users are
  refused by the API and skipped when sending.

## What a notification contains

The customer's first name, the kind of event, an order number for payments, and
the path to open. Never message text, phone numbers or form answers. A
WhatsApp name that looks like a number, an email or a link becomes "a customer".
The text is encrypted for the device, so Google, Apple, Mozilla and Microsoft
pass it on without being able to read it.

## How it works

1. `InboundMessageRecorded`, `ConversationAssignedEvent`, `BotHandedOffEvent`
   and `PaymentReceivedEvent` reach `PushEventListener` after their
   transaction ends.
2. The listener only queues work on `PushNotificationService`'s own four
   threads. The WhatsApp worker that all tenants share never waits for a push.
3. `PushNotifier` decides who and what; `WebPushTransport` encrypts and sends.
4. 404 or 410 turns the device off. 429, 5xx and network errors are tried three
   times (after 2 s, then 10 s). Anything else is logged and dropped.

The queue is in memory and holds 2,000 items, so a restart loses notifications
that were waiting. The messages themselves are never at risk.

Devices are removed at sign-out, and when a person is disabled, changes role or
resets their password. A session that simply expires, or a backend restart,
does not remove them: that person keeps getting notifications.

| Endpoint under `/api/v1/push` | Does |
|---|---|
| `GET /config` | Whether push is on, and the public key |
| `POST /subscribe`, `POST /unsubscribe` | Add or remove this browser |
| `GET /devices`, `POST /devices/{id}/remove` | My devices |
| `GET /preferences`, `PATCH /preferences` | My switches |
| `POST /test` | A test to my own devices |

Tables: `push_subscription` and `push_preference` (V27). Subscriptions are only
accepted for the push services of Google, Mozilla, Apple and Microsoft, so
nobody can make the server call another address.

**Library:** `zerodep-web-push-java` 2.1.5. It adds no other packages. The
better-known `nl.martijndwars:web-push` 5.1.2 needs releases of Bouncy Castle,
jose4j and async-http-client that have published security advisories.

## Turning it on

Push stays off, and the website hides it, until the keys are set.

1. Back up the database. V27 only adds two tables.
2. Make the keys on the server: `sh scripts/make-push-keys.sh /srv/csp/.env`.
   It prints no secret and refuses to replace existing keys. Keep a copy of
   `.env` in the password manager: with new keys, staff have to open the app
   once before notifications reach them again.
3. Check that the app container will get them. If `docker-compose.yml` lists
   variables one by one under `environment:`, add `PUSH_VAPID_PUBLIC_KEY` and
   `PUSH_VAPID_PRIVATE_KEY` there; with `env_file:` nothing is needed.
4. Deploy the backend, and look for `Staff push notifications are on` in the log.
5. Deploy the website.

Either side can go first. Until both are live, the feature is hidden.

## Turning it off

- **Only notifications:** empty both `PUSH_VAPID_*` values and restart the app.
- **The service worker:** replace the website's `public/sw.js` with
  `self.addEventListener("install", () => self.skipWaiting());
  self.addEventListener("activate", () => self.registration.unregister());`
  and deploy. Rolling the website back without this leaves the old worker on
  people's devices. That is harmless: it only shows notifications and the offline page.
- **Back to the previous backend:** deploy the earlier commit. The two tables
  can stay, as nothing else uses them.

## Checklist on real devices

Use two people: one signed in as staff, one writing from another WhatsApp
number. In a workspace with the bot, choose "Talk to a person" first.

**Android, Chrome**
1. Open the website and sign in. Tap **Install app** on the banner, then Install.
2. Open Relaydesk from the home screen. Tap **Turn on notifications**, then Allow.
3. Settings > Notifications > **Send test notification**. It arrives in seconds.
4. Swipe the app away and lock the phone. Write from the other number.
5. The notification names the customer and shows no message text. Tap it: the chat opens.
6. Send five messages quickly. There is one notification for the chat, not five.

**iPhone, Safari (iOS 16.4 or newer)**
1. Open the website in Safari and sign in. The tip about Share appears.
2. Tap **Share**, then **Add to Home Screen**, then Add.
3. Open Relaydesk from the home screen, not from Safari, and sign in again.
4. Tap **Turn on notifications**, then Allow. Then do steps 3 to 6 above.

**Computer, Chrome or Edge**
1. Sign in, use **Install app** on the banner, and turn on notifications.
2. Close the window but leave Chrome running. Write from the other number and
   click the notification: the chat opens.
3. With that chat open and in front, another message shows no notification.

**Everyone**
1. Log out, then write from the other number. Nothing arrives on that device.
2. Sign in as someone in a different workspace: they never hear about this one.

If nothing arrives on Android, check that battery saving is not limiting Chrome.
On Windows and Mac, check the system's own notification settings and Do Not Disturb.
