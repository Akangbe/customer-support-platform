-- Lets the ordering bot share a WhatsApp number with another use of it
-- (docs/ritarock-bot.md, "Sharing a number"). Both are set by an operator.

-- When set, the bot starts only on a chat whose message contains this word
-- (case and spaces ignored); every other chat is left to people, as before.
ALTER TABLE tenant ADD COLUMN bot_trigger VARCHAR(40);
-- When set, the bot greets with this name, and the NERD form shows it,
-- instead of the workspace's own name.
ALTER TABLE tenant ADD COLUMN bot_display_name VARCHAR(100);
