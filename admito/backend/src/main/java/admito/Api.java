package admito;

import io.javalin.Javalin;
import io.javalin.http.Context;
import org.mindrot.jbcrypt.BCrypt;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;

/** JSON bridge used by the React interface. The original HTML routes remain available under their existing URLs. */
public final class Api {
    private Api() {}

    static void register(Javalin app) {
        app.post("/api/login", Api::login);
        app.post("/api/register", Api::register);
        app.get("/api/session", Api::session);
        app.post("/api/logout", c -> {
            var s = c.req().getSession(false);
            if (s != null) s.invalidate();
            c.status(204);
        });

        app.get("/api/dashboard", Api::dashboard);
        app.get("/api/patients", c -> admin(c, () -> patients(c)));
        app.get("/api/patients/count", c -> admin(c, () -> patientCount(c)));
        app.post("/api/patients", c -> admin(c, () -> addPatient(c)));
        app.patch("/api/patients/{id}", c -> admin(c, () -> updatePatient(c)));
        app.delete("/api/patients/{id}", c -> admin(c, () -> deletePatient(c)));
        app.get("/api/visits", c -> admin(c, () -> visits(c)));
        app.patch("/api/visits/{id}/status", c -> admin(c, () -> updateStatus(c)));
        app.post("/api/patients/{id}/checkin", c -> admin(c, () -> WalkIn.checkIn(c)));
        app.post("/api/visits/{id}/cash", c -> admin(c, () -> WalkIn.receiveCash(c)));
        app.post("/api/visits/{id}/checkout", c -> admin(c, () -> Checkout.byAdmin(c)));
        app.post("/api/patient/visits/{id}/checkout", c -> user(c, () -> Checkout.byPatient(c)));
        app.get("/api/visits/{id}", c -> admin(c, () -> visitDetail(c)));
        app.get("/api/visits/{id}/procedures", c -> admin(c, () -> visitProcedures(c)));
        app.get("/api/visits/{id}/payments", c -> admin(c, () -> visitPayments(c)));
        app.post("/api/visits/{id}/procedures", c -> admin(c, () -> addVisitProcedure(c)));
        app.delete("/api/visits/{id}/procedures/{vpId}", c -> admin(c, () -> deleteVisitProcedure(c)));
        app.post("/api/visits/{id}/discount", c -> admin(c, () -> setVisitDiscount(c)));
        app.post("/api/payments/{pid}/confirm", c -> admin(c, () -> confirmPayment(c)));
        app.post("/api/payments/{pid}/fail", c -> admin(c, () -> failPayment(c)));
        app.post("/api/payments/{pid}/refund", c -> admin(c, () -> refundPayment(c)));
        app.get("/api/procedures", c -> admin(c, () -> c.json(Db.rows("SELECT * FROM procedures ORDER BY procedure_name"))));
        app.post("/api/procedures", c -> admin(c, () -> addProcedure(c)));
        app.patch("/api/procedures/{id}/toggle", c -> admin(c, () -> toggleProcedure(c)));
        app.get("/api/discounts", c -> admin(c, () -> c.json(Db.rows("SELECT * FROM discounts ORDER BY discount_name"))));
        app.post("/api/discounts", c -> admin(c, () -> addDiscount(c)));
        app.patch("/api/discounts/{id}/toggle", c -> admin(c, () -> toggleDiscount(c)));
        app.get("/api/logs", c -> admin(c, () -> c.json(Db.rows("SELECT l.*,a.username FROM activity_logs l LEFT JOIN accounts a ON a.account_id=l.account_id ORDER BY l.log_id DESC LIMIT 300"))));
        app.get("/api/patient/overview", c -> user(c, () -> patientOverview(c)));
        app.get("/api/patient/history", c -> user(c, () -> patientHistory(c)));
        app.post("/api/patient/checkin", c -> user(c, () -> checkin(c)));
        // Names only: patients choose a procedure at check-in, prices are shown in the bill.
        app.get("/api/patient/procedures", c -> user(c, () -> c.json(Db.rows("SELECT procedure_id, procedure_name FROM procedures WHERE is_active=1 ORDER BY procedure_name"))));
        app.post("/api/patient/visits/{id}/pay", c -> user(c, () -> pay(c)));
    }

