package admito;

import io.javalin.Javalin;
import io.javalin.http.Context;
import org.mindrot.jbcrypt.BCrypt;

import java.security.SecureRandom;
import java.util.Map;

/** Staff (administrator) account management: add, reset password, deactivate / reactivate. */
public final class Staff {
    private Staff() {}

    private static final SecureRandom RANDOM = new SecureRandom();
    /** No 0/O/1/l/I, so a temporary password can be read out or typed without mistakes. */
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";

    /** Adds the two account columns on existing databases, so schema.sql does not have to be run again. */
    static void init() {
        addColumn("is_active", "TINYINT(1) NOT NULL DEFAULT 1");
        addColumn("must_change_password", "TINYINT(1) NOT NULL DEFAULT 0");
    }

    private static void addColumn(String name, String definition) {
        var found = Db.row("SELECT 1 x FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='accounts' AND COLUMN_NAME=?", name);
        if (found == null) Db.update("ALTER TABLE accounts ADD COLUMN " + name + " " + definition);
    }

    static boolean flag(Object value, boolean whenMissing) {
        if (value == null) return whenMissing;
        if (value instanceof Boolean b) return b;
        return value instanceof Number n && n.intValue() != 0;
    }

    /** False once an administrator has deactivated the account. */
    static boolean active(Object accountId) {
        var row = Db.row("SELECT is_active FROM accounts WHERE account_id=?", accountId);
        return row != null && flag(row.get("is_active"), true);
    }

    static void register(Javalin app) {
        app.get("/api/accounts", c -> Api.admin(c, () -> c.json(Db.rows(
                "SELECT account_id,username,is_active,must_change_password,created_at FROM accounts WHERE role='ADMIN' ORDER BY account_id"))));
        app.post("/api/accounts", c -> Api.admin(c, () -> add(c)));
        app.post("/api/accounts/{id}/reset", c -> Api.admin(c, () -> reset(c)));
        app.post("/api/accounts/{id}/active", c -> Api.admin(c, () -> setActive(c)));
    }

    static void add(Context c) {
        var in = Api.body(c);
        String username = Api.text(in.get("username"));
        String password = Api.text(in.get("password"));
        if (username.isBlank() || username.length() > 50) throw new IllegalArgumentException("Enter a valid username.");
        if (password.length() < 6) throw new IllegalArgumentException("Password must be at least 6 characters.");
        long id = Db.insert("INSERT INTO accounts(username,password_hash,role,is_active,must_change_password) VALUES(?,?,'ADMIN',1,1)",
                username, BCrypt.hashpw(password, BCrypt.gensalt()));
        Main.log(c, "ACCOUNT_ADD", "New ADMIN account");
        c.status(201).json(Map.of("account_id", id, "username", username, "is_active", true, "must_change_password", true,
                "created_at", java.time.LocalDateTime.now().toString()));
    }

    /** The target must be another administrator. Your own password is changed in My profile. */
    private static int target(Context c) {
        int id = Integer.parseInt(c.pathParam("id"));
        var row = Db.row("SELECT role FROM accounts WHERE account_id=?", id);
        if (row == null || !"ADMIN".equals(row.get("role"))) throw new IllegalArgumentException("Staff account not found.");
        if (Main.uid(c) != null && Main.uid(c) == id) throw new IllegalArgumentException("Use My profile to manage your own account.");
        return id;
    }

    static void reset(Context c) {
        int id = target(c);
        StringBuilder temp = new StringBuilder();
        for (int i = 0; i < 10; i++) temp.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        Db.update("UPDATE accounts SET password_hash=?, must_change_password=1 WHERE account_id=?", BCrypt.hashpw(temp.toString(), BCrypt.gensalt()), id);
        Main.log(c, "STAFF_RESET", "Staff password reset");
        c.json(Map.of("ok", true, "tempPassword", temp.toString()));
    }

    static void setActive(Context c) {
        int id = target(c);
        boolean active = Boolean.TRUE.equals(Api.body(c).get("active"));
        if (!active) {
            var others = Db.row("SELECT COUNT(*) n FROM accounts WHERE role='ADMIN' AND is_active=1 AND account_id<>?", id);
            if (others == null || ((Number) others.get("n")).intValue() < 1)
                throw new IllegalArgumentException("At least one active administrator must remain.");
        }
        Db.update("UPDATE accounts SET is_active=? WHERE account_id=?", active ? 1 : 0, id);
        Main.log(c, active ? "STAFF_ACTIVATE" : "STAFF_DEACTIVATE", active ? "Staff account reactivated" : "Staff account deactivated");
        c.json(Map.of("ok", true, "is_active", active));
    }
}
