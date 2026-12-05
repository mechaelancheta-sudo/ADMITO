package admito;

import java.sql.*;
import java.util.*;

/** Connection manager + CRUD helpers. Every query uses PreparedStatement (prevents SQL injection). */
public class Db {
//:mv Change these (or set env vars DB_URL / DB_USER / DB_PASS) to match your MySQL setup.
    static final String URL = env("DB_URL", "jdbc:mysql://localhost:3306/admito_db?useSSL=false&allowPublicKeyRetrieval=true");
    static final String USER = env("DB_USER", "root");
    static final String PASS = env("DB_PASS", "root");

    private static final ThreadLocal<Connection> TX = new ThreadLocal<>();

    interface Body { void run() throws Exception; }

    static String env(String k, String d) { String v = System.getenv(k); return v == null ? d : v; }

    /** Runs several statements as one transaction: commit on success, rollback on any error. */
    static void tx(Body b) {
        try (Connection c = DriverManager.getConnection(URL, USER, PASS)) {
            c.setAutoCommit(false);
            TX.set(c);
            try { b.run(); c.commit(); }
            catch (Exception e) { c.rollback(); throw e instanceof RuntimeException r ? r : new RuntimeException(e); }
            finally { TX.remove(); }
        } catch (SQLException e) { throw new RuntimeException(e); }
    }

    private static PreparedStatement prep(Connection c, String sql, Object[] p, boolean keys) throws SQLException {
        PreparedStatement s = keys ? c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS) : c.prepareStatement(sql);
        for (int i = 0; i < p.length; i++) s.setObject(i + 1, p[i]);
        return s;
    }

    static List<Map<String, Object>> rows(String sql, Object... p) {
        Connection c = TX.get();
        boolean own = c == null;
        try {
            if (own) c = DriverManager.getConnection(URL, USER, PASS);
            try (PreparedStatement s = prep(c, sql, p, false); ResultSet r = s.executeQuery()) {
                List<Map<String, Object>> out = new ArrayList<>();
                ResultSetMetaData md = r.getMetaData();
                while (r.next()) {
                    Map<String, Object> m = new LinkedHashMap<>();
                    for (int i = 1; i <= md.getColumnCount(); i++) m.put(md.getColumnLabel(i), r.getObject(i));
                    out.add(m);
                }
                return out;
            }
        } catch (SQLException e) { throw new RuntimeException(e); }
        finally { if (own && c != null) try { c.close(); } catch (SQLException ignored) {} }
    }

    static Map<String, Object> row(String sql, Object... p) {
        var l = rows(sql, p);
        return l.isEmpty() ? null : l.get(0);
    }

    /** INSERT; returns generated key. */
    static long insert(String sql, Object... p) {
        Connection c = TX.get();
        boolean own = c == null;
        try {
            if (own) c = DriverManager.getConnection(URL, USER, PASS);
            try (PreparedStatement s = prep(c, sql, p, true)) {
                s.executeUpdate();
                try (ResultSet k = s.getGeneratedKeys()) { return k.next() ? k.getLong(1) : 0; }
            }
        } catch (SQLException e) { throw new RuntimeException(e); }
        finally { if (own && c != null) try { c.close(); } catch (SQLException ignored) {} }
    }

    /** UPDATE / DELETE; returns affected rows. */
    static int update(String sql, Object... p) {
        Connection c = TX.get();
        boolean own = c == null;
        try {
            if (own) c = DriverManager.getConnection(URL, USER, PASS);
            try (PreparedStatement s = prep(c, sql, p, false)) { return s.executeUpdate(); }
        } catch (SQLException e) { throw new RuntimeException(e); }
        finally { if (own && c != null) try { c.close(); } catch (SQLException ignored) {} }
    }

    /** Deletes every activity log entry from before today (i.e. before the most recent 12:00 AM). */
    static void purgeOldLogs() {
        try {
            int n = update("DELETE FROM activity_logs WHERE log_time < ?", java.time.LocalDate.now().atStartOfDay());
            System.out.println("Activity log cleared: " + n + " entr" + (n == 1 ? "y" : "ies") + " deleted.");
        } catch (Exception e) {
            System.err.println("Could not clear the activity log: " + e.getMessage());
        }
    }

    /** Starts a background thread that clears the activity log every day at 12:00 AM (server local time). */
    static void scheduleLogCleanup() {
        Thread t = new Thread(() -> {
            while (true) {
                try {
                    java.time.ZonedDateTime now = java.time.ZonedDateTime.now();
                    java.time.ZonedDateTime next = now.toLocalDate().plusDays(1).atStartOfDay(now.getZone());
                    Thread.sleep(Math.max(1000, java.time.Duration.between(now, next).toMillis() + 1000));
                    purgeOldLogs();
                } catch (InterruptedException e) { return; }
            }
        }, "log-cleanup");
        t.setDaemon(true);   // never keeps the app alive on its own
        t.start();
    }

    /** Turns an exception into a message that is safe to show the user. */
    static String friendly(Throwable e) {
        if (e instanceof IllegalArgumentException) return e.getMessage();
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof SQLIntegrityConstraintViolationException) {
                String m = String.valueOf(t.getMessage());
                if (m.contains("Duplicate")) return "That value already exists (duplicate).";
                if (m.contains("foreign key")) return "Action not allowed: the record is linked to other records.";
                return "Data rejected by a database constraint.";
            }
            if (t instanceof SQLException s && String.valueOf(s.getMessage()).contains("Check constraint"))
                return "Data rejected by a database check constraint.";
        }
        return "Something went wrong: " + e.getMessage();
    }
}
