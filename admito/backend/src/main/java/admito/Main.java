package admito;

import io.javalin.Javalin;
import io.javalin.http.Context;
import io.javalin.http.Handler;
import io.javalin.http.staticfiles.Location;
import org.mindrot.jbcrypt.BCrypt;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;

public class Main {
    record Raw(String s) {}
    static Raw raw(String s) { return new Raw(s); }

    // ---------- helpers ----------
    static String esc(Object o) {
        if (o == null) return "";
        return o.toString().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }
    static String cell(Object o) { return o instanceof Raw r ? r.s() : esc(o); }
    static String tr(Object... cells) { StringBuilder b = new StringBuilder("<tr>"); for (Object c : cells) b.append("<td>").append(cell(c)).append("</td>"); return b.append("</tr>").toString(); }
    static String table(String[] head, StringBuilder rows) {
        StringBuilder b = new StringBuilder("<div class=scroll><table><tr>");
        for (String h : head) b.append("<th>").append(esc(h)).append("</th>");
        return b.append("</tr>").append(rows.length() == 0 ? "<tr><td colspan=" + head.length + " class=muted>No records.</td></tr>" : rows).append("</table></div>").toString();
    }
    static BigDecimal bd(Object o) { return o == null ? BigDecimal.ZERO : new BigDecimal(o.toString()); }
    /** MySQL TINYINT(1) comes back as Boolean (or Number depending on driver settings); handle both. */
    static boolean isOn(Object o) { return o instanceof Boolean b ? b : o instanceof Number n && n.intValue() == 1; }
    static String money(BigDecimal b) { return String.format("₱%,.2f", b); }
    static String dt(Object o) { return o == null ? "-" : o.toString().replace('T', ' ').substring(0, Math.min(16, o.toString().length())); }
    static String label(Object s) { return String.valueOf(s).replace('_', ' '); }
    static void fail(String m) { throw new IllegalArgumentException(m); }
    static boolean isAdmin(Context c) { return "ADMIN".equals(c.sessionAttribute("role")); }
    static Integer uid(Context c) { return c.sessionAttribute("uid"); }
    static String tok(Context c) {
        String t = c.sessionAttribute("tok");
        if (t == null) { t = UUID.randomUUID().toString(); c.sessionAttribute("tok", t); }
        return t;
    }
    static String form(Context c, String action, String inner) {
        return "<form method=post action='" + action + "'><input type=hidden name=t value='" + tok(c) + "'>" + inner + "</form>";
    }
    static String btn(Context c, String action, String text, String cls, String confirm) {
        return "<form class=inline method=post action='" + action + "'" + (confirm == null ? "" : " onsubmit=\"return confirm('" + confirm + "')\"")
                + "><input type=hidden name=t value='" + tok(c) + "'><button class='" + cls + "'>" + esc(text) + "</button></form>";
    }
    static String in(String label, String name, Object val, String type, String extra) {
        return "<label>" + esc(label) + "<input name='" + name + "' type='" + type + "' value='" + esc(val) + "' " + extra + "></label>";
    }
    /** "Show password" checkbox: toggles every password box in the same form between dots and plain text. */
    static final String SHOW_PW = "<label style='display:flex;align-items:center;gap:8px;cursor:pointer'><input type=checkbox style='width:auto;margin:0' "
            + "onchange=\"this.form.querySelectorAll('input[name=password],input[name=confirm]').forEach(function(i){i.type=this.checked?'text':'password'}.bind(this))\"> Show password</label>";
    static String sel(String label, String name, List<String[]> opts, Object cur) {
        StringBuilder b = new StringBuilder("<label>" + esc(label) + "<select name='" + name + "'>");
        for (String[] o : opts) b.append("<option value='").append(esc(o[0])).append("'").append(o[0].equals(String.valueOf(cur)) ? " selected" : "").append(">").append(esc(o[1])).append("</option>");
        return b.append("</select></label>").toString();
    }
    static String req(Context c, String name, int max) {
        String v = c.formParam(name);
        if (v == null || v.isBlank()) fail("Please fill in all required fields (" + name.replace('_', ' ') + ").");
        v = v.trim();
        if (v.length() > max) fail(name.replace('_', ' ') + " is too long.");
        return v;
    }
    static void log(Context c, String type, String desc) {
        Db.insert("INSERT INTO activity_logs(account_id,action_type,description) VALUES(?,?,?)", uid(c), type, desc);
    }
    static void flash(Context c, String msg, String kind) { c.sessionAttribute("flash", kind + "|" + msg); }

    // ---------- animations (CSS + a little JS, added to every page) ----------
    static final String ANIM_CSS = """
            @keyframes fadeUp{from{opacity:0;transform:translateY(14px)}to{opacity:1;transform:none}}
            @keyframes slideIn{from{opacity:0;transform:translateY(-12px)}to{opacity:1;transform:none}}
            @keyframes spin{to{transform:rotate(360deg)}}
            @keyframes ripple{to{transform:scale(5);opacity:0}}
            @keyframes pop{0%{transform:scale(.9)}60%{transform:scale(1.04)}100%{transform:scale(1)}}
            main{transition:opacity .16s ease,transform .16s ease}main.leave{opacity:0;transform:translateY(-6px)}
            main>.card,main>.grid{animation:fadeUp .45s ease both}
            main>:nth-child(2){animation-delay:.06s}main>:nth-child(3){animation-delay:.12s}main>:nth-child(4){animation-delay:.18s}main>:nth-child(n+5){animation-delay:.24s}
            .grid>.card{animation:pop .5s ease both}.grid>.card:nth-child(2){animation-delay:.08s}.grid>.card:nth-child(3){animation-delay:.16s}.grid>.card:nth-child(4){animation-delay:.24s}
            .msg{animation:slideIn .35s ease}
            nav a{transition:background .2s ease,transform .15s ease}nav a:hover{transform:translateY(-1px)}
            button,.b{position:relative;overflow:hidden;transition:transform .15s ease,box-shadow .15s ease,filter .15s ease}
            button:hover,.b:hover{transform:translateY(-1px);box-shadow:0 4px 10px #0003;filter:brightness(1.1)}
            button:active,.b:active{transform:translateY(0) scale(.95);box-shadow:none;filter:brightness(.95)}
            .rip{position:absolute;width:30px;height:30px;margin:-15px 0 0 -15px;border-radius:50%;background:#ffffff77;transform:scale(0);animation:ripple .6s ease-out;pointer-events:none}
            button.loading{pointer-events:none;opacity:.85}
            button.loading::after{content:'';display:inline-block;width:11px;height:11px;margin-left:8px;vertical-align:-1px;border:2px solid #ffffff66;border-top-color:#fff;border-radius:50%;animation:spin .7s linear infinite}
            tr td{transition:background .2s ease}tr:hover td{background:#f4f9fc}
            input,select{transition:border-color .2s ease,box-shadow .2s ease}
            input:focus,select:focus{outline:none;border-color:#0b5c7a;box-shadow:0 0 0 3px #0b5c7a33}
            .card{transition:box-shadow .2s ease}.card:hover{box-shadow:0 4px 14px #0002}
            @media (prefers-reduced-motion:reduce){*{animation:none!important;transition:none!important}}
            @media print{.rip{display:none}}
            """;

