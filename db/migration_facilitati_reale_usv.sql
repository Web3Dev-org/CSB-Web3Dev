-- =====================================================================
-- Migrare: facilitățile și tarifele reale ale USV
--
-- 1. Facilitățile au activități (facility_activities): utilizatorul alege la
--    rezervare ce joacă (ex. Sala de sport: Tenis / Baschet, handbal, volei).
--    Activitățile aceleiași facilități împart calendarul.
-- 2. Tarife pe activitate × statut (activity_prices): student / cadru = angajat
--    USV / extern = persoană din afara USV, plus suplimentul opțional de
--    încălzire pe oră (NULL = fără încălzire).
-- 3. Echipamente extra pe activitate (equipment.facility_id / activity_id) și unitatea
--    de preț (price_unit: rezervare = o dată, bucata = pe bucată, ora = pe oră).
-- 4. bookings.with_heating / heating_amount / activity_id.
-- 5. facilities.season: „Teren de sport cu balon” doar iarna (1 nov – 31 mar),
--    „Teren de sport” (descoperit) doar vara (1 apr – 31 oct).
-- 6. Șterge datele demonstrative (facilitățile și echipamentele vechi, cu
--    rezervările / plățile / facturile / notificările lor). Conturile NU sunt atinse.
--    Rezervările făcute pe variantele intermediare ale acestui script
--    (ex. „Sala de sport – Tenis”) sunt mutate pe facilitatea și activitatea nouă.
--    Rezervările se fac doar pe oră (tariful „pe joc” a fost scos din aplicație).
-- 7. Reducerea procentuală pe statut devine 0 (prețul diferă direct pe statut).
-- 8. Bazinul de înot: 6 culoare rezervabile separat (facility_units, cu calendar
--    propriu fiecare), program cu mai multe intervale pe zi (facility_hours),
--    perioade de închidere (facility_closures), doar pentru studenți.
-- 9. Recreează view-urile v_occupied_slots, v_my_bookings și v_admin_requests.
--
-- Scriptul se poate rula de mai multe ori fără efecte duble.
-- Rulare (din folderul proiectului):
--   docker exec -i mysql_db_dev sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" "$MYSQL_DATABASE"' < db/migration_facilitati_reale_usv.sql
-- =====================================================================
SET NAMES utf8mb4;

