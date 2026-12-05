package admito;

import io.javalin.Javalin;
import io.javalin.http.Context;

import java.math.BigDecimal;
import java.util.*;

/**
 * Printable receipt for a finished visit, plus a small status endpoint the patient's screen polls so a
 * payment confirmation or check-out appears by itself (no restart, no manual refresh).
 */
final class Receipt {
    private Receipt() {}

    static void register(Javalin app) {
        app.get("/receipt/{id}", Receipt::page);
        app.get("/api/patient/receipt-state", c -> Api.user(c, () -> state(c)));
        app.get("/api/receipts/{id}", c -> Api.user(c, () -> data(c)));
        app.delete("/api/patient/receipts/{id}", c -> Api.user(c, () -> delete(c)));
        app.delete("/api/patient/receipts", c -> Api.user(c, () -> deleteAll(c)));
    }

    /**
     * A patient can delete a receipt from their own "My receipts" list. Only the patient's view is removed: the visit,
     * bill and payment records stay untouched for the clinic, and admins can still open the receipt.
     */
    static final String TABLE = """
            CREATE TABLE IF NOT EXISTS receipt_deleted (
              account_id INT NOT NULL,
              visit_id   INT NOT NULL,
              deleted_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
              PRIMARY KEY (account_id, visit_id)
            )""";

    /** Creates the table on existing databases, so schema.sql does not have to be run again. */
    static void init() {
        Db.update(TABLE);
    }

    /** True when this (non-admin) account has deleted the receipt of that visit. */
    static boolean isDeleted(Context c, long vid) {
        if (Main.isAdmin(c)) return false;
        return Db.row("SELECT 1 x FROM receipt_deleted WHERE account_id=? AND visit_id=?", Main.uid(c), vid) != null;
    }

    static void delete(Context c) {
        if (Main.isAdmin(c)) Main.fail("Receipts are deleted from the patient's own account.");
        Map<String, Object> v = Main.visitFor(c);   // also checks that this patient owns the visit
        long vid = ((Number) v.get("visit_id")).longValue();
        if (!"CHECKED_OUT".equals(v.get("status"))) Main.fail("Only the receipt of a finished visit can be deleted.");
        Db.update("INSERT IGNORE INTO receipt_deleted(account_id,visit_id) VALUES(?,?)", Main.uid(c), vid);
        Main.log(c, "RECEIPT_DELETE", "Deleted receipt " + String.format("RCPT-%06d", vid) + " from their receipts");
        c.json(Map.of("deleted", vid));
    }

    static void deleteAll(Context c) {
        if (Main.isAdmin(c)) Main.fail("Receipts are deleted from the patient's own account.");
        var patient = Db.row("SELECT patient_id FROM patients WHERE account_id=?", Main.uid(c));
        int n = 0;
        if (patient != null) {
            n = Db.update("INSERT IGNORE INTO receipt_deleted(account_id,visit_id) SELECT ?, visit_id FROM visits WHERE patient_id=? AND status='CHECKED_OUT'",
                    Main.uid(c), patient.get("patient_id"));
        }
        Main.log(c, "RECEIPT_DELETE", "Deleted all their receipts (" + n + ")");
        c.json(Map.of("deleted", n));
    }