    static final String ANIM_JS = """
            (function(){
              // ripple on every button / button-link
              document.addEventListener('click',function(e){
                var b=e.target.closest('button,.b'); if(!b) return;
                var r=b.getBoundingClientRect(),s=document.createElement('span');
                s.className='rip'; s.style.left=(e.clientX-r.left)+'px'; s.style.top=(e.clientY-r.top)+'px';
                b.appendChild(s); setTimeout(function(){s.remove()},600);
              });
              // spinner on the button + no double submits (skipped when a confirm() dialog was cancelled)
              document.addEventListener('submit',function(e){
                if(e.defaultPrevented) return;
                var b=e.submitter||e.target.querySelector('button'); if(!b) return;
                b.classList.add('loading'); setTimeout(function(){b.disabled=true},0);
              });
              // fade the page out when following an internal link
              document.addEventListener('click',function(e){
                var a=e.target.closest('a[href]'); if(!a||e.defaultPrevented||e.metaKey||e.ctrlKey||e.shiftKey||e.button!==0) return;
                if(a.target||a.origin!==location.origin||a.getAttribute('href').charAt(0)==='#') return;
                e.preventDefault(); var m=document.querySelector('main'); if(m) m.classList.add('leave');
                setTimeout(function(){location.href=a.href},150);
              });
              // restore everything when coming back with the browser Back button
              window.addEventListener('pageshow',function(){
                var m=document.querySelector('main'); if(m) m.classList.remove('leave');
                document.querySelectorAll('button.loading').forEach(function(b){b.classList.remove('loading');b.disabled=false});
              });
              // messages fade away on their own (errors stay a bit longer)
              document.querySelectorAll('.msg').forEach(function(m){
                setTimeout(function(){m.style.transition='opacity .5s';m.style.opacity=0;setTimeout(function(){m.remove()},500)},m.classList.contains('err')?10000:5000);
              });
              // dashboard numbers count up
              document.querySelectorAll('.stat').forEach(function(el){
                var n=parseInt(el.textContent,10); if(isNaN(n)||n<1) return; var t0=null;
                function step(t){ if(!t0) t0=t; var p=Math.min((t-t0)/600,1); el.textContent=Math.round(n*p); if(p<1) requestAnimationFrame(step); }
                requestAnimationFrame(step);
              });
            })();
            """;

    static String page(Context c, String title, String body) {
        StringBuilder nav = new StringBuilder();
        if (uid(c) != null) {
            nav.append("<a href='/'>Dashboard</a>");
            if (isAdmin(c)) nav.append("<a href='/admin/patients'>Patients</a><a href='/admin/visits'>Visits</a><a href='/admin/procedures'>Procedures</a><a href='/admin/discounts'>Discounts</a><a href='/admin/accounts'>Accounts</a><a href='/admin/logs'>Logs</a>");
            else nav.append("<a href='/checkin'>Check-In</a><a href='/history'>My Visits</a>");
            nav.append("<span class=sp></span><span class=muted>").append(esc(c.sessionAttribute("name"))).append(" (").append(esc(c.sessionAttribute("role"))).append(")</span><a href='/logout'>Logout</a>");
        }
        String f = c.sessionAttribute("flash");
        String fl = "";
        if (f != null) { c.req().getSession().removeAttribute("flash"); String[] p = f.split("\\|", 2); fl = "<div class='msg " + p[0] + "'>" + esc(p[1]) + "</div>"; }
        return "<!doctype html><html><head><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'><title>" + esc(title) + " - Admito</title><style>"
                + "body{font-family:system-ui,sans-serif;margin:0;background:#f3f6f9;color:#1c2833}nav{background:#0b5c7a;display:flex;gap:6px;align-items:center;padding:10px 16px;flex-wrap:wrap}"
                + "nav a,nav .muted{color:#fff;text-decoration:none;padding:6px 10px;border-radius:6px}nav a:hover{background:#ffffff30}.sp{flex:1}main{max-width:1000px;margin:20px auto;padding:0 16px}"
                + ".card{background:#fff;border-radius:10px;padding:16px;margin-bottom:16px;box-shadow:0 1px 3px #0002}h1{margin-top:0}h2{margin-top:0;font-size:1.1em}"
                + "table{border-collapse:collapse;width:100%}th,td{padding:8px;border-bottom:1px solid #e2e8ee;text-align:left;font-size:.92em}th{background:#eef3f7}.scroll{overflow-x:auto}"
                + "label{display:block;margin:8px 0;font-size:.9em}input,select{display:block;width:100%;box-sizing:border-box;padding:8px;margin-top:3px;border:1px solid #b9c4cd;border-radius:6px}"
                + "button,.b{background:#0b5c7a;color:#fff;border:0;padding:7px 14px;border-radius:6px;cursor:pointer;text-decoration:none;font-size:.9em;display:inline-block}.red{background:#b83232}.gray{background:#6c7a86}.green{background:#2a8a4a}"
                + "form.inline{display:inline}.msg{padding:10px;border-radius:6px;margin-bottom:12px}.ok{background:#d9f2e1}.err{background:#fbdcdc}.muted{color:#7b8894}"
                + ".grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(200px,1fr));gap:12px}.stat{font-size:2em;font-weight:700;color:#0b5c7a}.row{display:flex;gap:10px;flex-wrap:wrap;align-items:end}.row label{flex:1;min-width:140px}"
                + ".tag{padding:2px 8px;border-radius:10px;background:#e1ecf2;font-size:.8em}@media print{nav,.noprint{display:none}body{background:#fff}.card{box-shadow:none}}" + ANIM_CSS + "</style><script defer src='/ui/receipt.js'></script></head><body><nav>" + nav + "</nav><main>" + fl + body + "</main><script>" + ANIM_JS + "</script></body></html>";
    }

    // Route wrappers: auth, admin check, CSRF check, and friendly error handling.
    static Handler guard(boolean admin, boolean needLogin, Handler h) {
        return c -> {
            try {
                if (needLogin && uid(c) == null) { c.redirect("/login"); return; }
                if (admin && !isAdmin(c)) { flash(c, "Admins only.", "err"); c.redirect("/"); return; }
                if (c.method().name().equals("POST") && needLogin && !tok(c).equals(c.formParam("t"))) fail("Invalid form token. Please try again.");
                h.handle(c);
            } catch (Exception e) {
                if (!(e instanceof IllegalArgumentException)) e.printStackTrace();
                flash(c, Db.friendly(e), "err");
                String back = c.header("Referer");
                c.redirect(back != null && c.method().name().equals("POST") ? back : "/");
            }
        };
    }
    static Handler U(Handler h) { return guard(false, true, h); }
    static Handler A(Handler h) { return guard(true, true, h); }
    static Handler P(Handler h) { return guard(false, false, h); }