    interface Action { void run() throws Exception; }

    static void admin(Context c, Action action) {
        protect(c, true, action);
    }

    static void user(Context c, Action action) {
        protect(c, false, action);
    }

    static void protect(Context c, boolean adminOnly, Action action) {
        try {
            if (Main.uid(c) == null) { error(c, 401, "Please sign in."); return; }
            if (!Staff.active(Main.uid(c))) { signOut(c); error(c, 401, "This account has been deactivated."); return; }
            if (Boolean.TRUE.equals(c.sessionAttribute("mustChange")) && !c.path().startsWith("/api/profile")) {
                error(c, 403, "Change your temporary password first."); return;
            }
            if (adminOnly && !Main.isAdmin(c)) { error(c, 403, "Administrators only."); return; }
            action.run();
        } catch (IllegalArgumentException e) {
            error(c, 400, e.getMessage());
        } catch (Exception e) {
            e.printStackTrace();
            error(c, 500, Db.friendly(e));
        }
    }

    static void signOut(Context c) {
        try { c.req().getSession().invalidate(); } catch (Exception ignored) { }
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> body(Context c) {
        return c.bodyAsClass(Map.class);
    }

    static void login(Context c) {
        try {
            var in = body(c);
            String username = text(in.get("username"));
            String password = text(in.get("password"));
            var account = Db.row("SELECT * FROM accounts WHERE username=?", username);
            if (account == null || !BCrypt.checkpw(password, String.valueOf(account.get("password_hash")))) {
                error(c, 401, "Invalid username or password.");
                return;
            }
            if (!Staff.flag(account.get("is_active"), true)) {
                error(c, 403, "This account has been deactivated. Please ask an administrator.");
                return;
            }
            // The sign-in tab the person chose must match the account. Checked only after the password was correct.
            String portal = text(in.get("portal"));
            if (!portal.isEmpty() && !portal.equals(String.valueOf(account.get("role")))) {
                error(c, 403, "ADMIN".equals(account.get("role"))
                        ? "This is an administrator account. Choose Administrator above."
                        : "This is a patient account. Choose Patient above.");
                return;
            }
            c.req().getSession(true);
            c.req().changeSessionId();
            c.sessionAttribute("mustChange", Staff.flag(account.get("must_change_password"), false));
            c.sessionAttribute("uid", account.get("account_id"));
            c.sessionAttribute("role", account.get("role"));
            c.sessionAttribute("name", account.get("username"));
            Main.log(c, "LOGIN", "User logged in through React interface");
            c.json(account(c));
        } catch (Exception e) {
            error(c, 400, Db.friendly(e));
        }
    }


    static void register(Context c) {
        try {
            var in = body(c);
            String username = text(in.get("username"));
            String password = text(in.get("password"));
            String confirm = text(in.get("confirm"));
            if (username.isBlank() || username.length() > 50) throw new IllegalArgumentException("Enter a valid username.");
            if (password.length() < 6) throw new IllegalArgumentException("Password must be at least 6 characters.");
            if (!password.equals(confirm)) throw new IllegalArgumentException("Passwords do not match.");
            Db.insert("INSERT INTO accounts(username,password_hash,role) VALUES(?,?,'USER')", username, BCrypt.hashpw(password, BCrypt.gensalt()));
            c.status(201).json(Map.of("ok", true, "message", "Account created. You can log in now."));
        } catch (Exception e) {
            error(c, 400, Db.friendly(e));
        }
    }

    static void session(Context c) {
        if (Main.uid(c) == null) { error(c, 401, "Not signed in."); return; }
        if (!Staff.active(Main.uid(c))) { signOut(c); error(c, 401, "This account has been deactivated."); return; }
        c.json(account(c));
    }

    static Map<String, Object> account(Context c) {
        return Map.of("accountId", Main.uid(c), "username", Objects.toString(c.sessionAttribute("name"), ""), "role", Objects.toString(c.sessionAttribute("role"), ""),
                "mustChangePassword", Boolean.TRUE.equals(c.sessionAttribute("mustChange")));
    }

    static void dashboard(Context c) {
        protect(c, false, () -> {
            if (!Main.isAdmin(c)) { patientOverview(c); return; }
            Map<String, Object> counts = new LinkedHashMap<>();
            for (var row : Db.rows("SELECT status,COUNT(*) total FROM visits GROUP BY status")) counts.put(String.valueOf(row.get("status")), row.get("total"));
            Object pending = Db.row("SELECT COUNT(*) total FROM payments WHERE payment_status='PENDING'").get("total");
            var active = Db.rows("SELECT v.visit_id,v.status,v.check_in_time,v.reason_for_visit,p.first_name,p.last_name FROM visits v JOIN patients p ON p.patient_id=v.patient_id WHERE v.status<>'CHECKED_OUT' ORDER BY v.check_in_time");
            c.json(Map.of("counts", counts, "pendingPayments", pending, "activeVisits", active));
        });
    }

    static void patients(Context c) {
        String q = Optional.ofNullable(c.queryParam("q")).orElse("").trim();
        c.json(Db.rows("SELECT p.*, EXISTS(SELECT 1 FROM visits v WHERE v.patient_id=p.patient_id AND v.status<>'CHECKED_OUT') active_visit, (SELECT MAX(v.visit_id) FROM visits v WHERE v.patient_id=p.patient_id AND v.status<>'CHECKED_OUT') active_visit_id FROM patients p WHERE CONCAT(p.first_name,' ',p.last_name) LIKE ? OR p.contact_no LIKE ? OR p.patient_id=? ORDER BY p.last_name", "%"+q+"%", "%"+q+"%", q.matches("\\d+") ? q : "0"));
    }


    static void addPatient(Context c) {
        var in = body(c);
        String firstName = text(in.get("firstName"));
        String lastName = text(in.get("lastName"));
        String birthDate = text(in.get("birthDate"));
        String sex = text(in.get("sex")).toUpperCase();
        String contact = text(in.get("contact"));
        String address = text(in.get("address"));
        validatePatient(firstName, lastName, birthDate, sex, contact, address);
        long id = Db.insert("INSERT INTO patients(first_name,last_name,birth_date,sex,contact_no,address) VALUES(?,?,?,?,?,?)", firstName, lastName, birthDate, sex, contact, address);
        Main.log(c, "PATIENT_SAVE", "Patient #" + id + " added");
        Map<String,Object> saved = new LinkedHashMap<>();
        saved.put("patient_id", id); saved.put("first_name", firstName); saved.put("last_name", lastName);
        saved.put("birth_date", birthDate); saved.put("sex", sex); saved.put("contact_no", contact);
        saved.put("address", address); saved.put("active_visit", false);
        c.status(201).json(saved);
    }

    static void validatePatient(String firstName, String lastName, String birthDate, String sex, String contact, String address) {
        if (firstName.isBlank() || firstName.length() > 60 || lastName.isBlank() || lastName.length() > 60) throw new IllegalArgumentException("Enter a valid patient name.");
        try { if (LocalDate.parse(birthDate).isAfter(LocalDate.now())) throw new IllegalArgumentException("Birth date cannot be in the future."); }
        catch (java.time.format.DateTimeParseException e) { throw new IllegalArgumentException("Enter a valid birth date."); }
        if (!List.of("MALE", "FEMALE").contains(sex)) throw new IllegalArgumentException("Select a valid sex.");
        if (!contact.matches("[0-9+ ]{1,30}")) throw new IllegalArgumentException("Enter a valid contact number.");
        if (address.isBlank() || address.length() > 255) throw new IllegalArgumentException("Enter a valid address.");
    }

    static void visits(Context c) {
        String status = Optional.ofNullable(c.queryParam("status")).orElse("");
        c.json(Db.rows("SELECT v.*,p.first_name,p.last_name FROM visits v JOIN patients p ON p.patient_id=v.patient_id WHERE (?='' OR v.status=?) ORDER BY v.visit_id DESC LIMIT 200", status, status));
    }

    static void updateStatus(Context c) {
        String status = text(body(c).get("status"));
        if (!List.of("WAITING", "BEING_ATTENDED", "READY_FOR_DISCHARGE").contains(status)) throw new IllegalArgumentException("Invalid visit status.");
        long id = Long.parseLong(c.pathParam("id"));
        if (Db.update("UPDATE visits SET status=? WHERE visit_id=? AND status<>'CHECKED_OUT'", status, id) == 0)
            throw new IllegalArgumentException("This visit is already checked out or no longer exists.");
        Main.log(c, "STATUS", "Visit #" + id + " -> " + status);
        c.json(Map.of("ok", true, "status", status));
    }


    static void addProcedure(Context c) {
        var in = body(c);
        String name = text(in.get("name"));
        String description = text(in.get("description"));
        BigDecimal price = new BigDecimal(text(in.get("price"))).setScale(2, RoundingMode.HALF_UP);
        if (name.isBlank() || name.length() > 100) throw new IllegalArgumentException("Enter a valid procedure name.");
        if (price.signum() < 0) throw new IllegalArgumentException("Price cannot be negative.");
        long id = Db.insert("INSERT INTO procedures(procedure_name,description,price) VALUES(?,?,?)", name, description.isBlank() ? null : description, price);
        Main.log(c, "PROCEDURE_SAVE", name);
        c.status(201).json(Map.of("id", id));
    }

    static void toggleProcedure(Context c) {
        Db.update("UPDATE procedures SET is_active=1-is_active WHERE procedure_id=?", c.pathParam("id"));
        c.json(Map.of("ok", true));
    }

    static void addDiscount(Context c) {
        var in = body(c);
        String name = text(in.get("name"));
        String type = text(in.get("type"));
        BigDecimal value = new BigDecimal(text(in.get("value")));
        if (name.isBlank() || name.length() > 50) throw new IllegalArgumentException("Enter a valid discount name.");
        if (!List.of("PERCENTAGE", "FIXED").contains(type) || value.signum() <= 0 || ("PERCENTAGE".equals(type) && value.compareTo(BigDecimal.valueOf(100)) > 0)) throw new IllegalArgumentException("Invalid discount value.");
        long id = Db.insert("INSERT INTO discounts(discount_name,discount_type,discount_value) VALUES(?,?,?)", name, type, value);
        Main.log(c, "DISCOUNT_ADD", name);
        c.status(201).json(Map.of("id", id));
    }

    static void toggleDiscount(Context c) {
        Db.update("UPDATE discounts SET is_active=1-is_active WHERE discount_id=?", c.pathParam("id"));
        c.json(Map.of("ok", true));
    }


    static void patientOverview(Context c) {
        var patient = Db.row("SELECT * FROM patients WHERE account_id=?", Main.uid(c));
        if (patient == null) { c.json(Map.of("patient", Map.of(), "activeVisit", Map.of())); return; }
        var visit = Db.row("SELECT * FROM visits WHERE patient_id=? AND status<>'CHECKED_OUT' ORDER BY visit_id DESC LIMIT 1", patient.get("patient_id"));
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("patient", patient);
        if (visit == null) result.put("activeVisit", Map.of());
        else {
            long id = ((Number) visit.get("visit_id")).longValue();
            var totals = Main.totals(id);
            Map<String,Object> detail = new LinkedHashMap<>(visit);
            detail.put("subtotal", totals[0]); detail.put("discount", totals[1]); detail.put("total", totals[2]); detail.put("paid", totals[3]); detail.put("balance", totals[2].subtract(totals[3]).max(BigDecimal.ZERO));
            detail.put("procedures", Db.rows("SELECT pr.procedure_name,vp.quantity,vp.unit_price FROM visit_procedures vp JOIN procedures pr ON pr.procedure_id=vp.procedure_id WHERE vp.visit_id=?", id));
            detail.put("payments", Db.rows("SELECT p.*,m.method_name FROM payments p JOIN bills b ON b.bill_id=p.bill_id JOIN payment_methods m ON m.method_id=p.method_id WHERE b.visit_id=? ORDER BY p.payment_id", id));
            result.put("activeVisit", detail);
        }
        c.json(result);
    }

    static void patientHistory(Context c) {
        var rows = Db.rows("SELECT v.* FROM visits v JOIN patients p ON p.patient_id=v.patient_id WHERE p.account_id=? ORDER BY v.visit_id DESC", Main.uid(c));
        for (var row : rows) {
            long id = ((Number) row.get("visit_id")).longValue();
            row.put("total", Main.totals(id)[2]);
        }
        c.json(rows);
    }

    static void checkin(Context c) {
        var in = body(c);
        var patient = Db.row("SELECT * FROM patients WHERE account_id=?", Main.uid(c));
        Object patientId;
        if (patient == null) {
            String firstName = text(in.get("firstName")); String lastName = text(in.get("lastName"));
            String birthDate = text(in.get("birthDate")); String sex = text(in.get("sex")).toUpperCase();
            String contact = text(in.get("contact")); String address = text(in.get("address"));
            validatePatient(firstName, lastName, birthDate, sex, contact, address);
            patientId = Db.insert("INSERT INTO patients(account_id,first_name,last_name,birth_date,sex,contact_no,address) VALUES(?,?,?,?,?,?,?)", Main.uid(c), firstName, lastName, birthDate, sex, contact, address);
        } else {
            patientId = patient.get("patient_id");
        }
        if (Main.hasActiveVisit(patientId)) throw new IllegalArgumentException("You already have an active visit.");
        long id = WalkIn.startVisit(c, patientId, in.get("procedure_id"));
        Main.log(c, "CHECK_IN", "Visit #" + id);
        c.status(201).json(Map.of("visitId", id, "status", "WAITING"));
    }

    static void pay(Context c) {
        long visitId = Long.parseLong(c.pathParam("id"));
        var owned = Db.row("SELECT v.visit_id FROM visits v JOIN patients p ON p.patient_id=v.patient_id WHERE v.visit_id=? AND p.account_id=?", visitId, Main.uid(c));
        if (owned == null) throw new IllegalArgumentException("Visit not found.");
        var bill = Db.row("SELECT bill_id FROM bills WHERE visit_id=?", visitId);
        if (bill == null) throw new IllegalArgumentException("There is no bill yet.");
        BigDecimal amount = new BigDecimal(text(body(c).get("amount"))).setScale(2, RoundingMode.HALF_UP);
        var totals = Main.totals(visitId);
        BigDecimal due = totals[2].subtract(totals[3]);
        if (amount.signum() <= 0 || amount.compareTo(due) > 0) throw new IllegalArgumentException("Enter an amount up to " + Main.money(due) + ".");
        long id = Db.insert("INSERT INTO payments(bill_id,method_id,amount_paid,reference_no) VALUES(?,?,?,?)", bill.get("bill_id"), Main.cashMethodId(), amount, "CASH-"+visitId+"-"+System.currentTimeMillis());
        Main.log(c, "PAYMENT", "Cash payment #"+id+" submitted for visit #"+visitId);
        c.status(201).json(Map.of("paymentId", id, "status", "PENDING"));
    }

    static String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    static void error(Context c, int status, String message) {
        c.status(status).json(Map.of("error", message == null ? "Request failed." : message));
    }

    // ---------- Visit detail endpoints ----------
    static void visitDetail(Context c) {
        protect(c, true, () -> {
            long id = Long.parseLong(c.pathParam("id"));
            var v = Db.row("SELECT v.*, p.first_name, p.last_name, p.account_id FROM visits v JOIN patients p ON p.patient_id=v.patient_id WHERE v.visit_id=?", id);
            if (v == null) { error(c, 404, "Visit not found."); return; }
            var totals = Main.totals(id);
            var bill = Db.row("SELECT * FROM bills WHERE visit_id=?", id);
            Map<String, Object> detail = new LinkedHashMap<>(v);
            detail.put("subtotal", totals[0]);
            detail.put("discount", totals[1]);
            detail.put("total", totals[2]);
            detail.put("paid", totals[3]);
            detail.put("balance", totals[2].subtract(totals[3]).max(BigDecimal.ZERO));
            detail.put("bill_status", bill == null ? "NO BILL YET" : bill.get("bill_status"));
            detail.put("discount_id", bill == null ? null : bill.get("discount_id"));
            c.json(detail);
        });
    }

    static void visitProcedures(Context c) {
        protect(c, true, () -> {
            long id = Long.parseLong(c.pathParam("id"));
            var rows = Db.rows("SELECT vp.*, pr.procedure_name FROM visit_procedures vp JOIN procedures pr ON pr.procedure_id=vp.procedure_id WHERE vp.visit_id=? ORDER BY vp.visit_procedure_id", id);
            c.json(rows);
        });
    }

    static void visitPayments(Context c) {
        protect(c, true, () -> {
            long id = Long.parseLong(c.pathParam("id"));
            var bill = Db.row("SELECT bill_id FROM bills WHERE visit_id=?", id);
            if (bill == null) { c.json(new ArrayList<>()); return; }
            var rows = Db.rows("SELECT p.*, m.method_name FROM payments p JOIN payment_methods m ON m.method_id=p.method_id WHERE p.bill_id=? ORDER BY p.payment_id", bill.get("bill_id"));
            for (var r : rows) {
                long pid = ((Number) r.get("payment_id")).longValue();
                BigDecimal refunded = bd(Db.row("SELECT COALESCE(SUM(refund_amount),0) x FROM refunds WHERE payment_id=?", pid).get("x"));
                r.put("refunded", refunded);
            }
            c.json(rows);
        });
    }

    /** Charges can change only while the visit is open. Sends the error itself when they cannot. */
    private static boolean isOpenVisit(Context c, long visitId) {
        var visit = Db.row("SELECT status FROM visits WHERE visit_id=?", visitId);
        if (visit == null) { error(c, 400, "Visit not found."); return false; }
        if ("CHECKED_OUT".equals(text(visit.get("status")))) { error(c, 400, "This visit is already checked out. Charges can no longer be changed."); return false; }
        return true;
    }

    static void addVisitProcedure(Context c) {
        protect(c, true, () -> {
            long vid = Long.parseLong(c.pathParam("id"));
            if (!isOpenVisit(c, vid)) return;
            var in = body(c);
            long procedureId = Long.parseLong(text(in.get("procedure_id")));
            int qty = Integer.parseInt(text(in.get("quantity")));
            var pr = Db.row("SELECT * FROM procedures WHERE procedure_id=? AND is_active=1", procedureId);
            if (pr == null) { error(c, 400, "Procedure not found or inactive."); return; }
            if (qty < 1) { error(c, 400, "Quantity must be at least 1."); return; }
            Db.tx(() -> {
                Db.update("INSERT IGNORE INTO bills(visit_id) VALUES(?)", vid);
                Db.insert("INSERT INTO visit_procedures(visit_id,procedure_id,added_by,quantity,unit_price) VALUES(?,?,?,?,?)", vid, procedureId, Main.uid(c), qty, pr.get("price"));
                Main.syncBill(vid);
            });
            Main.log(c, "ADD_PROCEDURE", pr.get("procedure_name") + " x" + qty + " to visit #" + vid);
            c.json(Map.of("ok", true));
        });
    }

    static void deleteVisitProcedure(Context c) {
        protect(c, true, () -> {
            long vid = Long.parseLong(c.pathParam("id"));
            long vpId = Long.parseLong(c.pathParam("vpId"));
            if (!isOpenVisit(c, vid)) return;
            Db.tx(() -> { Db.update("DELETE FROM visit_procedures WHERE visit_procedure_id=? AND visit_id=?", vpId, vid); Main.syncBill(vid); });
            Main.log(c, "REMOVE_PROCEDURE", "Charge removed from visit #" + vid);
            c.json(Map.of("ok", true));
        });
    }

    static void setVisitDiscount(Context c) {
        protect(c, true, () -> {
            long vid = Long.parseLong(c.pathParam("id"));
            var in = body(c);
            String discountId = text(in.get("discount_id"));
            Db.tx(() -> {
                Db.update("INSERT IGNORE INTO bills(visit_id) VALUES(?)", vid);
                Db.update("UPDATE bills SET discount_id=? WHERE visit_id=?", discountId.isBlank() ? null : discountId, vid);
                Main.syncBill(vid);
            });
            Main.log(c, "DISCOUNT", "Discount set for visit #" + vid);
            c.json(Map.of("ok", true));
        });
    }

    static void confirmPayment(Context c) {
        protect(c, true, () -> {
            long pid = Long.parseLong(c.pathParam("pid"));
            var p = Db.row("SELECT p.*, b.visit_id FROM payments p JOIN bills b ON b.bill_id=p.bill_id WHERE p.payment_id=?", pid);
            if (p == null || !"PENDING".equals(p.get("payment_status"))) { error(c, 400, "Only pending payments can be confirmed."); return; }
            long vid = ((Number) p.get("visit_id")).longValue();
            Db.tx(() -> {
                Db.update("UPDATE payments SET payment_status=?, confirmed_by=? WHERE payment_id=?", "CONFIRMED", Main.uid(c), pid);
                Main.syncBill(vid);
                Main.log(c, "PAY_CONFIRM", "Payment #" + pid + " for visit #" + vid);
            });
            c.json(Map.of("ok", true));
        });
    }

    static void failPayment(Context c) {
        protect(c, true, () -> {
            long pid = Long.parseLong(c.pathParam("pid"));
            var p = Db.row("SELECT p.*, b.visit_id FROM payments p JOIN bills b ON b.bill_id=p.bill_id WHERE p.payment_id=?", pid);
            if (p == null || !"PENDING".equals(p.get("payment_status"))) { error(c, 400, "Only pending payments can be failed."); return; }
            long vid = ((Number) p.get("visit_id")).longValue();
            Db.tx(() -> {
                Db.update("UPDATE payments SET payment_status=?, confirmed_by=? WHERE payment_id=?", "FAILED", Main.uid(c), pid);
                Main.syncBill(vid);
                Main.log(c, "PAY_FAIL", "Payment #" + pid + " for visit #" + vid);
            });
            c.json(Map.of("ok", true));
        });
    }

    static void refundPayment(Context c) {
        protect(c, true, () -> {
            long pid = Long.parseLong(c.pathParam("pid"));
            var p = Db.row("SELECT p.*, b.visit_id FROM payments p JOIN bills b ON b.bill_id=p.bill_id WHERE p.payment_id=?", pid);
            if (p == null || !"CONFIRMED".equals(p.get("payment_status"))) { error(c, 400, "Only confirmed payments can be refunded."); return; }
            long vid = ((Number) p.get("visit_id")).longValue();
            var in = body(c);
            BigDecimal amt = new BigDecimal(text(in.get("refund_amount"))).setScale(2, RoundingMode.HALF_UP);
            String reason = text(in.get("reason"));
            BigDecimal left = bd(p.get("amount_paid")).subtract(bd(Db.row("SELECT COALESCE(SUM(refund_amount),0) x FROM refunds WHERE payment_id=?", pid).get("x")));
            if (amt.signum() <= 0 || amt.compareTo(left) > 0) { error(c, 400, "Refund exceeds refundable amount."); return; }
            Db.tx(() -> {
                Db.insert("INSERT INTO refunds(payment_id,refunded_by,refund_amount,reason) VALUES(?,?,?,?)", pid, Main.uid(c), amt, reason);
                Main.syncBill(vid);
                Main.log(c, "REFUND", Main.money(amt) + " refunded on payment #" + pid);
            });
            c.json(Map.of("ok", true));
        });
    }

    static BigDecimal bd(Object o) { return o == null ? BigDecimal.ZERO : new BigDecimal(o.toString()); }

    // ---------- Patient CRUD ----------
    static void updatePatient(Context c) {
        protect(c, true, () -> {
            long id = Long.parseLong(c.pathParam("id"));
            var existing = Db.row("SELECT * FROM patients WHERE patient_id=?", id);
            if (existing == null) { error(c, 404, "Patient not found."); return; }
            var in = body(c);
            String firstName = text(in.get("firstName"));
            String lastName = text(in.get("lastName"));
            String birthDate = text(in.get("birthDate"));
            String sex = text(in.get("sex")).toUpperCase();
            String contact = text(in.get("contact"));
            String address = text(in.get("address"));
            validatePatient(firstName, lastName, birthDate, sex, contact, address);
            Db.update("UPDATE patients SET first_name=?,last_name=?,birth_date=?,sex=?,contact_no=?,address=? WHERE patient_id=?", firstName, lastName, birthDate, sex, contact, address, id);
            Main.log(c, "PATIENT_SAVE", "Patient #" + id + " updated");
            Map<String,Object> saved = new LinkedHashMap<>();
            saved.put("patient_id", id); saved.put("first_name", firstName); saved.put("last_name", lastName);
            saved.put("birth_date", birthDate); saved.put("sex", sex); saved.put("contact_no", contact);
            saved.put("address", address); saved.put("active_visit", Main.hasActiveVisit(id));
            var open = Db.row("SELECT MAX(visit_id) id FROM visits WHERE patient_id=? AND status<>'CHECKED_OUT'", id);
            saved.put("active_visit_id", open.get("id"));
            c.json(saved);
        });
    }

    static void deletePatient(Context c) {
        protect(c, true, () -> {
            long id = Long.parseLong(c.pathParam("id"));
            if (Main.hasActiveVisit(id)) { error(c, 400, "Cannot delete patient with active visit."); return; }
            Db.tx(() -> {
                String vids = "SELECT visit_id FROM visits WHERE patient_id=?";
                String bills = "SELECT bill_id FROM bills WHERE visit_id IN (" + vids + ")";
                Db.update("DELETE FROM refunds WHERE payment_id IN (SELECT payment_id FROM payments WHERE bill_id IN (" + bills + "))", id);
                Db.update("DELETE FROM payments WHERE bill_id IN (" + bills + ")", id);
                Db.update("DELETE FROM bills WHERE visit_id IN (" + vids + ")", id);
                Db.update("DELETE FROM visit_procedures WHERE visit_id IN (" + vids + ")", id);
                Db.update("DELETE FROM visits WHERE patient_id=?", id);
                Db.update("DELETE FROM patients WHERE patient_id=?", id);
            });
            Main.log(c, "PATIENT_DELETE", "Patient #" + id + " and all related records deleted");
            c.json(Map.of("ok", true));
        });
    }

    static void patientCount(Context c) {
        protect(c, true, () -> {
            Object count = Db.row("SELECT COUNT(*) total FROM patients").get("total");
            c.json(Map.of("total", count));
        });
    }
}