-- ---------------------------------------------------------------------
-- 1. Structură
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS facility_activities (
    id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    facility_id  BIGINT UNSIGNED NOT NULL,
    name         VARCHAR(100)    NOT NULL,
    sort_order   INT             NOT NULL DEFAULT 0,
    start_hour   TINYINT UNSIGNED NULL,
    end_hour     TINYINT UNSIGNED NULL,
    persons_per_unit TINYINT UNSIGNED NULL,                 -- bilet pe persoană (ex. agrement): persoane pe culoar liber
    UNIQUE KEY ux_activity_name (facility_id, name),
    CONSTRAINT fk_fa_facility FOREIGN KEY (facility_id) REFERENCES facilities(id) ON DELETE CASCADE,
    CONSTRAINT chk_fa_hours   CHECK (start_hour IS NULL OR end_hour IS NULL
                                     OR (start_hour < end_hour AND end_hour <= 24))
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS activity_prices (
    activity_id       BIGINT UNSIGNED NOT NULL,
    status_code       VARCHAR(20)     NOT NULL,
    price_per_hour    DECIMAL(10,2)   NOT NULL,
    heating_per_hour  DECIMAL(10,2)   NULL,
    PRIMARY KEY (activity_id, status_code),
    CONSTRAINT fk_ap_activity FOREIGN KEY (activity_id) REFERENCES facility_activities(id) ON DELETE CASCADE,
    CONSTRAINT fk_ap_status   FOREIGN KEY (status_code) REFERENCES user_statuses(code),
    CONSTRAINT chk_ap_price   CHECK (price_per_hour >= 0),
    CONSTRAINT chk_ap_heating CHECK (heating_per_hour IS NULL OR heating_per_hour >= 0)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS facility_units (
    id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    facility_id  BIGINT UNSIGNED NOT NULL,
    name         VARCHAR(50)     NOT NULL,
    sort_order   INT             NOT NULL DEFAULT 0,
    UNIQUE KEY ux_unit_name (facility_id, name),
    CONSTRAINT fk_fu_facility FOREIGN KEY (facility_id) REFERENCES facilities(id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS facility_closures (
    id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    facility_id  BIGINT UNSIGNED NOT NULL,
    start_date   DATE NOT NULL,
    end_date     DATE NOT NULL,
    reason       VARCHAR(255) NULL,
    UNIQUE KEY ux_closure_start (facility_id, start_date),
    CONSTRAINT fk_fc_facility FOREIGN KEY (facility_id) REFERENCES facilities(id) ON DELETE CASCADE,
    CONSTRAINT chk_fc_range   CHECK (end_date >= start_date)
) ENGINE=InnoDB;

-- Tabel dintr-o variantă intermediară a acestui script (tarife pe facilitate), înlocuit de activity_prices.
DROP TABLE IF EXISTS facility_prices;

-- MySQL nu are ADD COLUMN IF NOT EXISTS: fiecare coloană se adaugă doar dacă lipsește.
SET @ddl := IF((SELECT COUNT(*) FROM information_schema.COLUMNS
                 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'equipment'
                   AND COLUMN_NAME = 'facility_id') = 0,
    'ALTER TABLE equipment ADD COLUMN facility_id BIGINT UNSIGNED NULL AFTER stock, ADD CONSTRAINT fk_eq_facility FOREIGN KEY (facility_id) REFERENCES facilities(id) ON DELETE CASCADE',
    'DO 0');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := IF((SELECT COUNT(*) FROM information_schema.COLUMNS
                 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'equipment'
                   AND COLUMN_NAME = 'activity_id') = 0,
    'ALTER TABLE equipment ADD COLUMN activity_id BIGINT UNSIGNED NULL AFTER facility_id, ADD CONSTRAINT fk_eq_activity FOREIGN KEY (activity_id) REFERENCES facility_activities(id) ON DELETE CASCADE',
    'DO 0');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := IF((SELECT COUNT(*) FROM information_schema.COLUMNS
                 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'equipment'
                   AND COLUMN_NAME = 'price_unit') = 0,
    'ALTER TABLE equipment ADD COLUMN price_unit ENUM(''rezervare'',''bucata'',''ora'') NOT NULL DEFAULT ''rezervare'' AFTER price',
    'DO 0');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- Același nume poate apărea la mai multe activități (ex. „Rachetă de tenis”):
-- vechiul index UNIQUE(name) devine UNIQUE(activity_id, name).
SET @old_idx := (SELECT s.INDEX_NAME FROM information_schema.STATISTICS s
                  WHERE s.TABLE_SCHEMA = DATABASE() AND s.TABLE_NAME = 'equipment'
                    AND s.NON_UNIQUE = 0 AND s.INDEX_NAME NOT IN ('PRIMARY', 'ux_equipment_activity_name')
                    AND s.COLUMN_NAME = 'name' AND s.SEQ_IN_INDEX = 1
                    AND (SELECT COUNT(*) FROM information_schema.STATISTICS x
                          WHERE x.TABLE_SCHEMA = s.TABLE_SCHEMA AND x.TABLE_NAME = s.TABLE_NAME
                            AND x.INDEX_NAME = s.INDEX_NAME) = 1
                  LIMIT 1);
SET @ddl := IF(@old_idx IS NULL, 'DO 0', CONCAT('ALTER TABLE equipment DROP INDEX `', @old_idx, '`'));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := IF((SELECT COUNT(*) FROM information_schema.STATISTICS
                 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'equipment'
                   AND INDEX_NAME = 'ux_equipment_activity_name') = 0,
    'ALTER TABLE equipment ADD UNIQUE KEY ux_equipment_activity_name (activity_id, name)',
    'DO 0');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := IF((SELECT COUNT(*) FROM information_schema.COLUMNS
                 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'bookings'
                   AND COLUMN_NAME = 'with_heating') = 0,
    'ALTER TABLE bookings ADD COLUMN with_heating BOOLEAN NOT NULL DEFAULT FALSE AFTER equipment_amount, ADD COLUMN heating_amount DECIMAL(10,2) NOT NULL DEFAULT 0 AFTER with_heating',
    'DO 0');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := IF((SELECT COUNT(*) FROM information_schema.COLUMNS
                 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'bookings'
                   AND COLUMN_NAME = 'activity_id') = 0,
    'ALTER TABLE bookings ADD COLUMN activity_id BIGINT UNSIGNED NULL AFTER heating_amount, ADD CONSTRAINT fk_b_activity FOREIGN KEY (activity_id) REFERENCES facility_activities(id)',
    'DO 0');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := IF((SELECT COUNT(*) FROM information_schema.COLUMNS
                 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'facilities'
                   AND COLUMN_NAME = 'season') = 0,
    'ALTER TABLE facilities ADD COLUMN season ENUM(''iarna'',''vara'') NULL AFTER game_multiplier',
    'DO 0');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- Coloană dintr-o variantă intermediară a acestui script (tariful „pe joc” a fost scos complet).
SET @ddl := IF((SELECT COUNT(*) FROM information_schema.COLUMNS
                 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'facilities'
                   AND COLUMN_NAME = 'allows_per_game') = 1,
    'ALTER TABLE facilities DROP COLUMN allows_per_game',
    'DO 0');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- Mai multe intervale de program pe zi (ex. bazinul: 06–08 și 20–21): cheia include open_hour.
SET @ddl := IF((SELECT COUNT(*) FROM information_schema.KEY_COLUMN_USAGE
                 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'facility_hours'
                   AND CONSTRAINT_NAME = 'PRIMARY') = 2,
    'ALTER TABLE facility_hours DROP PRIMARY KEY, ADD PRIMARY KEY (facility_id, weekday, open_hour)',
    'DO 0');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := IF((SELECT COUNT(*) FROM information_schema.COLUMNS
                 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'bookings'
                   AND COLUMN_NAME = 'unit_id') = 0,
    'ALTER TABLE bookings ADD COLUMN unit_id BIGINT UNSIGNED NULL AFTER activity_id, ADD CONSTRAINT fk_b_unit FOREIGN KEY (unit_id) REFERENCES facility_units(id)',
    'DO 0');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := IF((SELECT COUNT(*) FROM information_schema.COLUMNS
                 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'facility_activities'
                   AND COLUMN_NAME = 'persons_per_unit') = 0,
    'ALTER TABLE facility_activities ADD COLUMN persons_per_unit TINYINT UNSIGNED NULL AFTER end_hour',
    'DO 0');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- Biletele pe persoană (ex. înot de agrement) nu ocupă un culoar anume.
SET @ddl := IF((SELECT COUNT(*) FROM information_schema.COLUMNS
                 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'booking_slots'
                   AND COLUMN_NAME = 'is_ticket') = 0,
    'ALTER TABLE booking_slots ADD COLUMN is_ticket BOOLEAN NOT NULL DEFAULT FALSE AFTER facility_id',
    'DO 0');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- Sloturile ocupate sunt unice pe unitate (culoar): 6 rezervări pot exista în aceeași oră la bazin;
-- la bilete unit_key e NULL, deci nu intră în unicitate.
SET @ddl := IF((SELECT COUNT(*) FROM information_schema.COLUMNS
                 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'booking_slots'
                   AND COLUMN_NAME = 'unit_id') = 0,
    'ALTER TABLE booking_slots ADD COLUMN unit_id BIGINT UNSIGNED NULL AFTER facility_id, ADD COLUMN unit_key BIGINT UNSIGNED GENERATED ALWAYS AS (IF(is_ticket, NULL, IFNULL(unit_id, 0))) STORED, ADD CONSTRAINT fk_bs_unit FOREIGN KEY (unit_id) REFERENCES facility_units(id)',
    'DO 0');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- Variantă intermediară: unit_key fără is_ticket
SET @ddl := IF((SELECT COUNT(*) FROM information_schema.COLUMNS
                 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'booking_slots'
                   AND COLUMN_NAME = 'unit_key' AND GENERATION_EXPRESSION NOT LIKE '%is_ticket%') = 1,
    'ALTER TABLE booking_slots MODIFY COLUMN unit_key BIGINT UNSIGNED GENERATED ALWAYS AS (IF(is_ticket, NULL, IFNULL(unit_id, 0))) STORED',
    'DO 0');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := IF((SELECT COUNT(*) FROM information_schema.STATISTICS
                 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'booking_slots'
                   AND INDEX_NAME = 'ux_slot_no_double_booking') = 2,
    'ALTER TABLE booking_slots DROP INDEX ux_slot_no_double_booking, ADD UNIQUE KEY ux_slot_no_double_booking (facility_id, unit_key, active_slot)',
    'DO 0');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

START TRANSACTION;

-- ---------------------------------------------------------------------
-- 2. Statute: prețul diferă direct pe statut, deci fără reducere procentuală
-- ---------------------------------------------------------------------
UPDATE user_statuses SET label = 'Student',                discount_percent = 0 WHERE code = 'student';
UPDATE user_statuses SET label = 'Angajat USV',            discount_percent = 0 WHERE code = 'cadru';
UPDATE user_statuses SET label = 'Persoană din afara USV', discount_percent = 0 WHERE code = 'extern';

-- ---------------------------------------------------------------------
-- 3. Facilitățile reale (price_per_hour = cel mai mic tarif pentru extern, de referință)
-- ---------------------------------------------------------------------
INSERT INTO facilities (name, description, price_per_hour, season) VALUES
    ('Sala de sport',
     'Sala de sport a USV. La rezervare alegi: tenis sau baschet, handbal, volei.', 60, NULL),
    ('Teren de sport',
     'Teren de sport descoperit, disponibil vara. La rezervare alegi: sport general sau tenis (seara, 18–22).', 30, 'vara'),
    ('Teren de sport cu balon',
     'Teren acoperit cu balon, disponibil iarna. La rezervare alegi: fotbal sau tenis; încălzirea se poate adăuga contra cost.', 35, 'iarna'),
    ('Pistă de atletism',
     'Pista de atletism a USV. Gratuită pentru studenți și angajați.', 20, NULL),
    ('Tenis de masă',
     'Masă de tenis. Paletele și mingea se pot închiria separat.', 4, NULL),
    ('Bazin de înot',
     'Bazin de înot cu 6 culoare de 25 m. Înot de agrement pentru oricine (bilet pe persoană, pe oră) sau închirierea unui culoar întreg (doar studenții USV). Închis în sesiunile de examene și în vacanțele studențești.', 50, NULL)
ON DUPLICATE KEY UPDATE description = VALUES(description), price_per_hour = VALUES(price_per_hour),
                        season = VALUES(season);

-- Variantă intermediară: activitatea bazinului se numea „Înot”.
UPDATE facility_activities a
  JOIN facilities f ON f.id = a.facility_id AND f.name = 'Bazin de înot'
   SET a.name = 'Închiriere culoar'
 WHERE a.name = 'Înot'
   AND NOT EXISTS (SELECT 1 FROM (SELECT facility_id, name FROM facility_activities) x
                    WHERE x.facility_id = a.facility_id AND x.name = 'Închiriere culoar');

-- Activitățile (start_hour / end_hour NULL = programul facilității;
-- persons_per_unit = bilet pe persoană, câte persoane pe culoar liber)
INSERT INTO facility_activities (facility_id, name, sort_order, start_hour, end_hour, persons_per_unit)
SELECT f.id, a.name, a.sort_order, a.start_hour, a.end_hour, a.persons_per_unit
  FROM facilities f
  JOIN (
        SELECT 'Sala de sport' AS facility, 'Tenis' AS name, 1 AS sort_order, NULL AS start_hour, NULL AS end_hour,
               NULL AS persons_per_unit
  UNION ALL SELECT 'Sala de sport', 'Baschet, handbal, volei', 2, NULL, NULL, NULL
  UNION ALL SELECT 'Teren de sport', 'Sport general', 1, NULL, NULL, NULL
  UNION ALL SELECT 'Teren de sport', 'Tenis', 2, 18, 22, NULL
  UNION ALL SELECT 'Teren de sport cu balon', 'Fotbal', 1, NULL, NULL, NULL
  UNION ALL SELECT 'Teren de sport cu balon', 'Tenis', 2, NULL, NULL, NULL
  UNION ALL SELECT 'Pistă de atletism', 'Atletism', 1, NULL, NULL, NULL
  UNION ALL SELECT 'Tenis de masă', 'Tenis de masă', 1, NULL, NULL, NULL
  UNION ALL SELECT 'Bazin de înot', 'Înot de agrement', 1, NULL, NULL, 6
  UNION ALL SELECT 'Bazin de înot', 'Închiriere culoar', 2, NULL, NULL, NULL
  ) AS a ON a.facility = f.name
ON DUPLICATE KEY UPDATE sort_order = VALUES(sort_order), start_hour = VALUES(start_hour),
                        end_hour = VALUES(end_hour), persons_per_unit = VALUES(persons_per_unit);

-- Tarife pe statut și suplimentul de încălzire pe oră (NULL = fără încălzire).
-- Încălzirea = diferența dintre tariful „cu încălzire” și „fără încălzire” de pe usv.ro:
--   fotbal 80/100/140 vs 60/80/120  -> +20 / +20 / +20
--   tenis  20/25/40   vs 15/25/35   -> +5  / +0  / +5
INSERT INTO activity_prices (activity_id, status_code, price_per_hour, heating_per_hour)
SELECT a.id, p.status_code, p.price, p.heating
  FROM facility_activities a
  JOIN facilities f ON f.id = a.facility_id
  JOIN (
        SELECT 'Sala de sport' AS facility, 'Tenis' AS activity, 'student' AS status_code, 30 AS price, NULL AS heating
  UNION ALL SELECT 'Sala de sport', 'Tenis', 'cadru', 40, NULL
  UNION ALL SELECT 'Sala de sport', 'Tenis', 'extern', 60, NULL
  UNION ALL SELECT 'Sala de sport', 'Baschet, handbal, volei', 'student', 60, NULL
  UNION ALL SELECT 'Sala de sport', 'Baschet, handbal, volei', 'cadru', 80, NULL
  UNION ALL SELECT 'Sala de sport', 'Baschet, handbal, volei', 'extern', 100, NULL
  UNION ALL SELECT 'Teren de sport', 'Sport general', 'student', 50, NULL
  UNION ALL SELECT 'Teren de sport', 'Sport general', 'cadru', 70, NULL
  UNION ALL SELECT 'Teren de sport', 'Sport general', 'extern', 100, NULL
  UNION ALL SELECT 'Teren de sport', 'Tenis', 'student', 15, NULL
  UNION ALL SELECT 'Teren de sport', 'Tenis', 'cadru', 20, NULL
  UNION ALL SELECT 'Teren de sport', 'Tenis', 'extern', 30, NULL
  UNION ALL SELECT 'Teren de sport cu balon', 'Fotbal', 'student', 60, 20
  UNION ALL SELECT 'Teren de sport cu balon', 'Fotbal', 'cadru', 80, 20
  UNION ALL SELECT 'Teren de sport cu balon', 'Fotbal', 'extern', 120, 20
  UNION ALL SELECT 'Teren de sport cu balon', 'Tenis', 'student', 15, 5
  UNION ALL SELECT 'Teren de sport cu balon', 'Tenis', 'cadru', 25, 0
  UNION ALL SELECT 'Teren de sport cu balon', 'Tenis', 'extern', 35, 5
  UNION ALL SELECT 'Pistă de atletism', 'Atletism', 'student', 0, NULL
  UNION ALL SELECT 'Pistă de atletism', 'Atletism', 'cadru', 0, NULL
  UNION ALL SELECT 'Pistă de atletism', 'Atletism', 'extern', 20, NULL
  UNION ALL SELECT 'Tenis de masă', 'Tenis de masă', 'student', 4, NULL
  UNION ALL SELECT 'Tenis de masă', 'Tenis de masă', 'cadru', 4, NULL
  UNION ALL SELECT 'Tenis de masă', 'Tenis de masă', 'extern', 4, NULL
  -- Bazinul: agrementul pentru oricine (studenți, elevi și personal USV 30, public 50);
  -- închirierea culoarului doar studenții (fără tarif pentru angajați / externi = nu pot rezerva)
  UNION ALL SELECT 'Bazin de înot', 'Înot de agrement', 'student', 30, NULL
  UNION ALL SELECT 'Bazin de înot', 'Înot de agrement', 'cadru', 30, NULL
  UNION ALL SELECT 'Bazin de înot', 'Înot de agrement', 'extern', 50, NULL
  UNION ALL SELECT 'Bazin de înot', 'Închiriere culoar', 'student', 100, NULL
  ) AS p ON p.facility = f.name AND p.activity = a.name
ON DUPLICATE KEY UPDATE price_per_hour = VALUES(price_per_hour), heating_per_hour = VALUES(heating_per_hour);

-- Program: zilnic 08–21; Teren de sport 08–22 (tenisul doar 18–22, vezi activitatea).
-- Programul real nu era în lista de tarife: de ajustat dacă diferă.
INSERT INTO facility_hours (facility_id, weekday, open_hour, close_hour)
SELECT f.id, d.n, 8, IF(f.name = 'Teren de sport', 22, 21)
  FROM facilities f
  CROSS JOIN (SELECT 1 AS n UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4
              UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7) AS d
 WHERE f.name IN ('Sala de sport', 'Teren de sport', 'Teren de sport cu balon',
                  'Pistă de atletism', 'Tenis de masă')
   AND NOT EXISTS (SELECT 1 FROM facility_hours h WHERE h.facility_id = f.id);

-- Bazinul: luni–vineri 06–08 și 20–21, sâmbătă 07–09 și 17–19, duminică 16–18.
INSERT INTO facility_hours (facility_id, weekday, open_hour, close_hour)
SELECT f.id, h.weekday, h.open_hour, h.close_hour
  FROM facilities f
  JOIN (
        SELECT 1 AS weekday, 6 AS open_hour, 8 AS close_hour
  UNION ALL SELECT 1, 20, 21 UNION ALL SELECT 2, 6, 8 UNION ALL SELECT 2, 20, 21
  UNION ALL SELECT 3, 6, 8   UNION ALL SELECT 3, 20, 21 UNION ALL SELECT 4, 6, 8
  UNION ALL SELECT 4, 20, 21 UNION ALL SELECT 5, 6, 8   UNION ALL SELECT 5, 20, 21
  UNION ALL SELECT 6, 7, 9   UNION ALL SELECT 6, 17, 19 UNION ALL SELECT 7, 16, 18
  ) AS h
 WHERE f.name = 'Bazin de înot'
   AND NOT EXISTS (SELECT 1 FROM facility_hours x WHERE x.facility_id = f.id);

-- Bazinul: 6 culoare, fiecare cu calendarul lui
INSERT INTO facility_units (facility_id, name, sort_order)
SELECT f.id, CONCAT('Culoar ', n.n), n.n
  FROM facilities f
  CROSS JOIN (SELECT 1 AS n UNION ALL SELECT 2 UNION ALL SELECT 3
              UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6) AS n
 WHERE f.name = 'Bazin de înot'
ON DUPLICATE KEY UPDATE sort_order = VALUES(sort_order);

-- Bazinul e închis în sesiunile de examene și în vacanțele studențești.
-- Date aproximative pentru anul universitar 2026–2027: de corectat după structura oficială a anului.
INSERT INTO facility_closures (facility_id, start_date, end_date, reason)
SELECT f.id, c.start_date, c.end_date, c.reason
  FROM facilities f
  JOIN (
        SELECT DATE '2026-12-21' AS start_date, DATE '2027-01-04' AS end_date, 'Vacanța de iarnă' AS reason
  UNION ALL SELECT DATE '2027-01-18', DATE '2027-02-21', 'Sesiunea de iarnă și vacanța intersemestrială'
  UNION ALL SELECT DATE '2027-04-30', DATE '2027-05-09', 'Vacanța de Paște'
  UNION ALL SELECT DATE '2027-06-07', DATE '2027-09-30', 'Sesiunea de vară și vacanța de vară'
  ) AS c
 WHERE f.name = 'Bazin de înot'
ON DUPLICATE KEY UPDATE end_date = VALUES(end_date), reason = VALUES(reason);

-- ---------------------------------------------------------------------
-- 4. Rezervările de pe variantele intermediare (facilitate separată pe activitate)
--    trec pe facilitatea nouă, cu activitatea corespunzătoare.
-- ---------------------------------------------------------------------
CREATE TEMPORARY TABLE tmp_facility_map (
    old_name VARCHAR(100) PRIMARY KEY, new_name VARCHAR(100), activity VARCHAR(100));
INSERT INTO tmp_facility_map VALUES
    ('Sala de sport – Tenis',                   'Sala de sport',           'Tenis'),
    ('Sala de sport – Baschet, handbal, volei', 'Sala de sport',           'Baschet, handbal, volei'),
    ('Teren cu balon – Fotbal',                 'Teren de sport cu balon', 'Fotbal'),
    ('Teren cu balon – Tenis',                  'Teren de sport cu balon', 'Tenis'),
    ('Teren cu balon – Fotbal, cu încălzire',   'Teren de sport cu balon', 'Fotbal'),
    ('Teren cu balon – Fotbal, fără încălzire', 'Teren de sport cu balon', 'Fotbal'),
    ('Teren cu balon – Tenis, cu încălzire',    'Teren de sport cu balon', 'Tenis'),
    ('Teren cu balon – Tenis, fără încălzire',  'Teren de sport cu balon', 'Tenis'),
    ('Tenis vara, seara (fără balon)',          'Teren de sport',          'Tenis'),
    ('Teren de sport descoperit',               'Teren de sport',          'Sport general');

UPDATE bookings b
  JOIN facilities old_f       ON old_f.id = b.facility_id
  JOIN tmp_facility_map m     ON m.old_name = old_f.name
  JOIN facilities new_f       ON new_f.name = m.new_name
  JOIN facility_activities a  ON a.facility_id = new_f.id AND a.name = m.activity
   SET b.facility_id = new_f.id, b.activity_id = a.id;

UPDATE booking_slots s
  JOIN bookings b ON b.id = s.booking_id
   SET s.facility_id = b.facility_id
 WHERE s.facility_id <> b.facility_id;

-- Rezervările de pe facilitățile cu o singură activitate primesc acea activitate.
UPDATE bookings b
  JOIN (SELECT facility_id, MIN(id) AS activity_id FROM facility_activities
         GROUP BY facility_id HAVING COUNT(*) = 1) one ON one.facility_id = b.facility_id
   SET b.activity_id = one.activity_id
 WHERE b.activity_id IS NULL;

-- ---------------------------------------------------------------------
-- 5. Ștergerea datelor demonstrative și a variantelor intermediare
-- ---------------------------------------------------------------------
CREATE TEMPORARY TABLE tmp_old_facilities (id BIGINT UNSIGNED PRIMARY KEY);
INSERT INTO tmp_old_facilities (id)
SELECT f.id FROM facilities f
 WHERE f.name IN ('Sala Polivalentă', 'Teren de tenis', 'Sala de fitness', 'Bază sportivă')
    OR EXISTS (SELECT 1 FROM tmp_facility_map m WHERE m.old_name = f.name);

CREATE TEMPORARY TABLE tmp_old_bookings (id BIGINT UNSIGNED PRIMARY KEY);
INSERT INTO tmp_old_bookings (id)
SELECT b.id FROM bookings b JOIN tmp_old_facilities f ON f.id = b.facility_id;

DELETE i FROM invoices i      JOIN tmp_old_bookings t ON t.id = i.booking_id;
DELETE p FROM payments p      JOIN tmp_old_bookings t ON t.id = p.booking_id;
DELETE n FROM notifications n JOIN tmp_old_bookings t ON t.id = n.booking_id;
-- booking_slots, booking_equipment și booking_drafts se șterg în cascadă
DELETE b FROM bookings b      JOIN tmp_old_bookings t ON t.id = b.id;
-- facility_hours, facility_blocks, facility_activities și booking_drafts se șterg în cascadă
DELETE f FROM facilities f    JOIN tmp_old_facilities t ON t.id = f.id;
DELETE FROM equipment WHERE name IN ('Mingi', 'Veste', 'Plasă volei');

DROP TEMPORARY TABLE tmp_old_bookings;
DROP TEMPORARY TABLE tmp_old_facilities;
DROP TEMPORARY TABLE tmp_facility_map;

-- ---------------------------------------------------------------------
-- 6. Echipament extra, pe activitate (price_unit: rezervare / bucata / ora)
-- ---------------------------------------------------------------------
-- Paletele de tenis de masă (din varianta anterioară) se leagă de activitatea lor.
UPDATE equipment e
  JOIN facility_activities a ON a.facility_id = e.facility_id AND a.name = 'Tenis de masă'
   SET e.activity_id = a.id
 WHERE e.activity_id IS NULL AND e.name IN ('Două palete', 'Patru palete și minge');

INSERT INTO equipment (name, price, price_unit, stock, facility_id, activity_id)
SELECT e.name, e.price, e.unit, NULL, f.id, a.id
  FROM facilities f
  JOIN facility_activities a ON a.facility_id = f.id
  JOIN (
        SELECT 'Pistă de atletism' AS facility, 'Atletism' AS activity, 'Cronometru' AS name, 3 AS price, 'rezervare' AS unit, 1 AS sort_order
  UNION ALL SELECT 'Pistă de atletism', 'Atletism', 'Set de conuri sau jaloane', 3, 'rezervare', 2
  UNION ALL SELECT 'Pistă de atletism', 'Atletism', 'Bloc de start', 3, 'rezervare', 3
  UNION ALL SELECT 'Pistă de atletism', 'Atletism', 'Vestiar cu dulap', 2, 'rezervare', 4
  UNION ALL SELECT 'Tenis de masă', 'Tenis de masă', 'Două palete', 2, 'rezervare', 1
  UNION ALL SELECT 'Tenis de masă', 'Tenis de masă', 'Patru palete și minge', 6, 'rezervare', 2
  UNION ALL SELECT 'Tenis de masă', 'Tenis de masă', 'Minge suplimentară', 1, 'bucata', 3
  UNION ALL SELECT 'Sala de sport', 'Tenis', 'Rachetă de tenis', 5, 'bucata', 1
  UNION ALL SELECT 'Sala de sport', 'Tenis', 'Set de 3 mingi de tenis', 5, 'rezervare', 2
  UNION ALL SELECT 'Sala de sport', 'Baschet, handbal, volei', 'Minge de baschet', 5, 'bucata', 1
  UNION ALL SELECT 'Sala de sport', 'Baschet, handbal, volei', 'Minge de handbal', 5, 'bucata', 2
  UNION ALL SELECT 'Sala de sport', 'Baschet, handbal, volei', 'Minge de volei', 5, 'bucata', 3
  UNION ALL SELECT 'Sala de sport', 'Baschet, handbal, volei', 'Set de veste de echipă (10 buc, două culori)', 10, 'rezervare', 4
  UNION ALL SELECT 'Sala de sport', 'Baschet, handbal, volei', 'Tabelă de scor electronică', 10, 'ora', 5
  UNION ALL SELECT 'Sala de sport', 'Baschet, handbal, volei', 'Arbitru', 50, 'ora', 6
  UNION ALL SELECT 'Teren de sport', 'Sport general', 'Minge de fotbal', 5, 'bucata', 1
  UNION ALL SELECT 'Teren de sport', 'Sport general', 'Set de veste de echipă', 10, 'rezervare', 2
  UNION ALL SELECT 'Teren de sport', 'Sport general', 'Porți mici sau conuri de antrenament', 5, 'rezervare', 3
  UNION ALL SELECT 'Teren de sport', 'Tenis', 'Rachetă de tenis', 5, 'bucata', 1
  UNION ALL SELECT 'Teren de sport', 'Tenis', 'Set de 3 mingi de tenis', 5, 'rezervare', 2
  UNION ALL SELECT 'Teren de sport cu balon', 'Fotbal', 'Minge de fotbal', 5, 'bucata', 1
  UNION ALL SELECT 'Teren de sport cu balon', 'Fotbal', 'Set de veste de echipă', 10, 'rezervare', 2
  UNION ALL SELECT 'Teren de sport cu balon', 'Fotbal', 'Arbitru', 50, 'ora', 3
  UNION ALL SELECT 'Teren de sport cu balon', 'Tenis', 'Rachetă de tenis', 5, 'bucata', 1
  UNION ALL SELECT 'Teren de sport cu balon', 'Tenis', 'Set de 3 mingi de tenis', 5, 'rezervare', 2
  UNION ALL SELECT 'Bazin de înot', 'Închiriere culoar', 'Instructor', 50, 'ora', 1
  UNION ALL SELECT 'Bazin de înot', 'Închiriere culoar', 'Cască de înot', 5, 'bucata', 2
  UNION ALL SELECT 'Bazin de înot', 'Închiriere culoar', 'Ochelari de înot', 5, 'bucata', 3
  UNION ALL SELECT 'Bazin de înot', 'Închiriere culoar', 'Prosop', 5, 'bucata', 4
  UNION ALL SELECT 'Bazin de înot', 'Închiriere culoar', 'Placă de înot (kickboard)', 3, 'bucata', 5
  UNION ALL SELECT 'Bazin de înot', 'Închiriere culoar', 'Pull buoy', 3, 'bucata', 6
  UNION ALL SELECT 'Bazin de înot', 'Închiriere culoar', 'Dulap cu cheie', 2, 'bucata', 7
  UNION ALL SELECT 'Bazin de înot', 'Înot de agrement', 'Instructor', 50, 'ora', 1
  UNION ALL SELECT 'Bazin de înot', 'Înot de agrement', 'Cască de înot', 5, 'bucata', 2
  UNION ALL SELECT 'Bazin de înot', 'Înot de agrement', 'Ochelari de înot', 5, 'bucata', 3
  UNION ALL SELECT 'Bazin de înot', 'Înot de agrement', 'Prosop', 5, 'bucata', 4
  UNION ALL SELECT 'Bazin de înot', 'Înot de agrement', 'Placă de înot (kickboard)', 3, 'bucata', 5
  UNION ALL SELECT 'Bazin de înot', 'Înot de agrement', 'Pull buoy', 3, 'bucata', 6
  UNION ALL SELECT 'Bazin de înot', 'Înot de agrement', 'Dulap cu cheie', 2, 'bucata', 7
  ) AS e ON e.facility = f.name AND e.activity = a.name
 ORDER BY f.id, a.sort_order, e.sort_order
ON DUPLICATE KEY UPDATE price = VALUES(price), price_unit = VALUES(price_unit),
                        facility_id = VALUES(facility_id);

COMMIT;

-- ---------------------------------------------------------------------
-- 7. View-uri (v_occupied_slots include unitatea, ex. culoarul)
--    v_my_bookings folosește b.*: MySQL fixează coloanele la crearea view-ului,
--    deci îl recreăm ca să includă coloanele noi. facility_name include activitatea
--    când facilitatea are mai multe (ex. „Sala de sport – Tenis”).
-- ---------------------------------------------------------------------
CREATE OR REPLACE VIEW v_occupied_slots AS
WITH RECURSIVE blk AS (
    SELECT facility_id,
           TIMESTAMP(DATE_FORMAT(starts_at, '%Y-%m-%d %H:00:00')) AS h,
           ends_at
      FROM facility_blocks
    UNION ALL
    SELECT facility_id, h + INTERVAL 1 HOUR, ends_at
      FROM blk
     WHERE h + INTERVAL 1 HOUR < ends_at
)
-- unit_id NULL la blocări = se aplică tuturor unităților facilității
-- biletele pe persoană (is_ticket) nu ocupă un culoar anume: capacitatea lor se calculează separat
SELECT facility_id, unit_id, slot_start AS slot_start, 'rezervare' AS source
  FROM booking_slots WHERE is_active AND NOT is_ticket
UNION ALL
SELECT facility_id, NULL, h, 'blocat' FROM blk;

CREATE OR REPLACE VIEW v_my_bookings AS
SELECT b.*,
       CONCAT(CASE WHEN (SELECT COUNT(*) FROM facility_activities x WHERE x.facility_id = f.id) > 1
                        AND a.name IS NOT NULL
                   THEN CONCAT(f.name, ' – ', a.name) ELSE f.name END,
              IFNULL(CONCAT(' – ', fu.name), '')) AS facility_name,
       (b.status IN ('in_asteptare','aprobata')) AS is_active_booking,
       (b.status IN ('in_asteptare','aprobata')
        AND TIMESTAMPDIFF(HOUR, NOW(), b.start_at) >=
            (SELECT CAST(setting_value AS UNSIGNED)
               FROM app_settings WHERE setting_key = 'cancellation_hours')) AS can_cancel
  FROM bookings b
  JOIN facilities f ON f.id = b.facility_id
  LEFT JOIN facility_activities a ON a.id = b.activity_id
  LEFT JOIN facility_units fu ON fu.id = b.unit_id;

-- Panou admin: rezervările gratuite (ex. pista pentru studenți) apar ca plătite
CREATE OR REPLACE VIEW v_admin_requests AS
SELECT b.id AS booking_id, u.full_name AS client,
       CONCAT(CASE WHEN (SELECT COUNT(*) FROM facility_activities x WHERE x.facility_id = f.id) > 1
                        AND a.name IS NOT NULL
                   THEN CONCAT(f.name, ' – ', a.name) ELSE f.name END,
              IFNULL(CONCAT(' – ', fu.name), '')) AS facility,
       b.start_at, b.hours_count, b.total_amount, b.status,
       -- rezervările gratuite (total 0) nu au nimic de plătit
       CASE WHEN b.total_amount = 0
              OR EXISTS (SELECT 1 FROM payments p
                          WHERE p.booking_id = b.id AND p.status = 'reusita')
            THEN 'Plătit' ELSE 'Neplătit' END AS payment_state
  FROM bookings b
  JOIN users u      ON u.id = b.user_id
  JOIN facilities f ON f.id = b.facility_id
  LEFT JOIN facility_activities a ON a.id = b.activity_id
  LEFT JOIN facility_units fu ON fu.id = b.unit_id;
