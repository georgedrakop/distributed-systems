-- Εκτελείται ΜΕΤΑ το Hibernate (spring.jpa.defer-datasource-initialization=true).
-- Διαχωριστικό εντολών: @@ (βλ. spring.sql.init.separator), επειδή το DO block περιέχει ';'.
-- Όλες οι εντολές είναι idempotent, ώστε να τρέχουν σε κάθε εκκίνηση.

-- BR-01 / ΠΑ-06: αύξων αριθμός πρωτοκόλλου (ProtocolNumberGenerator)
CREATE SEQUENCE IF NOT EXISTS application_protocol_seq START WITH 1 INCREMENT BY 1
@@

-- BR-04: μη επικαλυπτόμενα ενεργά ραντεβού ανά τμήμα (AppointmentService, SQLSTATE 23P01 -> 409)
CREATE EXTENSION IF NOT EXISTS btree_gist
@@

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'appointment_no_overlap') THEN
        ALTER TABLE appointment ADD CONSTRAINT appointment_no_overlap
            EXCLUDE USING gist (
                department_id WITH =,
                tsrange("date" + start_time, "date" + end_time) WITH &&
            ) WHERE (status = 'SCHEDULED');
    END IF;
END $$
@@
