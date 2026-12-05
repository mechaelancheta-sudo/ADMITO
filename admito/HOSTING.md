# Hosting Admito online

The app is one Java service (it serves the UI too) plus a MySQL database.
GitHub Pages cannot run it; use a host that runs Docker, for example Railway or Render.

## 1. Database
Create a MySQL database on your host (Railway: **New → Database → MySQL**).
Connect to it with MySQL Workbench (use the host/port/user/password the host shows,
for Railway the public TCP proxy values) and run `backend/database/schema-hosted.sql`
(it has no CREATE DATABASE / USE lines, so it runs inside the database you were given).

## 2. Backend service
Create a new service from this GitHub repo. The root `Dockerfile` is detected automatically.
Set these environment variables:

| Variable | Value |
|---|---|
| `DB_URL` | `jdbc:mysql://HOST:PORT/DATABASE?useSSL=false&allowPublicKeyRetrieval=true` |
| `DB_USER` | your MySQL user |
| `DB_PASS` | your MySQL password |

Railway tip: in the same project use references, e.g.
`DB_URL=jdbc:mysql://${{MySQL.MYSQLHOST}}:${{MySQL.MYSQLPORT}}/${{MySQL.MYSQLDATABASE}}?useSSL=false&allowPublicKeyRetrieval=true`
(replace `MySQL` with your database service's name), plus `DB_USER=${{MySQL.MYSQLUSER}}` and `DB_PASS=${{MySQL.MYSQLPASSWORD}}`.

If your database requires SSL (e.g. Aiven), use `sslMode=REQUIRED` instead of `useSSL=false`.
`PORT` is set by the host automatically.

## 3. Open it
Generate a public domain for the service and open `https://YOUR-DOMAIN/ui/`.
Sign in with `admin` / `admin123` and **change that password immediately**: the site is public now.

## Notes
- Headless mode is automatic in the container (`ADMITO_HEADLESS=true`); on your PC the desktop window still opens as before.
- Run locally with Docker: `docker build -t admito .` then `docker run -p 7070:7070 -e DB_URL=... -e DB_USER=... -e DB_PASS=... admito`.
