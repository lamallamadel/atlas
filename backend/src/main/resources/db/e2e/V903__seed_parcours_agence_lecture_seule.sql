-- Parcours Playwright 9 (lot T3) : une agence hors démo dont l'essai a pris fin en 2020, délai de
-- grâce compris. L'accès se déduit des dates (SubscriptionAccess) : elle est en lecture seule.
INSERT INTO agency_subscription (org_id, status, extra_users, trial_ends_at, cancel_at_period_end, created_at, updated_at)
VALUES ('PARC-LECTURE', 'TRIAL', 0, TIMESTAMP '2020-01-15 00:00:00', FALSE, TIMESTAMP '2020-01-01 00:00:00', TIMESTAMP '2020-01-01 00:00:00');
