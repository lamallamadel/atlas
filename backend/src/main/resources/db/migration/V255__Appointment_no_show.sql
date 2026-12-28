-- SF-27 (A17) : « Absent », client qui n'est pas venu. Mêmes valeurs que l'énum AppointmentStatus.
ALTER TABLE appointment DROP CONSTRAINT IF EXISTS chk_appointment_status;
ALTER TABLE appointment ADD CONSTRAINT chk_appointment_status
    CHECK (status IN ('SCHEDULED', 'CONFIRMED', 'COMPLETED', 'CANCELLED', 'RESCHEDULED', 'NO_SHOW'));
