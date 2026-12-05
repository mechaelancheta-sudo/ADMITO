package admito;

import io.javalin.Javalin;
import io.javalin.http.Context;

import java.util.Map;

/** The clinic's name, shared by every screen. Anyone may read it (the login page shows it); only admins may change it. */
public final class Clinic {
    private Clinic() {}

    static final String TABLE = """
            CREATE TABLE IF NOT EXISTS clinic_settings (
              setting_id  TINYINT PRIMARY KEY,
              clinic_name VARCHAR(100) NOT NULL
            )""";

    /** Creates the table on existing databases. */
    static void init() {
        Db.update(TABLE);
    }

    static void register(Javalin app) {
        app.get("/api/clinic", c -> {
            try { show(c); }
            catch (Exception e) { e.printStackTrace(); Api.error(c, 500, Db.friendly(e)); }
        });
        app.put("/api/clinic", c -> Api.protect(c, true, () -> save(c)));
    }

    static String name() {
        var row = Db.row("SELECT clinic_name FROM clinic_settings WHERE setting_id=1");
        return row == null ? "" : Api.text(row.get("clinic_name"));
    }

    static void show(Context c) {
        c.json(Map.of("name", name()));
    }

    static void save(Context c) {
        String name = Api.text(Api.body(c).get("name"));
        if (name.isEmpty()) throw new IllegalArgumentException("Enter the clinic name.");
        if (name.length() > 100) throw new IllegalArgumentException("Clinic name must be 100 characters or fewer.");
        Db.update("INSERT INTO clinic_settings(setting_id,clinic_name) VALUES(1,?) ON DUPLICATE KEY UPDATE clinic_name=?", name, name);
        Main.log(c, "CLINIC_NAME", "Clinic name changed to " + name);
        show(c);
    }
}
