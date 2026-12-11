-- Sets RitaRock's workspace up for the WhatsApp ordering bot: loads its
-- price list and bank details, and the RR order prefix (docs/ritarock-bot.md).
-- Orders, Prices and the Bot simulator then appear in the app.
--
-- It does NOT switch the bot on: real customers keep reaching people until
-- the flows have been checked in the simulator. Then, by hand:
--   UPDATE tenant SET bot_enabled = TRUE WHERE id = '<RitaRock tenant uuid>';
--
-- Run by hand, once, after RitaRock's workspace exists:
--   psql "$DATABASE_URL" -v tenant_id=<RitaRock tenant uuid> -f scripts/seed-ritarock-bot.sql
--
-- Safe to re-run: prices already present are left as they are, so edits made
-- on the Prices screen are kept.
--
-- TODO(RitaRock): no prices yet for RELOCATION and MEDICAL_FITNESS; the bot
--   hands those customers to a person until rows are added for them.
-- TODO(RitaRock): confirm the 170,000 medical-professional price applies in
--   every state (it is stored once, for any state).
-- TODO(RitaRock): "Bank78" is what RitaRock's current message says; confirm
--   the real bank name before going live.

BEGIN;

UPDATE tenant SET order_ref_prefix = 'RR' WHERE id = :'tenant_id'::uuid;

INSERT INTO service_price (tenant_id, service, option, is_medical, price_kobo, sort_order)
SELECT :'tenant_id'::uuid, v.service, v.option, v.is_medical, v.naira * 100, v.sort_order
FROM (VALUES
    ('DIRECT_POSTING',       'Lagos or Abuja', FALSE, 150000, 1),
    ('DIRECT_POSTING',       'Other states',   FALSE, 120000, 2),
    ('DIRECT_POSTING',       NULL,             TRUE,  170000, 3),
    ('INCAMP_REDEPLOYMENT',  'Lagos or Abuja', FALSE, 140000, 4),
    ('INCAMP_REDEPLOYMENT',  'Other states',   FALSE, 110000, 5),
    ('OUTCAMP_REDEPLOYMENT', 'Lagos or Abuja', FALSE, 160000, 6),
    ('OUTCAMP_REDEPLOYMENT', 'Other states',   FALSE, 120000, 7),
    ('INCAMP_PPA_POSTING',   'Lagos',          FALSE,  45000, 8),
    ('INCAMP_PPA_POSTING',   'Oyo',            FALSE,  60000, 9),
    ('INCAMP_PPA_POSTING',   'Ogun',           FALSE,  40000, 10),
    ('INCAMP_PPA_POSTING',   'Osun',           FALSE,  55000, 11),
    ('INCAMP_PPA_POSTING',   'Abuja',          FALSE,  40000, 12),
    ('INCAMP_PPA_POSTING',   'Ondo',           FALSE,  50000, 13),
    ('INCAMP_PPA_POSTING',   'Rivers',         FALSE,  50000, 14),
    ('NERD_REGISTRATION',    NULL,             FALSE,  12000, 15)
) AS v (service, option, is_medical, naira, sort_order)
ON CONFLICT DO NOTHING;

INSERT INTO tenant_payment_details (tenant_id, account_name, account_number, bank_name)
VALUES (:'tenant_id'::uuid, 'The Ritarock Enterprise', '0001693372', 'Bank78')
ON CONFLICT (tenant_id) DO NOTHING;

COMMIT;
