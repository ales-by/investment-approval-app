-- A retried create returns the application that the first attempt made. NULL when the client sent no key.
ALTER TABLE investment_application ADD COLUMN idempotency_key uuid;
ALTER TABLE investment_application
    ADD CONSTRAINT investment_application_idempotency_key UNIQUE (requested_by, idempotency_key);
