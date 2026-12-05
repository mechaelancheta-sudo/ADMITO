# Admito — Integrated UI + Java/MySQL System

This package combines the uploaded Admito backend and database schema with the new role-based React interface.

## What is integrated

- Javalin serves the built React app at `http://localhost:7070/ui/`.
- The desktop controller's **Open** buttons now open the React interface.
- Login uses the real `accounts` table and BCrypt password verification.
- `ADMIN` accounts open the administrator UI; `USER` accounts open the patient UI.
- Sessions and logout are handled by Javalin.
- Admin dashboard visits, visit status changes, pending-payment count, and patient search use MySQL.
- Patient overview, history, check-in, and cash-payment API endpoints are included.
- The original HTML routes remain available as a fallback for existing workflows.

## Requirements

- Java 17 or newer
- Maven 3.9+
- MySQL 8+

Node.js is **not required just to run the included app**. The compiled React UI is already embedded in the backend resources.

## First-time database setup

From the extracted project folder:

```powershell
mysql -u root -p < backend\database\schema.sql
```

If PowerShell does not accept `<`, use:

```powershell
Get-Content .\backend\database\schema.sql | mysql -u root -p
```

## Run on Windows PowerShell

```powershell
$env:DB_URL="jdbc:mysql://localhost:3306/admito_db?useSSL=false&allowPublicKeyRetrieval=true"
$env:DB_USER="root"
$env:DB_PASS="YOUR_MYSQL_PASSWORD"
cd .\backend
mvn compile exec:java
```

Or set `DB_URL`, `DB_USER`, and `DB_PASS` permanently in Windows Environment Variables and double-click `RUN-ADMITO.bat`.

On first run, the backend creates the default administrator if one does not exist:

- Username: `admin`
- Password: `admin123`

Change that password before production use.

## Open the integrated interface

In the desktop controller, click **Open**, or visit:

```text
http://localhost:7070/ui/
```

Do not use `http://localhost:5173`; that address is only for frontend development.

## Frontend development

Only needed when editing the React interface:

```powershell
cd .\frontend
npm install
npm run dev
```

The development server proxies `/api` calls to Java on port 7070, so run the Java backend at the same time.

After editing the UI, run the root `BUILD-UI.ps1` script. It rebuilds React and copies the result into `backend/src/main/resources/public`.

## VS Code

Open `admito.code-workspace` to load the frontend and backend as one workspace.

## My profile

Admins and patients can open **My profile** (click your name or avatar) to add, change, or remove a picture, edit personal details, and change the password. Admins can also set the clinic name there. The `account_profiles` and `clinic_settings` tables are created automatically at startup.

## Phone / other devices can't connect

The window lists every network address of this PC with its adapter name. Try the first one on the phone (same Wi-Fi, mobile data off).
- Wrong address? Type this PC's IP (from `ipconfig`, the Wi-Fi adapter's IPv4 address) in the window and press **Use this address**, or set the `ADMITO_HOST` environment variable.
- Timing out? Press **Allow through firewall** (approve the Windows prompt), or run once as administrator:
  `netsh advfirewall firewall add rule name="Admito 7070" dir=in action=allow protocol=TCP localport=7070 profile=any`

## Receipts and live updates (patients)

- After the clinic checks a patient out, the patient's screen opens the receipt automatically with a **Download receipt (PDF)** button.
- **My receipts** (bottom-right button) keeps every past receipt reachable.
- The receipt is also a normal page: `/receipt/<visit number>` (patients see only their own; admins see any).
- Patient screens poll every 3 seconds, so a confirmed payment or check-out shows up without refreshing or restarting anything. This is done by `receipt.js` (in `frontend/public`, copied to `backend/src/main/resources/public`).

- The PDF is made in the browser (`receipt-pdf.js`, no internet needed) from `/api/receipts/<visit number>`. It uses the clinic name from My profile / clinic settings and the logo in `frontend/public/favicon.png`; replace that file to change the logo.

## Staff accounts (administrators)

The **Staff accounts** page (admin sidebar) manages who can sign in as an administrator:

- **Add staff** creates an administrator with a temporary password. They must choose their own password at first sign-in.
- **Reset password** generates a one-time temporary password, shown once on screen.
- **Deactivate / Reactivate** blocks or restores a login without deleting history. Deactivated users are signed out immediately.
- You cannot deactivate yourself, and at least one active administrator must always remain.

Patients still register themselves from the login screen and are not listed on this page.

Existing databases are upgraded automatically on start-up (`accounts.is_active` and `accounts.must_change_password` are added if missing), so `schema.sql` does not need to be run again.

## Visits: checked-out rows

On the Visits list, checked-out visits show **Print receipt** and **Open** (the old "Summary" pop-up was removed). In-progress visits keep **Manage** and **Open**. The visit detail page has Print receipt at the top for every checked-out visit, a read-only status line, no empty Action column, and a compact totals card.

## Sign-in portals

The sign-in screen has an **Administrator / Patient** switch (Patient by default). The server also checks that the chosen portal matches the account, after the password is verified, and says which one to choose if they differ. "Create patient account" is shown only on the Patient tab.

## Single-file HTML build

`backend/src/main/resources/public/admito.html` is the complete compiled UI (React app, CSS, receipt and PDF scripts) inlined into one file. Start the backend and open `http://localhost:7070/ui/admito.html`. It still needs the Java/MySQL backend for data, because every action calls the `/api` endpoints. Opening the file directly from disk (`file://`) will not work.

## Repository layout

```text
backend/    Java 17 + Javalin + MySQL (Maven), plus the built UI in src/main/resources/public
frontend/   React + Vite + Tailwind source (only needed to edit the UI)
```

`node_modules`, `dist` and `target` are git-ignored; rebuild them with `npm install` / `BUILD-UI.ps1` / `mvn compile`.

## Hosting online

See [HOSTING.md](HOSTING.md) for deploying with Docker and a hosted MySQL database.
