-- Lot T4 : la contrainte de V4 n'acceptait que SCHEDULED, COMPLETED et CANCELLED, alors que
-- l'application écrit aussi CONFIRMED (le client répond « OUI » au rappel) et RESCHEDULED
-- (« REPORTER »). Ces réponses échouaient en base. Mêmes valeurs que l'énum AppointmentStatus.
ALTER TABLE appointment DROP CONSTRAINT IF EXISTS chk_appointment_status;
ALTER TABLE appointment ADD CONSTRAINT chk_appointment_status
    CHECK (status IN ('SCHEDULED', 'CONFIRMED', 'COMPLETED', 'CANCELLED', 'RESCHEDULED'));
