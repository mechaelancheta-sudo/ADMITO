package admito;

import io.javalin.http.Context;

import java.math.BigDecimal;
import java.util.Map;

/** Front-desk actions: check a patient in, and take cash from a patient who has no portal account. */
final class WalkIn {
    private WalkIn() {}

    static void checkIn(Context c) {
        long patientId = Long.parseLong(c.pathParam("id"));
        if (Db.row("SELECT 1 x FROM patients WHERE patient_id=?", patientId) == null) throw new IllegalArgumentException("Patient not found.");
        if (Main.hasActiveVisit(patientId)) throw new IllegalArgumentException("This patient already has an active visit.");
        long id = startVisit(c, patientId, Api.body(c).get("procedure_id"));
        Main.log(c, "CHECK_IN", "Visit #" + id);
        c.status(201).json(Map.of("visitId", id));
    }

    /**
     * Starts a visit for the chosen procedure: the procedure name becomes the visit's reason and the
     * procedure is added to the bill automatically at its current price.
     */
    static long startVisit(Context c, Object patientId, Object procedureIdValue) {
        long procedureId;
        try { procedureId = Long.parseLong(Api.text(procedureIdValue)); }
        catch (NumberFormatException e) { throw new IllegalArgumentException("Choose a procedure for the visit."); }
        var pr = Db.row("SELECT * FROM procedures WHERE procedure_id=? AND is_active=1", procedureId);
        if (pr == null) throw new IllegalArgumentException("Choose a procedure for the visit.");
        long[] id = new long[1];
        Db.tx(() -> {
            id[0] = VisitNumbers.create(patientId, pr.get("procedure_name"));
            Db.update("INSERT IGNORE INTO bills(visit_id) VALUES(?)", id[0]);
            Db.insert("INSERT INTO visit_procedures(visit_id,procedure_id,added_by,quantity,unit_price) VALUES(?,?,?,?,?)", id[0], procedureId, Main.uid(c), 1, pr.get("price"));
            Main.syncBill(id[0]);
        });
        return id[0];
    }

    /**
     * Records the full balance as cash received. Patients with a portal account keep the usual
     * flow (they submit the payment, the admin confirms it), so it is not counted twice.
     */
    static void receiveCash(Context c) {
        long visitId = Long.parseLong(c.pathParam("id"));
        var visit = Db.row("SELECT v.status, p.account_id FROM visits v JOIN patients p ON p.patient_id=v.patient_id WHERE v.visit_id=?", visitId);
        if (visit == null) throw new IllegalArgumentException("Visit not found.");
        if ("CHECKED_OUT".equals(Api.text(visit.get("status")))) throw new IllegalArgumentException("This visit is already checked out.");
        if (visit.get("account_id") != null) throw new IllegalArgumentException("This patient has a portal account. They submit the payment there, then you confirm it.");
        var bill = Db.row("SELECT bill_id FROM bills WHERE visit_id=?", visitId);
        var totals = Main.totals(visitId);
        BigDecimal due = totals[2].subtract(totals[3]);
        if (bill == null || due.signum() <= 0) throw new IllegalArgumentException("There is no balance to pay.");
        // The amount the admin saw must still match, so a changed bill is never silently accepted.
        String shown = Api.text(Api.body(c).get("amount"));
        if (shown.isEmpty() || new BigDecimal(shown).compareTo(due) != 0) throw new IllegalArgumentException("The balance changed. Close this window, reopen it, and check the amount.");
        Db.tx(() -> {
            Db.insert("INSERT INTO payments(bill_id,method_id,amount_paid,reference_no,payment_status,confirmed_by) VALUES(?,?,?,?,'CONFIRMED',?)",
                    bill.get("bill_id"), Main.cashMethodId(), due, "CASH-" + visitId + "-" + System.currentTimeMillis(), Main.uid(c));
            Main.syncBill(visitId);
        });
        Main.log(c, "PAY_CONFIRM", Main.money(due) + " cash received for visit #" + visitId);
        c.json(Map.of("ok", true));
    }
}
