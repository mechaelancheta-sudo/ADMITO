package admito;

import io.javalin.Javalin;
import io.javalin.http.Context;
import org.mindrot.jbcrypt.BCrypt;

import java.util.*;

/** "My profile" endpoints. Every route works only on the signed-in account (admin or patient). */
public final class Profile {
    private Profile() {}

    /** Largest accepted picture after decoding. The UI shrinks photos to 320x320, far below this. */
    static final int MAX_AVATAR_BYTES = 500 * 1024;

    static final String TABLE = """
            CREATE TABLE IF NOT EXISTS account_profiles (
              account_id   INT PRIMARY KEY,
              display_name VARCHAR(80),
              email        VARCHAR(120),
              phone        VARCHAR(30),
              bio          VARCHAR(300),
              avatar       MEDIUMTEXT,
              FOREIGN KEY (account_id) REFERENCES accounts(account_id) ON DELETE CASCADE
            )""";

    /** Creates the table on existing databases, so schema.sql does not have to be run again. */
    static void init() {
        Db.update(TABLE);
    }

    static void register(Javalin app) {
        app.get("/api/profile", c -> Api.protect(c, false, () -> show(c)));
        app.put("/api/profile", c -> Api.protect(c, false, () -> save(c)));
        app.put("/api/profile/avatar", c -> Api.protect(c, false, () -> saveAvatar(c)));
        app.delete("/api/profile/avatar", c -> Api.protect(c, false, () -> removeAvatar(c)));
        app.put("/api/profile/password", c -> Api.protect(c, false, () -> changePassword(c)));
    }

    static void show(Context c) {
        var row = Db.row("SELECT a.username, a.role, a.created_at, p.display_name, p.email, p.phone, p.bio, p.avatar, pt.contact_no "
                + "FROM accounts a LEFT JOIN account_profiles p ON p.account_id=a.account_id "
                + "LEFT JOIN patients pt ON pt.account_id=a.account_id WHERE a.account_id=?", Main.uid(c));
        if (row == null) { Api.error(c, 404, "Account not found."); return; }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("username", row.get("username"));
        out.put("role", row.get("role"));
        out.put("createdAt", String.valueOf(row.get("created_at")));
        out.put("displayName", Api.text(row.get("display_name")));
        out.put("email", Api.text(row.get("email")));
        // A patient who already checked in has a contact number on their patient record; show that one.
        out.put("phone", Api.text(row.get("contact_no") != null ? row.get("contact_no") : row.get("phone")));
        out.put("bio", Api.text(row.get("bio")));
        out.put("avatar", Api.text(row.get("avatar")));
        c.json(out);
    }

    static void save(Context c) {
        var in = Api.body(c);
        String name = Api.text(in.get("displayName"));
        String email = Api.text(in.get("email"));
        String phone = Api.text(in.get("phone"));
        String bio = Api.text(in.get("bio"));
        if (name.length() > 80) throw new IllegalArgumentException("Display name must be 80 characters or fewer.");
        if (!email.isEmpty() && (email.length() > 120 || !email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")))
            throw new IllegalArgumentException("Enter a valid email address.");
        if (!phone.isEmpty() && !phone.matches("[0-9+ ]{1,30}"))
            throw new IllegalArgumentException("Phone may contain digits, spaces and + only (30 characters at most).");
        if (bio.length() > 300) throw new IllegalArgumentException("About me must be 300 characters or fewer.");
        Db.update("INSERT INTO account_profiles(account_id,display_name,email,phone,bio) VALUES(?,?,?,?,?) "
                + "ON DUPLICATE KEY UPDATE display_name=?, email=?, phone=?, bio=?",
                Main.uid(c), name, email, phone, bio, name, email, phone, bio);
        // Keep the clinic's patient record in step. A blank phone never erases the clinic's contact number.
        if (!phone.isEmpty()) Db.update("UPDATE patients SET contact_no=? WHERE account_id=?", phone, Main.uid(c));
        Main.log(c, "PROFILE_SAVE", "Profile updated");
        show(c);
    }

    static void saveAvatar(Context c) {
        String image = Api.text(Api.body(c).get("image"));
        checkImage(image);
        Db.update("INSERT INTO account_profiles(account_id,avatar) VALUES(?,?) ON DUPLICATE KEY UPDATE avatar=?", Main.uid(c), image, image);
        Main.log(c, "PROFILE_PHOTO", "Profile picture updated");
        show(c);
    }

    /** Accepts only a base64 JPEG, PNG or WebP data URL whose first bytes match the declared type. */
    static void checkImage(String image) {
        var m = java.util.regex.Pattern.compile("^data:image/(jpeg|png|webp);base64,([A-Za-z0-9+/]+={0,2})$").matcher(image);
        if (!m.matches()) throw new IllegalArgumentException("Choose a JPG, PNG or WebP picture.");
        byte[] b;
        try { b = Base64.getDecoder().decode(m.group(2)); }
        catch (IllegalArgumentException e) { throw new IllegalArgumentException("That picture file is damaged."); }
        if (b.length > MAX_AVATAR_BYTES) throw new IllegalArgumentException("That picture is too large.");
        boolean ok = switch (m.group(1)) {
            case "jpeg" -> b.length > 3 && (b[0] & 255) == 0xFF && (b[1] & 255) == 0xD8 && (b[2] & 255) == 0xFF;
            case "png" -> b.length > 8 && (b[0] & 255) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G';
            default -> b.length > 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P';
        };
        if (!ok) throw new IllegalArgumentException("That file is not a valid picture.");
    }

    static void removeAvatar(Context c) {
        Db.update("UPDATE account_profiles SET avatar=NULL WHERE account_id=?", Main.uid(c));
        Main.log(c, "PROFILE_PHOTO", "Profile picture removed");
        show(c);
    }

    static void changePassword(Context c) {
        var in = Api.body(c);
        // Not trimmed differently from login/registration, which both trim passwords.
        String current = Api.text(in.get("current"));
        String next = Api.text(in.get("password"));
        String confirm = Api.text(in.get("confirm"));
        var account = Db.row("SELECT password_hash FROM accounts WHERE account_id=?", Main.uid(c));
        if (account == null || !BCrypt.checkpw(current, String.valueOf(account.get("password_hash"))))
            throw new IllegalArgumentException("Your current password is incorrect.");
        if (next.length() < 6) throw new IllegalArgumentException("New password must be at least 6 characters.");
        if (!next.equals(confirm)) throw new IllegalArgumentException("New passwords do not match.");
        if (next.equals(current)) throw new IllegalArgumentException("Choose a password different from the current one.");
        Db.update("UPDATE accounts SET must_change_password=0 WHERE account_id=?", Main.uid(c));
        c.sessionAttribute("mustChange", false);
        Db.update("UPDATE accounts SET password_hash=? WHERE account_id=?", BCrypt.hashpw(next, BCrypt.gensalt()), Main.uid(c));
        Main.log(c, "PASSWORD_CHANGE", "Password changed");
        c.json(Map.of("ok", true));
    }
}