    // ---------- billing logic (computed, never stored) ----------
    /** returns {subtotal, discount, total due, net confirmed payments (after refunds)} */
    static BigDecimal[] totals(long vid) {
        BigDecimal sub = bd(Db.row("SELECT COALESCE(SUM(quantity*unit_price),0) s FROM visit_procedures WHERE visit_id=?", vid).get("s"));
        var d = Db.row("SELECT d.discount_type t, d.discount_value v FROM bills b JOIN discounts d ON d.discount_id=b.discount_id WHERE b.visit_id=?", vid);
        BigDecimal disc = BigDecimal.ZERO;
        if (d != null) {
            BigDecimal v = bd(d.get("v"));
            disc = "PERCENTAGE".equals(d.get("t")) ? sub.multiply(v).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP) : v.min(sub);
        }
        BigDecimal paid = bd(Db.row("SELECT COALESCE(SUM(p.amount_paid),0) x FROM payments p JOIN bills b ON b.bill_id=p.bill_id WHERE b.visit_id=? AND p.payment_status='CONFIRMED'", vid).get("x"));
        BigDecimal ref = bd(Db.row("SELECT COALESCE(SUM(r.refund_amount),0) x FROM refunds r JOIN payments p ON p.payment_id=r.payment_id JOIN bills b ON b.bill_id=p.bill_id WHERE b.visit_id=?", vid).get("x"));
        return new BigDecimal[]{sub, disc, sub.subtract(disc), paid.subtract(ref)};
    }
    static void syncBill(long vid) {
        BigDecimal[] t = totals(vid);
        String st = t[2].signum() > 0 && t[3].compareTo(t[2]) >= 0 ? "PAID" : "UNPAID";
        Db.update("UPDATE bills SET bill_status=? WHERE visit_id=?", st, vid);
    }
    static void checkout(long vid) {
        var b = Db.row("SELECT bill_status FROM bills WHERE visit_id=?", vid);
        boolean noCharges = totals(vid)[0].signum() == 0;
        if (!noCharges && (b == null || !"PAID".equals(b.get("bill_status")))) fail("The bill must be fully paid before check-out.");
        Db.update("UPDATE visits SET status='CHECKED_OUT', check_out_time=NOW() WHERE visit_id=? AND status<>'CHECKED_OUT'", vid);
    }
    static Map<String, Object> visitFor(Context c) {
        long id = Long.parseLong(c.pathParam("id"));
        var v = Db.row("SELECT v.*, p.first_name, p.last_name, p.account_id FROM visits v JOIN patients p ON p.patient_id=v.patient_id WHERE v.visit_id=?", id);
        if (v == null) fail("Visit not found.");
        if (!isAdmin(c) && !String.valueOf(v.get("account_id")).equals(String.valueOf(uid(c)))) fail("Access denied.");
        return v;
    }
    static boolean hasActiveVisit(Object patientId) {
        return Db.row("SELECT 1 x FROM visits WHERE patient_id=? AND status<>'CHECKED_OUT'", patientId) != null;
    }

    // ---------- patient save (shared by user check-in and admin) ----------
    static Object savePatient(Context c, Object patientId, Object accountId) {
        String fn = req(c, "first_name", 50), ln = req(c, "last_name", 50), ad = req(c, "address", 150), ct = req(c, "contact_no", 15);
        String sex = req(c, "sex", 6);
        if (!ct.matches("[0-9+]+")) fail("Contact number may contain digits and + only.");
        if (!sex.equals("MALE") && !sex.equals("FEMALE")) fail("Invalid sex.");
        LocalDate bd;
        try { bd = LocalDate.parse(req(c, "birth_date", 10)); } catch (Exception e) { throw new IllegalArgumentException("Invalid birth date."); }
        if (bd.isAfter(LocalDate.now())) fail("Birth date cannot be in the future.");
        if (patientId == null) return Db.insert("INSERT INTO patients(account_id,first_name,last_name,birth_date,sex,contact_no,address) VALUES(?,?,?,?,?,?,?)", accountId, fn, ln, bd.toString(), sex, ct, ad);
        Db.update("UPDATE patients SET first_name=?,last_name=?,birth_date=?,sex=?,contact_no=?,address=? WHERE patient_id=?", fn, ln, bd.toString(), sex, ct, ad, patientId);
        return patientId;
    }
    static String patientFields(Map<String, Object> p) {
        Map<String, Object> d = p == null ? new HashMap<>() : p;
        return "<div class=row>" + in("First name", "first_name", d.get("first_name"), "text", "required maxlength=50") + in("Last name", "last_name", d.get("last_name"), "text", "required maxlength=50") + "</div>"
                + "<div class=row>" + in("Birth date", "birth_date", d.get("birth_date"), "date", "required") + sel("Sex", "sex", List.of(new String[]{"MALE", "Male"}, new String[]{"FEMALE", "Female"}), d.get("sex"))
                + in("Contact no.", "contact_no", d.get("contact_no"), "text", "required maxlength=15 pattern='[0-9+]+'") + "</div>" + in("Address", "address", d.get("address"), "text", "required maxlength=150");
    }

    // ---------- main ----------
    static volatile Javalin server;
    static int PORT = 7070;

    public static void main(String[] args) {
        AdmitoGui.installConsole();   // mirror console output into the window's Console tab
        try {
            // Create the default admin on first run.
            if (Db.row("SELECT 1 x FROM accounts WHERE role='ADMIN'") == null) {
                Db.insert("INSERT INTO accounts(username,password_hash,role) VALUES('admin',?, 'ADMIN')", BCrypt.hashpw("admin123", BCrypt.gensalt()));
                System.out.println("Default admin created -> username: admin  password: admin123 (change it!)");
            }
            Staff.init();               // adds is_active / must_change_password to accounts on first run
            Profile.init();             // creates the profile table on first run
            Clinic.init();
            Receipt.init();             // creates the deleted-receipts table on first run
            PORT = Integer.parseInt(Db.env("PORT", "7070"));
            Db.purgeOldLogs();          // catch up if the app was off at midnight
            Db.scheduleLogCleanup();    // then clear the activity log every day at 12:00 AM
        } catch (Exception e) {
            AdmitoGui.startupFailed(Db.friendly(e) + "\n(" + e + ")");
        }
        AdmitoGui.Server ctl = new AdmitoGui.Server() {
            public boolean isRunning() { return server != null; }
            public synchronized void start() {
                if (server != null) return;
                // "0.0.0.0" = listen on every network interface, so other devices on the same Wi-Fi/LAN can connect.
                server = buildApp().start("0.0.0.0", PORT);
                LanAddress.announce(PORT);
            }
            public synchronized void stop() {
                Javalin s = server;
                server = null;
                if (s != null) { s.stop(); System.out.println("Admito server stopped."); }
            }
            public int port() { return PORT; }
            public List<String> urls() {
                List<String> u = new ArrayList<>();
                u.add(LanAddress.url("localhost", PORT));          // first entry: this computer
                for (String ip : LanAddress.find()) u.add(LanAddress.url(ip, PORT));   // best address first
                return u;
            }
        };
        try { ctl.start(); } catch (Exception e) { AdmitoGui.startupFailed(String.valueOf(e.getMessage())); }
        AdmitoGui.launch(ctl);
    }

    /** Builds a fresh Javalin app with every route (a new one is built on each Start / Restart). */
    static Javalin buildApp() {
        Javalin app = Javalin.create(config -> {
            // Jackson cannot write java.time values by default; send them as ISO-8601 strings (e.g. 2026-11-27T10:54:00).
            config.jsonMapper(new io.javalin.json.JavalinJackson().updateMapper(mapper -> {
                var time = new com.fasterxml.jackson.databind.module.SimpleModule();
                time.addSerializer(java.time.LocalDateTime.class, new com.fasterxml.jackson.databind.ser.std.ToStringSerializer());
                time.addSerializer(java.time.LocalDate.class, new com.fasterxml.jackson.databind.ser.std.ToStringSerializer());
                time.addSerializer(java.time.LocalTime.class, new com.fasterxml.jackson.databind.ser.std.ToStringSerializer());
                mapper.registerModule(time);
            }));
            config.staticFiles.add(files -> {
                files.hostedPath = "/ui";
                files.directory = "/public";
                files.location = Location.CLASSPATH;
            });
        });

        // Enable CORS for React dev server (port 5173)
        app.before(ctx -> {
            String origin = ctx.header("Origin");
            if (origin != null && (origin.equals("http://localhost:5173") || origin.equals("http://127.0.0.1:5173"))) {
                ctx.header("Access-Control-Allow-Origin", origin);
                ctx.header("Access-Control-Allow-Credentials", "true");
                ctx.header("Access-Control-Allow-Methods", "GET, POST, PUT, PATCH, DELETE, OPTIONS");
                ctx.header("Access-Control-Allow-Headers", "Content-Type, Authorization, X-Requested-With");
                ctx.header("Access-Control-Max-Age", "3600");
            }
            if (ctx.method().equals("OPTIONS")) {
                ctx.status(204);
            }
        });

        Api.register(app);
        Profile.register(app);
        Clinic.register(app);
        Receipt.register(app);
        Staff.register(app);

        // ----- auth -----
        app.get("/login", P(c -> c.html(page(c, "Login", "<div class=card style='max-width:400px;margin:auto'><h1>Admito Login</h1>"
                + "<form method=post action=/login>" + in("Username", "username", "", "text", "required") + in("Password", "password", "", "password", "required") + SHOW_PW
                + "<button>Log in</button> <a class='b gray' href=/register>Register</a></form></div>"))));
        app.post("/login", P(c -> {
            var a = Db.row("SELECT * FROM accounts WHERE username=?", req(c, "username", 50));
            if (a == null || !BCrypt.checkpw(req(c, "password", 100), (String) a.get("password_hash"))) fail("Invalid username or password.");
            if (!Staff.flag(a.get("is_active"), true)) fail("This account has been deactivated. Please ask an administrator.");
            if (Staff.flag(a.get("must_change_password"), false)) fail("Sign in at /ui/ to choose a new password first.");
            c.req().getSession(true);   // a first-time visitor has no session yet; changeSessionId() fails with "No session" without this
            c.req().changeSessionId();
            c.sessionAttribute("uid", a.get("account_id")); c.sessionAttribute("role", a.get("role")); c.sessionAttribute("name", a.get("username"));
            log(c, "LOGIN", "User logged in");
            c.redirect("/");
        }));
        app.get("/register", P(c -> c.html(page(c, "Register", "<div class=card style='max-width:400px;margin:auto'><h1>Create account</h1>"
                + "<form method=post action=/register>" + in("Username", "username", "", "text", "required maxlength=50") + in("Password (min 6)", "password", "", "password", "required minlength=6")
                + in("Confirm password", "confirm", "", "password", "required") + SHOW_PW + "<button>Register</button> <a class='b gray' href=/login>Back</a></form></div>"))));
        app.post("/register", P(c -> {
            String u = req(c, "username", 50), p = req(c, "password", 100);
            if (p.length() < 6) fail("Password must be at least 6 characters.");
            if (!p.equals(c.formParam("confirm"))) fail("Passwords do not match.");
            Db.insert("INSERT INTO accounts(username,password_hash,role) VALUES(?,?,'USER')", u, BCrypt.hashpw(p, BCrypt.gensalt()));
            flash(c, "Account created. You can log in now.", "ok");
            c.redirect("/login");
        }));
        app.get("/logout", c -> { c.req().getSession().invalidate(); c.redirect("/login"); });

        // ----- dashboard -----
        app.get("/", U(c -> {
            StringBuilder b = new StringBuilder("<h1>Dashboard</h1>");
            if (isAdmin(c)) {
                Map<String, Object> cnt = new HashMap<>();
                for (var r : Db.rows("SELECT status, COUNT(*) n FROM visits GROUP BY status")) cnt.put((String) r.get("status"), r.get("n"));
                b.append("<div class=grid>");
                for (String s : new String[]{"WAITING", "BEING_ATTENDED", "READY_FOR_DISCHARGE"}) b.append("<div class=card><div class=muted>").append(label(s)).append("</div><div class=stat>").append(cnt.getOrDefault(s, 0)).append("</div></div>");
                b.append("<div class=card><div class=muted>PENDING PAYMENTS</div><div class=stat>").append(Db.row("SELECT COUNT(*) n FROM payments WHERE payment_status='PENDING'").get("n")).append("</div></div></div>");
                StringBuilder r = new StringBuilder();
                for (var v : Db.rows("SELECT v.visit_id,v.status,v.check_in_time,v.reason_for_visit,p.first_name,p.last_name FROM visits v JOIN patients p ON p.patient_id=v.patient_id WHERE v.status<>'CHECKED_OUT' ORDER BY v.check_in_time"))
                    r.append(tr("#" + v.get("visit_id"), v.get("first_name") + " " + v.get("last_name"), v.get("reason_for_visit"), label(v.get("status")), dt(v.get("check_in_time")), raw("<a class=b href='/visit/" + v.get("visit_id") + "'>Open</a>")));
                b.append("<div class=card><h2>Active visits</h2>").append(table(new String[]{"Visit", "Patient", "Reason", "Status", "Checked in", ""}, r)).append("</div>");
            } else {
                var v = Db.row("SELECT v.* FROM visits v JOIN patients p ON p.patient_id=v.patient_id WHERE p.account_id=? AND v.status<>'CHECKED_OUT' ORDER BY v.visit_id DESC", uid(c));
                if (v == null) b.append("<div class=card><p>You have no active visit.</p><a class=b href=/checkin>Check in now</a></div>");
                else b.append("<div class=card><h2>Current visit #").append(v.get("visit_id")).append("</h2><p>Status: <span class=tag>").append(label(v.get("status"))).append("</span></p><a class=b href='/visit/").append(v.get("visit_id")).append("'>Track visit / view bill / pay</a></div>");
            }
            c.html(page(c, "Dashboard", b.toString()));
        }));

        // ----- user: check-in, history, visit -----
        app.get("/checkin", U(c -> {
            if (isAdmin(c)) fail("Admins check patients in from the Patients page.");
            var p = Db.row("SELECT * FROM patients WHERE account_id=?", uid(c));
            c.html(page(c, "Check-In", "<div class=card><h1>Patient Check-In</h1>" + form(c, "/checkin", patientFields(p) + in("Reason for visit", "reason_for_visit", "", "text", "required maxlength=150") + "<button>Check in</button>") + "</div>"));
        }));
        app.post("/checkin", U(c -> {
            if (isAdmin(c)) fail("Admins check patients in from the Patients page.");
            String reason = req(c, "reason_for_visit", 150);
            var p = Db.row("SELECT patient_id FROM patients WHERE account_id=?", uid(c));
            Object pid = savePatient(c, p == null ? null : p.get("patient_id"), uid(c));
            if (hasActiveVisit(pid)) fail("You already have an active visit.");
            long vid = VisitNumbers.create(pid, reason);
            log(c, "CHECK_IN", "Visit #" + vid);
            flash(c, "Checked in. Status: Waiting.", "ok");
            c.redirect("/visit/" + vid);
        }));
        app.get("/history", U(c -> {
            StringBuilder r = new StringBuilder();
            for (var v : Db.rows("SELECT v.* FROM visits v JOIN patients p ON p.patient_id=v.patient_id WHERE p.account_id=? ORDER BY v.visit_id DESC", uid(c))) {
                BigDecimal[] t = totals(((Number) v.get("visit_id")).longValue());
                r.append(tr("#" + v.get("visit_id"), v.get("reason_for_visit"), label(v.get("status")), dt(v.get("check_in_time")), dt(v.get("check_out_time")), money(t[2]), raw("<a class=b href='/visit/" + v.get("visit_id") + "'>Details</a>")));
            }
            c.html(page(c, "My Visits", "<div class=card><h1>My visit history</h1>" + table(new String[]{"Visit", "Reason", "Status", "In", "Out", "Total", ""}, r) + "</div>"));
        }));
        app.get("/visit/{id}", U(c -> c.html(page(c, "Visit", visitPage(c, visitFor(c))))));
        app.post("/visit/{id}/pay", U(c -> {
            var v = visitFor(c); long vid = ((Number) v.get("visit_id")).longValue();
            if (isAdmin(c)) fail("Payments are made by the patient/companion; admins confirm them.");
            var bill = Db.row("SELECT bill_id FROM bills WHERE visit_id=?", vid);
            if (bill == null) fail("There is no bill yet.");
            BigDecimal[] t = totals(vid);
            BigDecimal amt = new BigDecimal(req(c, "amount", 12)).setScale(2, RoundingMode.HALF_UP);
            BigDecimal pending = bd(Db.row("SELECT COALESCE(SUM(amount_paid),0) x FROM payments WHERE bill_id=? AND payment_status='PENDING'", bill.get("bill_id")).get("x"));
            BigDecimal due = t[2].subtract(t[3]).subtract(pending);
            if (amt.signum() <= 0) fail("Amount must be greater than zero.");
            if (amt.compareTo(due) > 0) fail("Amount exceeds the balance due (" + money(due) + ", excluding pending payments).");
            long id = Db.insert("INSERT INTO payments(bill_id,method_id,amount_paid,reference_no) VALUES(?,?,?,?)", bill.get("bill_id"), cashMethodId(), amt, "CASH-" + vid + "-" + System.currentTimeMillis());
            log(c, "PAYMENT", "Cash payment #" + id + " submitted for visit #" + vid);
            flash(c, "Cash payment submitted. Please hand the cash to the cashier. Your receipt will appear here once the admin accepts it.", "ok");
            c.redirect("/visit/" + vid);
        }));
        app.get("/visit/{id}/receipt/{pid}", U(c -> {
            var v = visitFor(c); long vid = ((Number) v.get("visit_id")).longValue();   // visitFor also checks the patient owns this visit (or is admin)
            var p = Db.row("SELECT p.*, a.username confirmed_name FROM payments p JOIN bills b ON b.bill_id=p.bill_id LEFT JOIN accounts a ON a.account_id=p.confirmed_by WHERE p.payment_id=? AND b.visit_id=?", c.pathParam("pid"), vid);
            if (p == null) fail("Receipt not found.");
            if (!"CONFIRMED".equals(p.get("payment_status"))) fail("A receipt is available only after the admin accepts the payment.");
            c.html(page(c, "Receipt", receiptPage(v, p)));
        }));
        app.post("/visit/{id}/checkout", U(c -> {
            var v = visitFor(c); long vid = ((Number) v.get("visit_id")).longValue();
            checkout(vid); log(c, "CHECK_OUT", "Visit #" + vid);
            flash(c, "Checked out. Thank you!", "ok");
            c.redirect("/receipt/" + vid);
        }));

        // ----- admin: patients -----
        app.get("/admin/patients", A(c -> {
            String q = c.queryParam("q") == null ? "" : c.queryParam("q").trim();
            StringBuilder r = new StringBuilder();
            for (var p : Db.rows("SELECT * FROM patients WHERE CONCAT(first_name,' ',last_name) LIKE ? OR contact_no LIKE ? OR patient_id=? ORDER BY last_name", "%" + q + "%", "%" + q + "%", q.matches("\\d+") ? q : "0")) {
                String id = String.valueOf(p.get("patient_id"));
                String act = "<a class=b href='/admin/patients/" + id + "'>Edit</a> "
                        + (hasActiveVisit(p.get("patient_id")) ? "<span class=tag>Active visit</span> " : form(c, "/admin/patients/" + id + "/checkin", "<span class=row><input name=reason_for_visit placeholder='Reason' required style='width:150px'><button class=green>Check in</button></span>"))
                        + btn(c, "/admin/patients/" + id + "/delete", "Delete", "red", "Permanently delete this patient AND all their visits, bills, payments and refunds? This cannot be undone.");
                r.append(tr(id, p.get("last_name") + ", " + p.get("first_name"), p.get("birth_date"), p.get("sex"), p.get("contact_no"), raw(act)));
            }
            c.html(page(c, "Patients", "<div class=card><h1>Patients</h1><form class=row method=get>" + in("Search name / contact / ID", "q", q, "text", "") + "<button>Search</button> <a class='b green' href=/admin/patients/new>+ New patient</a></form></div><div class=card>"
                    + table(new String[]{"ID", "Name", "Birth date", "Sex", "Contact", "Actions"}, r) + "</div>"));
        }));
        app.get("/admin/patients/new", A(c -> c.html(page(c, "New patient", "<div class=card><h1>New patient</h1>" + form(c, "/admin/patients/save", patientFields(null) + "<button>Save</button>") + "</div>"))));
        app.get("/admin/patients/{id}", A(c -> {
            var p = Db.row("SELECT * FROM patients WHERE patient_id=?", c.pathParam("id"));
            if (p == null) fail("Patient not found.");
            c.html(page(c, "Edit patient", "<div class=card><h1>Edit patient #" + p.get("patient_id") + "</h1>" + form(c, "/admin/patients/save", "<input type=hidden name=patient_id value='" + p.get("patient_id") + "'>" + patientFields(p) + "<button>Update</button>") + "</div>"));
        }));
        app.post("/admin/patients/save", A(c -> {
            String id = c.formParam("patient_id");
            savePatient(c, id == null || id.isBlank() ? null : id, null);
            log(c, "PATIENT_SAVE", "Patient " + (id == null || id.isBlank() ? "added" : "#" + id + " updated"));
            flash(c, "Patient saved.", "ok"); c.redirect("/admin/patients");
        }));
        app.post("/admin/patients/{id}/delete", A(c -> {
            String pid = c.pathParam("id");
            // Delete the patient and everything linked to them, children first, all-or-nothing.
            Db.tx(() -> {
                String vids = "SELECT visit_id FROM visits WHERE patient_id=?";
                String bills = "SELECT bill_id FROM bills WHERE visit_id IN (" + vids + ")";
                Db.update("DELETE FROM refunds WHERE payment_id IN (SELECT payment_id FROM payments WHERE bill_id IN (" + bills + "))", pid);
                Db.update("DELETE FROM payments WHERE bill_id IN (" + bills + ")", pid);
                Db.update("DELETE FROM bills WHERE visit_id IN (" + vids + ")", pid);
                Db.update("DELETE FROM visit_procedures WHERE visit_id IN (" + vids + ")", pid);
                Db.update("DELETE FROM visits WHERE patient_id=?", pid);
                Db.update("DELETE FROM patients WHERE patient_id=?", pid);
            });
            log(c, "PATIENT_DELETE", "Patient #" + pid + " and all related visits, bills, payments and refunds deleted");
            flash(c, "Patient and all related records deleted.", "ok"); c.redirect("/admin/patients");
        }));
        app.post("/admin/patients/{id}/checkin", A(c -> {
            if (hasActiveVisit(c.pathParam("id"))) fail("Patient already has an active visit.");
            long vid = VisitNumbers.create(c.pathParam("id"), req(c, "reason_for_visit", 150));
            log(c, "CHECK_IN", "Visit #" + vid + " (by admin)");
            flash(c, "Patient checked in.", "ok"); c.redirect("/visit/" + vid);
        }));

        // ----- admin: visits, charges, discount, payments, refunds -----
        app.get("/admin/visits", A(c -> {
            String q = c.queryParam("q") == null ? "" : c.queryParam("q").trim(), st = c.queryParam("status") == null ? "" : c.queryParam("status");
            StringBuilder r = new StringBuilder();
            for (var v : Db.rows("SELECT v.*,p.first_name,p.last_name FROM visits v JOIN patients p ON p.patient_id=v.patient_id WHERE (CONCAT(p.first_name,' ',p.last_name) LIKE ? OR v.visit_id=?) AND (?='' OR v.status=?) ORDER BY v.visit_id DESC LIMIT 200",
                    "%" + q + "%", q.matches("\\d+") ? q : "0", st, st))
                r.append(tr("#" + v.get("visit_id"), v.get("first_name") + " " + v.get("last_name"), v.get("reason_for_visit"), label(v.get("status")), dt(v.get("check_in_time")), dt(v.get("check_out_time")), raw("<a class=b href='/visit/" + v.get("visit_id") + "'>Open</a>")));
            List<String[]> so = new ArrayList<>(); so.add(new String[]{"", "All statuses"});
            for (String s : new String[]{"WAITING", "BEING_ATTENDED", "READY_FOR_DISCHARGE", "CHECKED_OUT"}) so.add(new String[]{s, label(s)});
            c.html(page(c, "Visits", "<div class=card><h1>Visits &amp; tracking</h1><form class=row method=get>" + in("Search patient / visit #", "q", q, "text", "") + sel("Status", "status", so, st) + "<button>Search</button></form></div><div class=card>"
                    + table(new String[]{"Visit", "Patient", "Reason", "Status", "In", "Out", ""}, r) + "</div>"));
        }));
        app.post("/admin/visit/{id}/status", A(c -> {
            var v = visitFor(c);
            if ("CHECKED_OUT".equals(v.get("status"))) fail("Visit is already checked out.");
            String s = c.formParam("status");
            if (!List.of("WAITING", "BEING_ATTENDED", "READY_FOR_DISCHARGE").contains(s)) fail("Invalid status.");
            Db.update("UPDATE visits SET status=? WHERE visit_id=?", s, v.get("visit_id"));
            log(c, "STATUS", "Visit #" + v.get("visit_id") + " -> " + s);
            flash(c, "Status updated.", "ok"); c.redirect("/visit/" + v.get("visit_id"));
        }));
        app.post("/admin/visit/{id}/proc", A(c -> {
            var v = visitFor(c); long vid = ((Number) v.get("visit_id")).longValue();
            if ("CHECKED_OUT".equals(v.get("status"))) fail("Visit is already checked out.");
            var pr = Db.row("SELECT * FROM procedures WHERE procedure_id=? AND is_active=1", c.formParam("procedure_id"));
            if (pr == null) fail("Procedure not found or inactive.");
            int qty = Integer.parseInt(req(c, "quantity", 5));
            if (qty < 1) fail("Quantity must be at least 1.");
            Db.tx(() -> {
                Db.update("INSERT IGNORE INTO bills(visit_id) VALUES(?)", vid);
                Db.insert("INSERT INTO visit_procedures(visit_id,procedure_id,added_by,quantity,unit_price) VALUES(?,?,?,?,?)", vid, pr.get("procedure_id"), uid(c), qty, pr.get("price"));
                syncBill(vid);
            });
            log(c, "ADD_PROCEDURE", pr.get("procedure_name") + " x" + qty + " to visit #" + vid);
            flash(c, "Procedure added.", "ok"); c.redirect("/visit/" + vid);
        }));
        app.post("/admin/visit/{id}/proc/{vp}/delete", A(c -> {
            var v = visitFor(c); long vid = ((Number) v.get("visit_id")).longValue();
            if ("CHECKED_OUT".equals(v.get("status"))) fail("Visit is already checked out.");
            Db.tx(() -> { Db.update("DELETE FROM visit_procedures WHERE visit_procedure_id=? AND visit_id=?", c.pathParam("vp"), vid); syncBill(vid); });
            log(c, "REMOVE_PROCEDURE", "Charge removed from visit #" + vid);
            flash(c, "Charge removed.", "ok"); c.redirect("/visit/" + vid);
        }));
        app.post("/admin/visit/{id}/discount", A(c -> {
            var v = visitFor(c); long vid = ((Number) v.get("visit_id")).longValue();
            String d = c.formParam("discount_id");
            Db.tx(() -> {
                Db.update("INSERT IGNORE INTO bills(visit_id) VALUES(?)", vid);
                Db.update("UPDATE bills SET discount_id=? WHERE visit_id=?", d == null || d.isBlank() ? null : d, vid);
                syncBill(vid);
            });
            log(c, "DISCOUNT", "Discount set for visit #" + vid + " (eligibility verified manually)");
            flash(c, "Discount updated.", "ok"); c.redirect("/visit/" + vid);
        }));
        app.post("/admin/payment/{pid}/{act}", A(c -> {
            var p = Db.row("SELECT p.*, b.visit_id FROM payments p JOIN bills b ON b.bill_id=p.bill_id WHERE p.payment_id=?", c.pathParam("pid"));
            if (p == null) fail("Payment not found.");
            long vid = ((Number) p.get("visit_id")).longValue();
            if (!"PENDING".equals(p.get("payment_status"))) fail("Only pending payments can be confirmed or failed.");
            boolean ok = "confirm".equals(c.pathParam("act"));
            Db.tx(() -> {   // confirm payment + update bill + log = one transaction
                Db.update("UPDATE payments SET payment_status=?, confirmed_by=? WHERE payment_id=?", ok ? "CONFIRMED" : "FAILED", uid(c), p.get("payment_id"));
                syncBill(vid);
                log(c, ok ? "PAY_CONFIRM" : "PAY_FAIL", "Payment #" + p.get("payment_id") + " for visit #" + vid);
            });
            flash(c, ok ? "Cash payment accepted. The patient can now view the receipt." : "Cash payment rejected.", "ok"); c.redirect("/visit/" + vid);
        }));
        app.post("/admin/payment/{pid}/refund", A(c -> {
            var p = Db.row("SELECT p.*, b.visit_id FROM payments p JOIN bills b ON b.bill_id=p.bill_id WHERE p.payment_id=?", c.pathParam("pid"));
            if (p == null || !"CONFIRMED".equals(p.get("payment_status"))) fail("Only confirmed payments can be refunded.");
            long vid = ((Number) p.get("visit_id")).longValue();
            BigDecimal amt = new BigDecimal(req(c, "refund_amount", 12)).setScale(2, RoundingMode.HALF_UP);
            String reason = req(c, "reason", 255);
            BigDecimal left = bd(p.get("amount_paid")).subtract(bd(Db.row("SELECT COALESCE(SUM(refund_amount),0) x FROM refunds WHERE payment_id=?", p.get("payment_id")).get("x")));
            if (amt.signum() <= 0) fail("Refund must be greater than zero.");
            if (amt.compareTo(left) > 0) fail("Refund exceeds the refundable amount (" + money(left) + ").");
            Db.tx(() -> {
                Db.insert("INSERT INTO refunds(payment_id,refunded_by,refund_amount,reason) VALUES(?,?,?,?)", p.get("payment_id"), uid(c), amt, reason);
                syncBill(vid);
                log(c, "REFUND", money(amt) + " refunded on payment #" + p.get("payment_id"));
            });
            flash(c, "Refund recorded.", "ok"); c.redirect("/visit/" + vid);
        }));

        // ----- admin: procedures -----
        app.get("/admin/procedures", A(c -> {
            StringBuilder r = new StringBuilder();
            for (var p : Db.rows("SELECT * FROM procedures ORDER BY procedure_name")) {
                String id = String.valueOf(p.get("procedure_id"));
                r.append("<tr><td colspan=4>" + form(c, "/admin/procedures/save", "<input type=hidden name=procedure_id value='" + id + "'><div class=row>" + in("Name", "procedure_name", p.get("procedure_name"), "text", "required maxlength=100")
                        + in("Description", "description", p.get("description"), "text", "maxlength=255") + in("Price", "price", p.get("price"), "number", "required min=0 step=0.01") + "<button>Save</button></div>")
                        + "</td><td>" + (isOn(p.get("is_active")) ? "<span class=tag>Active</span>" : "<span class='tag muted'>Inactive</span>") + " "
                        + btn(c, "/admin/procedures/" + id + "/toggle", isOn(p.get("is_active")) ? "Deactivate" : "Activate", "gray", null) + "</td></tr>");
            }
            c.html(page(c, "Procedures", "<div class=card><h1>Procedures &amp; prices</h1>" + form(c, "/admin/procedures/save", "<div class=row>" + in("Name", "procedure_name", "", "text", "required maxlength=100")
                    + in("Description", "description", "", "text", "maxlength=255") + in("Price", "price", "", "number", "required min=0 step=0.01") + "<button class=green>Add</button></div>") + "</div><div class=card><div class=scroll><table>" + r + "</table></div></div>"));
        }));
        app.post("/admin/procedures/save", A(c -> {
            String id = c.formParam("procedure_id"), n = req(c, "procedure_name", 100), d = c.formParam("description");
            BigDecimal price = new BigDecimal(req(c, "price", 12)).setScale(2, RoundingMode.HALF_UP);
            if (price.signum() < 0) fail("Price cannot be negative.");
            if (id == null || id.isBlank()) Db.insert("INSERT INTO procedures(procedure_name,description,price) VALUES(?,?,?)", n, d == null || d.isBlank() ? null : d.trim(), price);
            else Db.update("UPDATE procedures SET procedure_name=?, description=?, price=? WHERE procedure_id=?", n, d == null || d.isBlank() ? null : d.trim(), price, id);
            log(c, "PROCEDURE_SAVE", n); flash(c, "Procedure saved. (Past bills keep their old price.)", "ok"); c.redirect("/admin/procedures");
        }));
        app.post("/admin/procedures/{id}/toggle", A(c -> { Db.update("UPDATE procedures SET is_active=1-is_active WHERE procedure_id=?", c.pathParam("id")); c.redirect("/admin/procedures"); }));

        // ----- admin: discounts -----
        app.get("/admin/discounts", A(c -> {
            StringBuilder r = new StringBuilder();
            for (var d : Db.rows("SELECT * FROM discounts ORDER BY discount_name")) {
                boolean on = isOn(d.get("is_active"));
                r.append(tr(d.get("discount_name"), d.get("discount_type"), d.get("discount_value"), on ? "Active" : "Inactive", raw(btn(c, "/admin/discounts/" + d.get("discount_id") + "/toggle", on ? "Deactivate" : "Activate", "gray", null))));
            }
            c.html(page(c, "Discounts", "<div class=card><h1>Discounts</h1>" + form(c, "/admin/discounts/save", "<div class=row>" + in("Name", "discount_name", "", "text", "required maxlength=50")
                    + sel("Type", "discount_type", List.of(new String[]{"PERCENTAGE", "Percentage"}, new String[]{"FIXED", "Fixed amount"}), "") + in("Value", "discount_value", "", "number", "required min=0.01 step=0.01") + "<button class=green>Add</button></div>")
                    + "</div><div class=card>" + table(new String[]{"Name", "Type", "Value", "Status", ""}, r) + "</div>"));
        }));
        app.post("/admin/discounts/save", A(c -> {
            String n = req(c, "discount_name", 50), t = req(c, "discount_type", 12);
            BigDecimal v = new BigDecimal(req(c, "discount_value", 12));
            if (v.signum() <= 0 || ("PERCENTAGE".equals(t) && v.compareTo(BigDecimal.valueOf(100)) > 0)) fail("Invalid discount value.");
            Db.insert("INSERT INTO discounts(discount_name,discount_type,discount_value) VALUES(?,?,?)", n, t, v);
            log(c, "DISCOUNT_ADD", n); flash(c, "Discount added.", "ok"); c.redirect("/admin/discounts");
        }));
        app.post("/admin/discounts/{id}/toggle", A(c -> { Db.update("UPDATE discounts SET is_active=1-is_active WHERE discount_id=?", c.pathParam("id")); c.redirect("/admin/discounts"); }));

        // ----- admin: accounts + logs -----
        app.get("/admin/accounts", A(c -> {
            StringBuilder r = new StringBuilder();
            for (var a : Db.rows("SELECT account_id,username,role,created_at FROM accounts ORDER BY account_id")) r.append(tr(a.get("account_id"), a.get("username"), a.get("role"), dt(a.get("created_at"))));
            c.html(page(c, "Accounts", "<div class=card><h1>Accounts</h1>" + form(c, "/admin/accounts/save", "<div class=row>" + in("Username", "username", "", "text", "required maxlength=50") + in("Password", "password", "", "password", "required minlength=6")
                    + sel("Role", "role", List.of(new String[]{"ADMIN", "Admin"}, new String[]{"USER", "User"}), "ADMIN") + "<button class=green>Create</button></div>") + "</div><div class=card>" + table(new String[]{"ID", "Username", "Role", "Created"}, r) + "</div>"));
        }));
        app.post("/admin/accounts/save", A(c -> {
            String role = req(c, "role", 5);
            if (!role.equals("ADMIN") && !role.equals("USER")) fail("Invalid role.");
            String p = req(c, "password", 100);
            if (p.length() < 6) fail("Password must be at least 6 characters.");
            Db.insert("INSERT INTO accounts(username,password_hash,role) VALUES(?,?,?)", req(c, "username", 50), BCrypt.hashpw(p, BCrypt.gensalt()), role);
            log(c, "ACCOUNT_ADD", "New " + role + " account"); flash(c, "Account created.", "ok"); c.redirect("/admin/accounts");
        }));
        app.get("/admin/logs", A(c -> {
            StringBuilder r = new StringBuilder();
            for (var l : Db.rows("SELECT l.*, a.username FROM activity_logs l JOIN accounts a ON a.account_id=l.account_id ORDER BY l.log_id DESC LIMIT 300"))
                r.append(tr(dt(l.get("log_time")), l.get("username"), l.get("action_type"), l.get("description")));
            c.html(page(c, "Logs", "<div class=card><h1>Activity logs</h1>" + table(new String[]{"Time", "Account", "Action", "Details"}, r) + "</div>"));
        }));
        return app;
    }

    // ---------- visit detail (shared by user and admin) ----------
    /** The one and only payment method: cash. Uses the existing "Cash" row, or creates it if missing. */
    static Object cashMethodId() {
        var m = Db.row("SELECT method_id FROM payment_methods WHERE UPPER(method_type)='CASH' OR UPPER(method_name)='CASH' ORDER BY method_id LIMIT 1");
        if (m != null) return m.get("method_id");
        try { return Db.insert("INSERT INTO payment_methods(method_name,method_type) VALUES('Cash','CASH')"); }
        catch (RuntimeException e) { throw new IllegalArgumentException("The Cash payment method is not set up in the payment_methods table."); }
    }

    /** Printable official receipt for one ACCEPTED (confirmed) cash payment. */
    static String receiptPage(Map<String, Object> v, Map<String, Object> p) {
        long vid = ((Number) v.get("visit_id")).longValue();
        BigDecimal[] t = totals(vid);
        BigDecimal paid = bd(p.get("amount_paid"));
        BigDecimal refunded = bd(Db.row("SELECT COALESCE(SUM(refund_amount),0) x FROM refunds WHERE payment_id=?", p.get("payment_id")).get("x"));
        StringBuilder r = new StringBuilder();
        for (var x : Db.rows("SELECT vp.quantity, vp.unit_price, pr.procedure_name FROM visit_procedures vp JOIN procedures pr ON pr.procedure_id=vp.procedure_id WHERE vp.visit_id=? ORDER BY vp.visit_procedure_id", vid))
            r.append(tr(x.get("procedure_name"), x.get("quantity"), money(bd(x.get("unit_price"))), money(bd(x.get("unit_price")).multiply(bd(x.get("quantity"))))));
        String no = String.format("OR-%06d", ((Number) p.get("payment_id")).longValue());
        BigDecimal balance = t[2].subtract(t[3]).max(BigDecimal.ZERO);
        return "<div class=card style='max-width:640px;margin:auto'><h1 style='text-align:center;margin-bottom:0'>Admito</h1>"
                + "<p style='text-align:center;margin-top:4px' class=muted>OFFICIAL RECEIPT</p><hr>"
                + "<p><b>Receipt no.:</b> " + no + "<br><b>Date accepted:</b> " + dt(p.get("payment_date")) + "<br><b>Patient:</b> " + esc(v.get("first_name") + " " + v.get("last_name"))
                + "<br><b>Visit no.:</b> #" + vid + "<br><b>Payment method:</b> Cash<br><b>Accepted by:</b> " + esc(p.get("confirmed_name")) + "</p>"
                + "<div class=scroll>" + table(new String[]{"Procedure", "Qty", "Unit price", "Amount"}, r) + "</div>"
                + "<p style='text-align:right'>Subtotal: <b>" + money(t[0]) + "</b><br>Discount: <b>-" + money(t[1]) + "</b><br>Total due: <b>" + money(t[2]) + "</b></p><hr>"
                + "<p style='text-align:right;font-size:1.2em'>Cash received: <b>" + money(paid) + "</b></p>"
                + (refunded.signum() > 0 ? "<p style='text-align:right'>Refunded: <b>" + money(refunded) + "</b></p>" : "")
                + "<p style='text-align:right'>Remaining balance: <b>" + money(balance) + "</b></p>"
                + "<p style='text-align:center' class=muted>Thank you!</p>"
                + "<p class=noprint style='text-align:center'><button onclick='window.print()'>Print receipt</button> <a class='b gray' href='/visit/" + vid + "'>Back to visit</a></p></div>";
    }

    static String visitPage(Context c, Map<String, Object> v) {
        boolean admin = isAdmin(c);
        long vid = ((Number) v.get("visit_id")).longValue();
        boolean done = "CHECKED_OUT".equals(v.get("status"));
        BigDecimal[] t = totals(vid);
        var bill = Db.row("SELECT * FROM bills WHERE visit_id=?", vid);
        StringBuilder b = new StringBuilder("<div class=card><h1>Visit #" + vid + "</h1><p><b>" + esc(v.get("first_name") + " " + v.get("last_name")) + "</b> &middot; " + esc(v.get("reason_for_visit"))
                + "</p><p>Status: <span class=tag>" + esc(label(v.get("status"))) + "</span> &nbsp; In: " + dt(v.get("check_in_time")) + " &nbsp; Out: " + dt(v.get("check_out_time")) + "</p>");
        if (admin && !done) {
            List<String[]> so = new ArrayList<>();
            for (String s : new String[]{"WAITING", "BEING_ATTENDED", "READY_FOR_DISCHARGE"}) so.add(new String[]{s, label(s)});
            b.append(form(c, "/admin/visit/" + vid + "/status", "<div class=row>" + sel("Update status", "status", so, v.get("status")) + "<button>Update</button></div>"));
        }
        if (done) b.append("<p><a class='b green' href='/receipt/" + vid + "'>View / print receipt</a></p>");
        if (!done) b.append(btn(c, "/visit/" + vid + "/checkout", "Check out", "green", "Check out this patient?")).append(" <span class=muted>(allowed only when the bill is paid)</span>");
        b.append("</div>");

        // charges
        StringBuilder r = new StringBuilder();
        for (var p : Db.rows("SELECT vp.*, pr.procedure_name FROM visit_procedures vp JOIN procedures pr ON pr.procedure_id=vp.procedure_id WHERE vp.visit_id=? ORDER BY vp.visit_procedure_id", vid)) {
            BigDecimal line = bd(p.get("unit_price")).multiply(bd(p.get("quantity")));
            r.append(tr(p.get("procedure_name"), p.get("quantity"), money(bd(p.get("unit_price"))), money(line),
                    raw(admin && !done ? btn(c, "/admin/visit/" + vid + "/proc/" + p.get("visit_procedure_id") + "/delete", "Remove", "red", "Remove this charge?") : "")));
        }
        b.append("<div class=card><h2>Itemized charges</h2>").append(table(new String[]{"Procedure", "Qty", "Unit price", "Amount", ""}, r));
        if (admin && !done) {
            List<String[]> po = new ArrayList<>();
            for (var p : Db.rows("SELECT * FROM procedures WHERE is_active=1 ORDER BY procedure_name")) po.add(new String[]{String.valueOf(p.get("procedure_id")), p.get("procedure_name") + " - " + money(bd(p.get("price")))});
            b.append(form(c, "/admin/visit/" + vid + "/proc", "<div class=row>" + sel("Add procedure", "procedure_id", po, "") + in("Qty", "quantity", "1", "number", "min=1 required") + "<button class=green>Add</button></div>"));
            List<String[]> dopts = new ArrayList<>(); dopts.add(new String[]{"", "No discount"});
            for (var d : Db.rows("SELECT * FROM discounts WHERE is_active=1")) dopts.add(new String[]{String.valueOf(d.get("discount_id")), d.get("discount_name") + " (" + d.get("discount_value") + ("PERCENTAGE".equals(d.get("discount_type")) ? "%" : " fixed") + ")"});
            b.append(form(c, "/admin/visit/" + vid + "/discount", "<div class=row>" + sel("Discount (verify eligibility manually)", "discount_id", dopts, bill == null ? "" : bill.get("discount_id")) + "<button>Apply</button></div>"));
        }
        BigDecimal balance = t[2].subtract(t[3]);
        b.append("<p style='text-align:right'>Subtotal: <b>" + money(t[0]) + "</b><br>Discount: <b>-" + money(t[1]) + "</b><br>Total due: <b style='font-size:1.3em'>" + money(t[2]) + "</b><br>Paid (net of refunds): <b>" + money(t[3])
                + "</b><br>Balance: <b>" + money(balance.max(BigDecimal.ZERO)) + "</b><br>Bill: <span class=tag>" + (bill == null ? "NO BILL YET" : bill.get("bill_status")) + "</span></p></div>");

        // payments
        if (bill != null) {
            StringBuilder pr = new StringBuilder();
            for (var p : Db.rows("SELECT p.*, m.method_name FROM payments p JOIN payment_methods m ON m.method_id=p.method_id WHERE p.bill_id=? ORDER BY p.payment_id", bill.get("bill_id"))) {
                String id = String.valueOf(p.get("payment_id")), st = (String) p.get("payment_status"), act = "";
                if (admin && st.equals("PENDING")) act = btn(c, "/admin/payment/" + id + "/confirm", "Accept cash", "green", null) + btn(c, "/admin/payment/" + id + "/fail", "Reject", "red", null);
                if (admin && st.equals("CONFIRMED")) act = form(c, "/admin/payment/" + id + "/refund", "<span class=row><input name=refund_amount type=number step=0.01 min=0.01 placeholder=Amount required style='width:90px'><input name=reason placeholder=Reason required><button class=red>Refund</button></span>");
                if (st.equals("CONFIRMED")) act = "<a class='b gray' href='/visit/" + vid + "/receipt/" + id + "'>Receipt</a> " + act;
                BigDecimal refunded = bd(Db.row("SELECT COALESCE(SUM(refund_amount),0) x FROM refunds WHERE payment_id=?", p.get("payment_id")).get("x"));
                pr.append(tr("#" + id, p.get("method_name"), p.get("reference_no"), money(bd(p.get("amount_paid"))), st + (refunded.signum() > 0 ? " (refunded " + money(refunded) + ")" : ""), dt(p.get("payment_date")), raw(act)));
            }
            b.append("<div class=card><h2>Payments</h2>").append(table(new String[]{"No.", "Method", "Ref.", "Amount", "Status", "Date", ""}, pr));
            if (!admin && !done && balance.signum() > 0) {
                b.append("<h2 style='margin-top:16px'>Pay your bill (cash only)</h2>").append(form(c, "/visit/" + vid + "/pay", "<div class=row>"
                        + in("Amount to pay in cash", "amount", balance.setScale(2, RoundingMode.HALF_UP), "number", "required min=0.01 step=0.01") + "<button class=green>Pay with cash</button></div>"
                        + "<p class=muted>Cash is the only accepted payment method. After submitting, hand the cash to the cashier. Once the admin accepts the payment, your receipt appears in the table above.</p>"));
            }
            b.append("</div>");
        }
        return b.toString();
    }
}
