package admito;

/** Creates visits. Numbering starts again at 1 only when there are no visit records at all. */
final class VisitNumbers {
    private VisitNumbers() {}

    static long create(Object patientId, Object reason) {
        restartIfEmpty();
        return Db.insert("INSERT INTO visits(patient_id,reason_for_visit) VALUES(?,?)", patientId, reason);
    }

    private static void restartIfEmpty() {
        try {
            // Checked-out visits count too: they are history and keep their numbers.
            if (Db.row("SELECT 1 x FROM visits LIMIT 1") == null) {
                // Safe if another check-in arrives in between: MySQL (InnoDB) never moves
                // the counter back to a number at or below one that is already in use.
                Db.update("ALTER TABLE visits AUTO_INCREMENT = 1");
            }
        } catch (Exception e) {
            // Numbering must never stop a patient from being checked in.
            System.err.println("Could not restart visit numbering: " + e.getMessage());
        }
    }
}
