-- Records whether a notification went out as its template or as the caller's
-- free-form text inside the customer's open 24-hour service window.
-- Every existing row was a template send, so the default describes them all.
ALTER TABLE notification_log ADD COLUMN send_mode VARCHAR(20) NOT NULL DEFAULT 'TEMPLATE';
