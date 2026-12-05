package admito;

import io.javalin.http.Context;

import java.util.Map;

/** Check-out for the React interface. A visit can be closed only when nothing is left to pay. */
final class Checkout {
    private Checkout() {}

    static void byAdmin(Context c) {
        long id = Long.parseLong(c.pathParam("id"));
        var visit = Db.row("SELECT status FROM visits WHERE visit_id=?", id);
        if (visit == null) throw new IllegalArgumentException("Visit not found.");
        close(c, id, Api.text(visit.get("status")));
    }

    /** Patients may close only their own visit, and only after the clinic marks it ready for discharge. */
    static void byPatient(Context c) {
        long id = Long.parseLong(c.pathParam("id"));
        var visit = Db.row("SELECT v.status FROM visits v JOIN patients p ON p.patient_id=v.patient_id WHERE v.visit_id=? AND p.account_id=?", id, Main.uid(c));
        if (visit == null) throw new IllegalArgumentException("Visit not found.");
        String status = Api.text(visit.get("status"));
        if (!"CHECKED_OUT".equals(status) && !"READY_FOR_DISCHARGE".equals(status))
            throw new IllegalArgumentException("The clinic has not marked your visit ready for discharge yet.");
        close(c, id, status);
    }

    private static void close(Context c, long id, String status) {
        if ("CHECKED_OUT".equals(status)) throw new IllegalArgumentException("This visit is already checked out.");
        // Uses the amount still owed, so a bill discounted to zero does not block check-out.
        var totals = Main.totals(id);   // {subtotal, discount, total due, net paid}
        if (totals[2].subtract(totals[3]).signum() > 0)
            throw new IllegalArgumentException("The bill must be fully paid before check-out.");
        Db.update("UPDATE visits SET status='CHECKED_OUT', check_out_time=NOW() WHERE visit_id=? AND status<>'CHECKED_OUT'", id);
        Main.log(c, "CHECK_OUT", "Visit #" + id);
        c.json(Map.of("ok", true, "status", "CHECKED_OUT"));
    }
}