    /** Everything the PDF needs. Patients can read only their own visits; admins can read any (Main.visitFor checks). */
    static void data(Context c) {
        Map<String, Object> v = Main.visitFor(c);
        long vid = ((Number) v.get("visit_id")).longValue();
        if (isDeleted(c, vid)) Main.fail("This receipt was deleted.");
        BigDecimal[] t = Main.totals(vid);
        BigDecimal balance = t[2].subtract(t[3]).max(BigDecimal.ZERO);
        var bill = Db.row("SELECT * FROM bills WHERE visit_id=?", vid);
        boolean done = "CHECKED_OUT".equals(v.get("status"));
        String clinic = Clinic.name();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("clinic", clinic.isBlank() ? "Admito" : clinic);
        out.put("receiptNo", String.format("RCPT-%06d", vid));
        out.put("issued", "Issued " + Main.dt(java.time.LocalDateTime.now().toString()));
        Map<String, Object> visit = new LinkedHashMap<>();
        visit.put("id", vid);
        visit.put("reason", Api.text(v.get("reason_for_visit")));
        visit.put("checkIn", Main.dt(v.get("check_in_time")));
        visit.put("checkOut", Main.dt(v.get("check_out_time")));
        visit.put("statusLabel", done ? "Checked out" : Main.label(v.get("status")));
        out.put("visit", visit);
        out.put("patient", Map.of("name", Api.text(v.get("first_name")) + " " + Api.text(v.get("last_name"))));
        List<Map<String, Object>> items = new ArrayList<>();
        for (var x : Db.rows("SELECT vp.quantity, vp.unit_price, pr.procedure_name FROM visit_procedures vp JOIN procedures pr ON pr.procedure_id=vp.procedure_id WHERE vp.visit_id=? ORDER BY vp.visit_procedure_id", vid)) {
            BigDecimal unit = Main.bd(x.get("unit_price"));
            items.add(Map.of("name", Api.text(x.get("procedure_name")), "qty", x.get("quantity"), "unit", unit.toPlainString(), "amount", unit.multiply(Main.bd(x.get("quantity"))).toPlainString()));
        }
        out.put("items", items);
        out.put("subtotal", t[0].toPlainString());
        out.put("discount", t[1].toPlainString());
        out.put("total", t[2].toPlainString());
        out.put("paid", t[3].toPlainString());
        out.put("balance", balance.toPlainString());
        List<Map<String, Object>> pays = new ArrayList<>();
        if (bill != null) {
            for (var p : Db.rows("SELECT p.*, m.method_name, (SELECT COALESCE(SUM(r.refund_amount),0) FROM refunds r WHERE r.payment_id=p.payment_id) refunded FROM payments p JOIN payment_methods m ON m.method_id=p.method_id WHERE p.bill_id=? AND p.payment_status='CONFIRMED' ORDER BY p.payment_id", bill.get("bill_id"))) {
                pays.add(Map.of("no", String.format("OR-%06d", ((Number) p.get("payment_id")).longValue()), "method", Api.text(p.get("method_name")),
                        "date", Main.dt(p.get("payment_date")), "amount", Main.bd(p.get("amount_paid")).toPlainString(), "refunded", Main.bd(p.get("refunded")).toPlainString()));
            }
        }
        out.put("payments", pays);
        out.put("stamp", balance.signum() == 0 && t[2].signum() >= 0 && (done || t[2].signum() > 0) ? "PAID" : "UNPAID");
        c.json(out);
    }

    // ---------- polling endpoint ----------
    static void state(Context c) {
        var patient = Db.row("SELECT patient_id FROM patients WHERE account_id=?", Main.uid(c));
        Map<String, Object> out = new LinkedHashMap<>();
        if (patient == null) { out.put("visitId", 0); out.put("signature", "none"); out.put("receipts", List.of()); c.json(out); return; }
        var latest = Db.row("SELECT visit_id,status,check_out_time, TIMESTAMPDIFF(MINUTE,check_out_time,NOW()) mins FROM visits WHERE patient_id=? ORDER BY visit_id DESC LIMIT 1", patient.get("patient_id"));
        if (latest == null) { out.put("visitId", 0); out.put("signature", "none"); out.put("receipts", List.of()); c.json(out); return; }
        long vid = ((Number) latest.get("visit_id")).longValue();
        var bill = Db.row("SELECT bill_status FROM bills WHERE visit_id=?", vid);
        var pay = Db.row("SELECT COUNT(*) n, COALESCE(SUM(CASE WHEN p.payment_status='CONFIRMED' THEN 1 ELSE 0 END),0) ok FROM payments p JOIN bills b ON b.bill_id=p.bill_id WHERE b.visit_id=?", vid);
        var proc = Db.row("SELECT COUNT(*) n FROM visit_procedures WHERE visit_id=?", vid);
        BigDecimal[] t = Main.totals(vid);
        out.put("visitId", vid);
        out.put("status", latest.get("status"));
        out.put("billStatus", bill == null ? "NO BILL YET" : bill.get("bill_status"));
        out.put("minutesSinceCheckout", latest.get("mins"));
        // Changes whenever the status, the charges, a payment or the totals change.
        out.put("signature", vid + "|" + latest.get("status") + "|" + (bill == null ? "-" : bill.get("bill_status")) + "|" + pay.get("n") + "|" + pay.get("ok") + "|" + proc.get("n") + "|" + t[2] + "|" + t[3]);
        List<Long> deleted = new ArrayList<>();
        for (var d : Db.rows("SELECT visit_id FROM receipt_deleted WHERE account_id=? ORDER BY visit_id DESC", Main.uid(c))) deleted.add(((Number) d.get("visit_id")).longValue());
        List<Map<String, Object>> receipts = new ArrayList<>();
        for (var v : Db.rows("SELECT visit_id,reason_for_visit,check_out_time FROM visits WHERE patient_id=? AND status='CHECKED_OUT' AND visit_id NOT IN (SELECT visit_id FROM receipt_deleted WHERE account_id=?) ORDER BY visit_id DESC LIMIT 20", patient.get("patient_id"), Main.uid(c))) {
            long id = ((Number) v.get("visit_id")).longValue();
            Map<String, Object> r = new LinkedHashMap<>(v);
            r.put("total", Main.totals(id)[2]);
            receipts.add(r);
        }
        out.put("receipts", receipts);
        out.put("deletedIds", deleted);
        out.put("latestDeleted", deleted.contains(vid));
        c.json(out);
    }

