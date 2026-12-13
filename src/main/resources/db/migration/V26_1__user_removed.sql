-- Removing someone from a team for good. The row stays, with the email blanked
-- so it can be used again, because messages, orders and the audit log point to it.
ALTER TABLE app_user DROP CONSTRAINT app_user_status_check;
ALTER TABLE app_user ADD CONSTRAINT app_user_status_check
    CHECK (status IN ('PENDING', 'ACTIVE', 'DISABLED', 'REMOVED'));

-- The list is V26's plus USER_REMOVED.
ALTER TABLE audit_log DROP CONSTRAINT audit_log_action_check;
ALTER TABLE audit_log ADD CONSTRAINT audit_log_action_check CHECK (action IN (
    'USER_INVITED', 'USER_ROLE_CHANGED', 'USER_DISABLED', 'USER_ENABLED', 'USER_REMOVED',
    'CONVERSATION_ASSIGNED', 'CONVERSATION_UNASSIGNED', 'WHATSAPP_CONNECTED',
    'API_KEY_CREATED', 'API_KEY_UPDATED', 'API_KEY_DEACTIVATED', 'API_KEY_REACTIVATED',
    'CLIENT_RECIPIENT_VIEWED',
    'PASSWORD_RESET_REQUESTED', 'PASSWORD_RESET_COMPLETED',
    'ORDER_PAYMENT_CONFIRMED', 'ORDER_PAYMENT_REJECTED', 'ORDER_ASSIGNED', 'ORDER_STATUS_CHANGED',
    'ORDER_CANCELLED', 'PRICE_CHANGED', 'PAYMENT_DETAILS_CHANGED', 'ORDER_PASSWORD_VIEWED'
));
