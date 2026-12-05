-- Same as schema.sql but without CREATE DATABASE / USE, for hosted MySQL that gives you one database already.
-- Admito database. Run once:  mysql -u root -p < database/schema.sql

CREATE TABLE IF NOT EXISTS accounts (
  account_id    INT AUTO_INCREMENT PRIMARY KEY,
  username      VARCHAR(50)  NOT NULL UNIQUE,
  password_hash VARCHAR(100) NOT NULL,
  role          ENUM('ADMIN','USER') NOT NULL DEFAULT 'USER',
  is_active     TINYINT(1) NOT NULL DEFAULT 1,
  must_change_password TINYINT(1) NOT NULL DEFAULT 0,
  created_at    TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS patients (
  patient_id INT AUTO_INCREMENT PRIMARY KEY,
  account_id INT NULL UNIQUE,
  first_name VARCHAR(60) NOT NULL,
  last_name  VARCHAR(60) NOT NULL,
  birth_date DATE NOT NULL,
  sex        VARCHAR(10) NOT NULL,
  contact_no VARCHAR(30),
  address    VARCHAR(255),
  FOREIGN KEY (account_id) REFERENCES accounts(account_id)
);

CREATE TABLE IF NOT EXISTS visits (
  visit_id         INT AUTO_INCREMENT PRIMARY KEY,
  patient_id       INT NOT NULL,
  reason_for_visit VARCHAR(150) NOT NULL,
  status           VARCHAR(30) NOT NULL DEFAULT 'WAITING',  -- WAITING, BEING_ATTENDED, READY_FOR_DISCHARGE, CHECKED_OUT
  check_in_time    TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  check_out_time   TIMESTAMP NULL,
  FOREIGN KEY (patient_id) REFERENCES patients(patient_id)
);

CREATE TABLE IF NOT EXISTS procedures (
  procedure_id   INT AUTO_INCREMENT PRIMARY KEY,
  procedure_name VARCHAR(100) NOT NULL,
  description    VARCHAR(255),
  price          DECIMAL(12,2) NOT NULL,
  is_active      TINYINT(1) NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS discounts (
  discount_id    INT AUTO_INCREMENT PRIMARY KEY,
  discount_name  VARCHAR(50) NOT NULL,
  discount_type  VARCHAR(12) NOT NULL,   -- PERCENTAGE or FIXED
  discount_value DECIMAL(12,2) NOT NULL,
  is_active      TINYINT(1) NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS bills (
  bill_id     INT AUTO_INCREMENT PRIMARY KEY,
  visit_id    INT NOT NULL UNIQUE,
  discount_id INT NULL,
  bill_status VARCHAR(20) NOT NULL DEFAULT 'UNPAID',   -- UNPAID or PAID
  FOREIGN KEY (visit_id) REFERENCES visits(visit_id),
  FOREIGN KEY (discount_id) REFERENCES discounts(discount_id)
);

CREATE TABLE IF NOT EXISTS visit_procedures (
  visit_procedure_id INT AUTO_INCREMENT PRIMARY KEY,
  visit_id     INT NOT NULL,
  procedure_id INT NOT NULL,
  added_by     INT NULL,
  quantity     INT NOT NULL DEFAULT 1,
  unit_price   DECIMAL(12,2) NOT NULL,
  FOREIGN KEY (visit_id) REFERENCES visits(visit_id),
  FOREIGN KEY (procedure_id) REFERENCES procedures(procedure_id),
  FOREIGN KEY (added_by) REFERENCES accounts(account_id)
);

CREATE TABLE IF NOT EXISTS payment_methods (
  method_id   INT AUTO_INCREMENT PRIMARY KEY,
  method_name VARCHAR(50) NOT NULL,
  method_type VARCHAR(30) NOT NULL
);

CREATE TABLE IF NOT EXISTS payments (
  payment_id     INT AUTO_INCREMENT PRIMARY KEY,
  bill_id        INT NOT NULL,
  method_id      INT NOT NULL,
  amount_paid    DECIMAL(12,2) NOT NULL,
  reference_no   VARCHAR(80),
  payment_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',  -- PENDING, CONFIRMED, FAILED
  payment_date   TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  confirmed_by   INT NULL,
  FOREIGN KEY (bill_id) REFERENCES bills(bill_id),
  FOREIGN KEY (method_id) REFERENCES payment_methods(method_id),
  FOREIGN KEY (confirmed_by) REFERENCES accounts(account_id)
);

CREATE TABLE IF NOT EXISTS refunds (
  refund_id     INT AUTO_INCREMENT PRIMARY KEY,
  payment_id    INT NOT NULL,
  refunded_by   INT NULL,
  refund_amount DECIMAL(12,2) NOT NULL,
  reason        VARCHAR(255),
  refund_date   TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  FOREIGN KEY (payment_id) REFERENCES payments(payment_id),
  FOREIGN KEY (refunded_by) REFERENCES accounts(account_id)
);

CREATE TABLE IF NOT EXISTS activity_logs (
  log_id      INT AUTO_INCREMENT PRIMARY KEY,
  account_id  INT NULL,
  action_type VARCHAR(40) NOT NULL,
  description VARCHAR(255),
  log_time    TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  FOREIGN KEY (account_id) REFERENCES accounts(account_id)
);

CREATE TABLE IF NOT EXISTS account_profiles (
  account_id   INT PRIMARY KEY,
  display_name VARCHAR(80),
  email        VARCHAR(120),
  phone        VARCHAR(30),
  bio          VARCHAR(300),
  avatar       MEDIUMTEXT,
  FOREIGN KEY (account_id) REFERENCES accounts(account_id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS clinic_settings (
  setting_id  TINYINT PRIMARY KEY,
  clinic_name VARCHAR(100) NOT NULL
);

-- Starting data (safe to edit later from the Admin pages)
INSERT INTO payment_methods(method_name, method_type)
  SELECT 'Cash', 'CASH' WHERE NOT EXISTS (SELECT 1 FROM payment_methods);
INSERT INTO procedures(procedure_name, description, price)
  SELECT * FROM (SELECT 'Consultation' a, 'General consultation' b, 300.00 c
                 UNION ALL SELECT 'Blood Test', 'Complete blood count', 450.00
                 UNION ALL SELECT 'X-Ray', 'Chest X-ray', 800.00
                 UNION ALL SELECT 'Dressing', 'Wound dressing', 150.00) t
  WHERE NOT EXISTS (SELECT 1 FROM procedures);
INSERT INTO discounts(discount_name, discount_type, discount_value)
  SELECT * FROM (SELECT 'Senior Citizen' a, 'PERCENTAGE' b, 20.00 c
                 UNION ALL SELECT 'PWD', 'PERCENTAGE', 20.00) t
  WHERE NOT EXISTS (SELECT 1 FROM discounts);

-- Receipts a patient has deleted from their own "My receipts" list (the visit and payment records are kept).
CREATE TABLE IF NOT EXISTS receipt_deleted (
  account_id INT NOT NULL,
  visit_id   INT NOT NULL,
  deleted_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (account_id, visit_id)
);
