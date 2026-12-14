-- Lets the bot come back to a chat a person has had (docs/ritarock-bot.md).
-- Three empty columns on the bot's own table; no other table and no row changes.
-- person_at:     when a person last claimed the chat.
-- handed_off_at: when the bot last passed the chat to a person.
-- resumed_at:    when the customer last called the bot back.
ALTER TABLE bot_session ADD COLUMN person_at TIMESTAMPTZ;
ALTER TABLE bot_session ADD COLUMN handed_off_at TIMESTAMPTZ;
ALTER TABLE bot_session ADD COLUMN resumed_at TIMESTAMPTZ;