    // ---------- printable page ----------
    static void page(Context c) {
        try {
            if (Main.uid(c) == null) { c.redirect("/login"); return; }
            Map<String, Object> v = Main.visitFor(c);   // also checks that this patient owns the visit (or is admin)
            if (isDeleted(c, ((Number) v.get("visit_id")).longValue())) Main.fail("This receipt was deleted.");
            boolean embed = "1".equals(c.queryParam("embed"));
            c.html(html(v, embed));
        } catch (Exception e) {
            if (!(e instanceof IllegalArgumentException)) e.printStackTrace();
            c.status(404).html("<!doctype html><meta charset=utf-8><body style='font-family:system-ui;padding:24px'><h2>Receipt not available</h2><p>" + Main.esc(Db.friendly(e)) + "</p></body>");
        }
    }

    static String html(Map<String, Object> v, boolean embed) {
        long vid = ((Number) v.get("visit_id")).longValue();
        BigDecimal[] t = Main.totals(vid);
        BigDecimal balance = t[2].subtract(t[3]).max(BigDecimal.ZERO);
        String clinic = Clinic.name();
        if (clinic.isBlank()) clinic = "Admito";
        var bill = Db.row("SELECT * FROM bills WHERE visit_id=?", vid);

        StringBuilder items = new StringBuilder();
        for (var x : Db.rows("SELECT vp.quantity, vp.unit_price, pr.procedure_name FROM visit_procedures vp JOIN procedures pr ON pr.procedure_id=vp.procedure_id WHERE vp.visit_id=? ORDER BY vp.visit_procedure_id", vid)) {
            BigDecimal unit = Main.bd(x.get("unit_price"));
            items.append("<tr><td>").append(Main.esc(x.get("procedure_name"))).append("</td><td class=n>").append(x.get("quantity"))
                    .append("</td><td class=n>").append(Main.money(unit)).append("</td><td class=n>").append(Main.money(unit.multiply(Main.bd(x.get("quantity"))))).append("</td></tr>");
        }
        if (items.length() == 0) items.append("<tr><td colspan=4 class=m>No charges</td></tr>");

        StringBuilder pays = new StringBuilder();
        if (bill != null) {
            for (var p : Db.rows("SELECT p.*, m.method_name, (SELECT COALESCE(SUM(r.refund_amount),0) FROM refunds r WHERE r.payment_id=p.payment_id) refunded FROM payments p JOIN payment_methods m ON m.method_id=p.method_id WHERE p.bill_id=? AND p.payment_status='CONFIRMED' ORDER BY p.payment_id", bill.get("bill_id"))) {
                BigDecimal refunded = Main.bd(p.get("refunded"));
                pays.append("<tr><td>").append(String.format("OR-%06d", ((Number) p.get("payment_id")).longValue())).append("</td><td>").append(Main.esc(p.get("method_name")))
                        .append("</td><td>").append(Main.dt(p.get("payment_date"))).append("</td><td class=n>").append(Main.money(Main.bd(p.get("amount_paid"))))
                        .append(refunded.signum() > 0 ? " <span class=m>(refunded " + Main.money(refunded) + ")</span>" : "").append("</td></tr>");
            }
        }
        if (pays.length() == 0) pays.append("<tr><td colspan=4 class=m>No confirmed payments</td></tr>");

        boolean done = "CHECKED_OUT".equals(v.get("status"));
        String status = done ? "PAID &amp; CHECKED OUT" : Main.esc(Main.label(v.get("status")));
        boolean hasClinic = !Clinic.name().isBlank();
        String rno = String.format("RCPT-%06d", vid);
        String heart = "<svg width='20' height='20' viewBox='0 0 24 24' fill='none' stroke='currentColor' stroke-width='1.9' stroke-linecap='round' stroke-linejoin='round'><path d='M20.8 4.6a5.5 5.5 0 0 0-7.8 0L12 5.7l-1.1-1.1a5.5 5.5 0 0 0-7.8 7.8l1.1 1.1L12 21l7.8-7.5 1.1-1.1a5.5 5.5 0 0 0-.1-7.8Z'/></svg>";

        StringBuilder pay2 = new StringBuilder();
        if (bill != null) {
            for (var p : Db.rows("SELECT p.*, m.method_name, (SELECT COALESCE(SUM(r.refund_amount),0) FROM refunds r WHERE r.payment_id=p.payment_id) refunded FROM payments p JOIN payment_methods m ON m.method_id=p.method_id WHERE p.bill_id=? AND p.payment_status='CONFIRMED' ORDER BY p.payment_id", bill.get("bill_id"))) {
                BigDecimal refunded = Main.bd(p.get("refunded"));
                pay2.append("<div class=pay><div><b>").append(String.format("OR-%06d", ((Number) p.get("payment_id")).longValue())).append("</b><small>")
                        .append(Main.esc(p.get("method_name"))).append(" &middot; ").append(Main.dt(p.get("payment_date"))).append("</small></div><div class=amt>")
                        .append(Main.money(Main.bd(p.get("amount_paid"))))
                        .append(refunded.signum() > 0 ? "<small>refunded " + Main.money(refunded) + "</small>" : "").append("</div></div>");
            }
        }
        if (pay2.length() == 0) pay2.append("<div class=pay><div class=m>No confirmed payments</div></div>");

        StringBuilder rows = new StringBuilder();
        for (var x : Db.rows("SELECT vp.quantity, vp.unit_price, pr.procedure_name FROM visit_procedures vp JOIN procedures pr ON pr.procedure_id=vp.procedure_id WHERE vp.visit_id=? ORDER BY vp.visit_procedure_id", vid)) {
            BigDecimal unit = Main.bd(x.get("unit_price"));
            rows.append("<tr><td>").append(Main.esc(x.get("procedure_name"))).append("</td><td class=n>").append(x.get("quantity"))
                    .append("</td><td class=n>").append(Main.money(unit)).append("</td><td class=n><b>").append(Main.money(unit.multiply(Main.bd(x.get("quantity"))))).append("</b></td></tr>");
        }
        if (rows.length() == 0) rows.append("<tr><td colspan=4 class=m>No charges</td></tr>");

        String chip = done ? "<span class='chip ok'>Paid &amp; checked out</span>" : "<span class='chip warn'>" + Main.esc(Main.label(v.get("status"))) + "</span>";
        boolean owing = balance.signum() > 0;
        return "<!doctype html><html><head><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'><title>Receipt - Visit #" + vid + "</title>"
                + "<link rel=stylesheet href='https://fonts.googleapis.com/css2?family=DM+Sans:wght@400;500;600;700&family=Manrope:wght@600;700;800&display=swap'><style>" + CSS + "</style></head><body" + (embed ? " class=embed" : "") + "><div class=sheet>"
                + "<header class=top><div class=brand><span class=logo>" + heart + "<u></u></span><span class=word>admito<em>.</em></span></div>"
                + "<div class=rno><small>Receipt no.</small><b>" + rno + "</b></div></header>"
                + "<section class=body>"
                + "<div class=eyebrow>Official receipt</div><h1>Visit #" + vid + "</h1>"
                + (hasClinic ? "<div class=clinic>" + Main.esc(clinic) + "</div>" : "")
                + "<div class=chiprow>" + chip + "</div>"
                + "<div class=meta><span>Patient</span><b>" + Main.esc(v.get("first_name") + " " + v.get("last_name")) + "</b>"
                + "<span>Reason</span><b>" + Main.esc(v.get("reason_for_visit")) + "</b>"
                + "<span>Checked in</span><b>" + Main.dt(v.get("check_in_time")) + "</b>"
                + "<span>Checked out</span><b>" + Main.dt(v.get("check_out_time")) + "</b></div>"
                + "<h2>Itemized charges</h2><div class=card><table><tr><th>Procedure</th><th class=n>Qty</th><th class=n>Price</th><th class=n>Amount</th></tr>" + rows + "</table></div>"
                + "<div class='card tot'><div><span>Subtotal</span><span>" + Main.money(t[0]) + "</span></div>"
                + "<div><span>Discount</span><span>-" + Main.money(t[1]) + "</span></div>"
                + "<div class=big><span>Total</span><span>" + Main.money(t[2]) + "</span></div>"
                + "<div><span>Paid (net of refunds)</span><span class=okc>" + Main.money(t[3]) + "</span></div>"
                + "<div><span>Balance</span><span class='" + (owing ? "owe" : "okc") + "'>" + Main.money(balance) + "</span></div></div>"
                + "<h2>Payments received</h2><div class='card pays'>" + pay2 + "</div>"
                + "<p class=stampwrap><span class='stamp" + (done ? "" : " amber") + "'>" + status + "</span></p>"
                + "<p class=thanks>Thank you for trusting <b>admito<i>.</i></b><br>Please keep this receipt for your records.</p>"
                + (embed ? "" : "<div class='bar noprint'><button onclick='AdmitoPdf.download(" + vid + ",this)'>Download receipt (PDF)</button> <a class='b gray' href='javascript:history.back()'>Back</a></div>")
                + "</section></div>" + (embed ? "" : "<script src='/ui/receipt-pdf.js'></script>") + "</body></html>";
    }

    private static final String CSS = """
*{box-sizing:border-box}
body{margin:0;padding:16px;background:#f6f8f7;color:#213b3b;font-family:'DM Sans',system-ui,sans-serif;-webkit-font-smoothing:antialiased}
body.embed{padding:12px}
.sheet{max-width:640px;margin:auto;background:#fff;border-radius:20px;overflow:hidden;border:1px solid #e4ebe8;box-shadow:0 10px 34px #173b3512}
.top{position:relative;background:#103f3b;color:#fff;display:flex;align-items:center;justify-content:space-between;gap:12px;padding:20px 24px;overflow:hidden}
.top:after{content:'';position:absolute;right:-70px;top:-90px;width:220px;height:220px;border-radius:50%;box-shadow:0 0 0 40px #ffffff07,0 0 0 80px #ffffff05}
.brand{position:relative;z-index:1;display:flex;align-items:center;gap:10px}
.logo{position:relative;width:38px;height:38px;display:grid;place-items:center;background:#e46f58;border-radius:12px;color:#fff}
.logo u{position:absolute;left:9px;right:9px;bottom:9px;height:1.5px;background:#ffffff55}
.word{font:800 27.5px 'Manrope',system-ui,sans-serif;letter-spacing:-1.2px}.word em{font-style:normal;color:#ef8873}
.rno{position:relative;z-index:1;text-align:right}.rno small{display:block;font-size:12.5px;letter-spacing:.08em;text-transform:uppercase;color:#9fc4bd}.rno b{font:700 17px 'Manrope',system-ui,sans-serif;letter-spacing:.02em}
.body{padding:26px 24px 24px}
.eyebrow{text-transform:uppercase;letter-spacing:.14em;font-size:12.5px;font-weight:700;color:#e46f58}
h1{margin:6px 0 0;font:700 37px/1.1 'Manrope',system-ui,sans-serif;letter-spacing:-1.3px;color:#183e3a}
.clinic{margin-top:4px;color:#81928f;font-size:16px}
.chiprow{margin:14px 0 4px}
.chip{display:inline-flex;align-items:center;gap:6px;padding:5px 12px;border-radius:999px;font-size:14px;font-weight:700}
.chip:before{content:'';width:6px;height:6px;border-radius:50%;background:currentColor}
.chip.ok{background:#e9f5f0;color:#387c68}.chip.warn{background:#fff1ec;color:#bd644f}
.meta{display:grid;grid-template-columns:auto 1fr;gap:9px 18px;margin:16px 0 4px;padding:16px;background:#f6f8f7;border:1px dashed #cddbd7;border-radius:14px;font-size:16.5px}
.meta span{color:#81928f}.meta b{color:#213b3b;font-weight:600;text-align:right;word-break:break-word}
h2{margin:24px 0 10px;font:700 17px 'Manrope',system-ui,sans-serif;color:#103f3b;display:flex;align-items:center;gap:8px}
h2:before{content:'';width:4px;height:16px;border-radius:3px;background:#e46f58}
.card{background:#fff;border:1px solid #e4ebe8;border-radius:14px;overflow:hidden}
table{border-collapse:collapse;width:100%}
th,td{padding:11px 12px;text-align:left;font-size:16px;border-bottom:1px solid #eef3f1}
th{background:#f1f6f4;color:#6b807c;font-size:12.5px;text-transform:uppercase;letter-spacing:.07em;font-weight:700}
tr:last-child td{border-bottom:0}.n{text-align:right;white-space:nowrap}.m{color:#81928f}
.tot{margin-top:12px;padding:8px 16px;background:#fbfcfc}
.tot div{display:flex;justify-content:space-between;gap:10px;padding:7px 0;font-size:16.5px;color:#5d7571}
.tot .big{margin:4px 0;padding:12px 0;border-top:1px solid #103f3b;border-bottom:1px dashed #cddbd7;font:800 25.5px 'Manrope',system-ui,sans-serif;color:#103f3b}
.okc{color:#387c68;font-weight:700}.owe{color:#d8614b;font-weight:700}
.pays .pay{display:flex;justify-content:space-between;align-items:center;gap:12px;padding:13px 16px;border-bottom:1px solid #eef3f1}
.pays .pay:last-child{border-bottom:0}
.pay b{display:block;font-size:16.5px;color:#213b3b}.pay small{display:block;margin-top:3px;font-size:14.5px;color:#81928f}
.pay .amt{text-align:right;font:800 18.5px 'Manrope',system-ui,sans-serif;color:#1e4540;white-space:nowrap}
.pay .amt small{font:500 14px 'DM Sans',sans-serif;color:#d8614b}
.stampwrap{text-align:center;margin:24px 0 6px}
.stamp{display:inline-block;border:2.5px solid #387c68;color:#387c68;font:800 16px 'Manrope',system-ui,sans-serif;padding:6px 16px;border-radius:8px;transform:rotate(-3deg);letter-spacing:.1em}
.stamp.amber{border-color:#d8614b;color:#d8614b}
.thanks{text-align:center;color:#81928f;font-size:15.5px;line-height:1.6;margin:16px 0 0;padding-top:16px;border-top:1px dashed #cddbd7}
.thanks b{font-family:'Manrope',system-ui,sans-serif;color:#103f3b}.thanks i{font-style:normal;color:#e46f58}
.bar{text-align:center;margin-top:18px}
button,.b{background:#e46f58;color:#fff;border:0;padding:12px 22px;border-radius:10px;cursor:pointer;text-decoration:none;font:700 16px 'DM Sans',sans-serif;display:inline-block;box-shadow:0 6px 15px #df6d5630}
button:hover,.b:hover{background:#d8614b}.gray{background:#e8f2ef;color:#27665e;box-shadow:none}.gray:hover{background:#dcece7}
@media(max-width:480px){.top{padding:16px}.body{padding:22px 16px 20px}h1{font-size:31px}.rno b{font-size:15px}th,td{padding:9px 5px;font-size:13.5px}th{font-size:10.5px;letter-spacing:0}.meta{font-size:16px}}
@media print{body{background:#fff;padding:0}.sheet{box-shadow:none;border:0;border-radius:0;max-width:none}.noprint{display:none!important}.top,.logo,.chip,.stamp{-webkit-print-color-adjust:exact;print-color-adjust:exact}}
/* One-page layout: used only when printing. */
@page{margin:8mm}
@media print{
body,body.embed{padding:0;font-size:14px}
.top{padding:10px 16px}.top:after{display:none}.logo{width:30px;height:30px}.word{font-size:23.5px}
.body{padding:12px 16px 0}h1{font-size:26px;margin-top:2px}.clinic{margin-top:2px;font-size:14px}
.chiprow{margin:6px 0 0}.chip{padding:3px 10px;font-size:13px}
.meta{gap:3px 14px;margin:8px 0 0;padding:8px 12px;font-size:14px}
h2{margin:10px 0 5px;font-size:15.5px}h2:before{height:13px}
th,td{padding:4px 10px;font-size:14px}th{font-size:12px}
.tot{margin-top:6px;padding:3px 12px}.tot div{padding:2px 0;font-size:14px}.tot .big{margin:2px 0;padding:5px 0;font-size:19px}
.pays .pay{padding:5px 12px}.pay b{font-size:14px}.pay small{margin-top:1px;font-size:13px}.pay .amt{font-size:15.5px}
.stampwrap{margin:10px 0 0}.stamp{font-size:14px;padding:4px 12px}
.thanks{margin-top:8px;padding-top:6px;font-size:13px;line-height:1.4}
tr,.tot,.pay{break-inside:avoid}
}
""";
}
