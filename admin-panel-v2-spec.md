# Spec: Admin Panel v2 (feature-complete) — Rezervări Sport USV

> Document de implementare pentru `vibe cli`. Conține doar idei, moduri de implementare,
> fișiere vizate și criterii de acceptanță. **Fără cod.** Tot se livrează pe un branch nou,
> câte un commit per ticket Jira, fiecare commit trebuie să treacă CI (vezi §8).
>
> **Ticketizare Jira (proiect KAN):** epicul **[KAN-87](https://echipa2.atlassian.net/browse/KAN-87) — „Admin Panel v2 — feature-complete înainte de release (adm-v2)”** are ca task-uri copii exact cele 12 pași de mai jos (KAN-88 … KAN-99). Fiecare commit de pe branch poartă cheia și titlul ticketului aferent.

---

## 0. Context (ce există deja, după scanarea repo-ului)

Monorepo `Web3Dev-org/CSB-Web3Dev`:

- **Backend** `backend/`: Java 21 + Spring Boot 4.1.2 (Maven, `pom.xml`), **design-first OpenAPI**: `docs/openapi.yaml` (v1.4.0) este sursa de truth; `openapi-generator-maven-plugin` generează la build interfețele `ro.usv.sport.api.*Api` și DTO-urile `ro.usv.sport.dto.*`; controllerele din `backend/src/main/java/com/usv/app/controller/` implementează acele interfețe. Acces la date exclusiv prin `JdbcTemplate` (SQL direct), plus JPA doar pentru entitatea `User` și `AdminSeeder`. MySQL 8.4 (`db/schema.sql`), JWT stateless (jjwt, HS256), Argon2 pentru parole, Spring Security stateless.
- **Securitate curentă** (`config/SecurityConfig.java` + `security/JwtAuthenticationFilter.java`): `/admin/**` cere `hasRole("ADMIN")`; rolul NU se ia din JWT, ci se re-citește din DB la fiecare request (`SELECT role, is_active FROM users WHERE email = ?`), deci dezactivarea unui cont sau schimbarea rolului are efect imediat. Răspunsuri de eroare RFC 7807 (`application/problem+json`). Public (fără login): `POST /auth/*`, `GET /app/settings|statuses|equipment|terms/current`, `GET /facilities*`. Tot restul cere autentificare.
- **Frontend** `frontend/`: React 19 + Vite 8 + react-router 8 + Tailwind 4; client generat cu `openapi-fetch`, tipurile regenerate din OpenAPI cu `npm run generate:api` (rulează automat la `predev`/`prebuild`) în `src/api/schema.d.ts`. Token JWT în `localStorage` (`api/token.ts`), `AuthContext` expune `isAdmin = user.role === "admin"`, iar `App.tsx` are `AdminRoute` care redirectează non-admin la `/facilitati` (protecție doar UI; backend-ul e autoritar).
- **AdminPage azi** (pe `main`, pagină `frontend/src/pages/AdminDashboard.tsx` + `controller/AdminController.java`): listă cereri rezervări (`GET /admin/bookings`, approve/reject cu notificări), KPI total/plătit/neplătit, card read-only cu echipamente + setări + reduceri. `POST/GET /admin/facility-blocks` sunt **stub-uri care aruncă `UnsupportedOperationException` (HTTP 500)**. Lipsesc complet: CRUD utilizatori/studenti, verificare statut, management admini, calendar, statistici, setări, audit.
- **Notificări azi**: `GET /notifications?unreadOnly=`, `PATCH /notifications/{id}/read` (verificare ownership prezentă), scheduler de remindere (`config/ReminderScheduler.java`). **Nu există ștergere** din istoric. În frontend, clopoțelul din `components/Navbar.tsx` are doar "marchează citită".
- **DB** (`db/schema.sql`): `users` (role enum user/admin, `status_code` → `user_statuses` cu reduceri student 50% / cadru 25% / extern 0%, `status_verified` bool, `is_active`), `bookings`, `booking_slots` (UNIQUE pe slot activ), `facility_blocks`, `facilities`+`facility_hours`, `equipment`, `terms_versions`, `app_settings`, `payments`, `invoices`, `notifications`, `audit_log` (există, **nefolosit încă**), view-uri `v_occupied_slots`, `v_my_bookings`, `v_admin_requests`, trigger `trg_release_slots`.
- **Jira**: KAN-20 (Panou admin) Done; KAN-21 + KAN-72/73/74 (CRUD facilități admin) Idea; KAN-58/61 (schimbare statut) Idea — atenție, statutul/verificarea trebuie să rămână **doar în seama adminului**. Lucrările noi sunt ticketizate sub epicul **[KAN-87](https://echipa2.atlassian.net/browse/KAN-87)** (task-uri KAN-88 … KAN-99, vezi §1).
- **Branch-uri**: `feature/admin-page` e în urmă față de `main` (nu are `NotificationController`, drafturi). **Branch-ul nou se pleacă din `main`.**

---

## 1. Branch și strategie de commit-uri (ticketizată pe Jira — proiect KAN)

- Branch nou: **`feature/admin-panel-v2`** pornit din `main`.
- Convenție commit: Conventional Commits, fiecare mesaj de commit începe cu cheia și titlul ticketului Jira aferent, ex. `KAN-88 [Securitate] Reduceri doar pentru statut verificat (fix bug discount neverificat)`. Fiecare commit trebuie să compileze și să treacă CI singur.
- Epicul **[KAN-87](https://echipa2.atlassian.net/browse/KAN-87) — „Admin Panel v2 — feature-complete înainte de release (adm-v2)”** conține cele 12 task-uri de mai jos (KAN-88 … KAN-99), în această ordine (fiecare = un commit; ideal un PR mare cu toate commit-urile, sau PR-uri separate în aceeași ordine):

| # | Ticket | Titlul ticketului în Jira | Commit | Secțiune |
|---|--------|------------------------------|--------|----------|
| 1 | [KAN-88](https://echipa2.atlassian.net/browse/KAN-88) | [Securitate] Reduceri doar pentru statut verificat (fix bug discount neverificat) | `fix(security): KAN-88 reduceri doar pentru statut verificat` | §2.1 + test de regresie |
| 2 | [KAN-89](https://echipa2.atlassian.net/browse/KAN-89) | [Securitate] Seeder admin fără parolă default în prod, fail-fast secret JWT, invalidare token la schimbare parolă | `fix(security): KAN-89 seeder/JWT fail-fast + invalidare token` | §2.2–§2.4 |
| 3 | [KAN-90](https://echipa2.atlassian.net/browse/KAN-90) | [Notificări] Ștergere din istoric (individual + toate citite) și marcare toate ca citite | `feat(notifications): KAN-90 ștergere din istoric + read-all` | §3 (bonus-ul cerut) |
| 4 | [KAN-91](https://echipa2.atlassian.net/browse/KAN-91) | [Admin] Blocări facilități — CRUD complet + audit (repară stub-urile HTTP 500) | `feat(admin): KAN-91 blocări facilități CRUD + audit` | §4.1 — repară și stub-urile 500 |
| 5 | [KAN-92](https://echipa2.atlassian.net/browse/KAN-92) | [Admin] CRUD facilități + program săptămânal (KAN-21 / KAN-72..74) | `feat(admin): KAN-92 CRUD facilități + program` | §4.2 (leagă KAN-21/72/73/74) |
| 6 | [KAN-93](https://echipa2.atlassian.net/browse/KAN-93) | [Admin] Listă utilizatori — căutare, filtre, paginare, pagină detaliu | `feat(admin): KAN-93 listă utilizatori cu căutare/filtre` | §5.1 |
| 7 | [KAN-94](https://echipa2.atlassian.net/browse/KAN-94) | [Admin] Acțiuni pe conturi: creare student, verificare statut, editare, reset parolă, activare/dezactivare | `feat(admin): KAN-94 acțiuni pe conturi (verificare student, reset parolă)` | §5.2–§5.3 (core-ul cerut) |
| 8 | [KAN-95](https://echipa2.atlassian.net/browse/KAN-95) | [Admin] Management admini — promote/demote cu protecție „ultimul admin” | `feat(admin): KAN-95 management admini` | §6 |
| 9 | [KAN-96](https://echipa2.atlassian.net/browse/KAN-96) | [Admin] Dashboard cu statistici + calendar admin al tuturor activităților planificate | `feat(admin): KAN-96 dashboard statistici + calendar` | §7.1–§7.3 |
| 10 | [KAN-97](https://echipa2.atlassian.net/browse/KAN-97) | [Admin] Setări globale, versiuni termeni și CRUD echipamente | `feat(admin): KAN-97 setări + termeni + echipamente` | §7.4–§7.6 |
| 11 | [KAN-98](https://echipa2.atlassian.net/browse/KAN-98) | [Admin] Vizualizator audit log | `feat(admin): KAN-98 audit log viewer` | §7.7 |
| 12 | [KAN-99](https://echipa2.atlassian.net/browse/KAN-99) | [Test] Acoperire teste pentru fluxurile admin și verificările de securitate | `test: KAN-99 teste fluxuri admin + securitate` | §8 |

**Regulă design-first pentru fiecare feature**: întâi se editează `docs/openapi.yaml` (paths noi sub tag-ul `Admin`, scheme noi), apoi backend-ul implementează interfețele generate, apoi frontend-ul rulează `npm run generate:api` și folosește noile tipuri. `db/` primește fișier de migrare nou (`db/migration_admin_v2.sql`, vezi modelul existent `db/migration_booking_drafts.sql`) **și** `db/schema.sql` se actualizează pentru instalări fresh (CI rulează `schema.sql` pe un MySQL gol).

---

## 2. Fixuri de securitate obligatorii înainte de release — KAN-88, KAN-89 (au prioritate)

### 2.1 KAN-88 — BUG confirmat: reducerea de student se aplică și conturilor NEVERIFICATE
- **Situație**: `BookingService.createBooking` (și pe `main`, și pe `feature/admin-page`) citește reducerea doar după `status_code`: `SELECT u.is_active, us.discount_percent FROM users u JOIN user_statuses us ON us.code = u.status_code WHERE u.id = ?`. Câmpul `status_verified` **nu este luat în calcul**. Orice cont nou (implicit `student`, `status_verified=false`) primește 50% la prima rezervare.
- **Fix**: reducerea efectivă devine `CASE WHEN u.status_verified = TRUE THEN us.discount_percent ELSE 0 END` peste tot unde se aplică reducerea (creare rezervare). În DTO-ul `User`, `discountPercent` devine "reducerea efectivă curentă" (0 dacă neverificat) — se actualizează descrierea din OpenAPI; `statusVerified` rămâne expus separat. Se adaugă test de regresie: user cu `status_verified=false` + `status_code=student` creează rezervare → `discount_percent = 0`.
- **Verificat OK deja**: `POST /auth/register` setează implicit `role=user`, `status_code=student`, `status_verified=false`; `PATCH /users/me` (`UpdateUserRequest`) **nu** permite schimbarea rolului/statutului/verificării. KAN-58/61 (selector de statut în profil) trebuie implementat doar ca **cerere/afișare**, niciodată ca auto-verificare.

### 2.2 KAN-89 — Secret JWT default în repo
- `application.yaml` are fallback `JWT_SECRET: cheie-secreta-dev-...`. Se elimină fallback-ul: dacă `JWT_SECRET` lipsește sau e valoarea de dev într-un profil non-dev, aplicația **refuză să pornească** (fail-fast). CI setește deja `JWT_SECRET` în env.

### 2.3 KAN-89 — AdminSeeder cu parolă default
- `config/AdminSeeder.java` are default `admin@usv.ro` / `AdminUSV2026!`. Se păstrează doar ca seed **dev**; în prod se cer obligatoriu `APP_ADMIN_EMAIL` / `APP_ADMIN_PASSWORD` (fără default), iar la seed se scrie și în `audit_log` (acțiunea `admin.seeded`).

### 2.4 KAN-89 — Invalidarea token-urilor la schimbarea parolei
- Se adaugă coloană `users.password_changed_at DATETIME NULL` (migrare + `schema.sql`). `JwtAuthenticationFilter` respinge token-urile cu `iat < password_changed_at`. `AuthService.resetPassword` și reset-ul admin setează `password_changed_at = now()`.

---

## 3. KAN-90 — Bonus cerut: ștergerea notificărilor văzute din istoric

OpenAPI (tag `Notifications`) + backend (`NotificationController`/`NotificationService`, aceleași verificări de ownership ca la `markAsRead`) + frontend (clopoțelul din `Navbar.tsx`):

- `DELETE /notifications/{id}` → 204; șterge doar dacă `user_id` = utilizatorul curent, altfel 404/403.
- `POST /notifications/read-all` → 204; setează `is_read=true` pentru toate.
- `DELETE /notifications/read` → 204; **șterge toate notificările deja citite** ale userului (asta e "șterge din istoric ce am văzut").
- UI: iconiță de ștergere per notificare, buton "Marchează toate ca citite" și "Șterge citite" în dropdown-ul clopoțelului. Lista rămâne limitată (100) și ordonată desc după `created_at`.

---

## 4. Admin — blocări și facilități

### 4.1 KAN-91 — Blocări administrative (repară stub-urile existente)
- Implementează `POST /admin/facility-blocks` și `GET /admin/facility-blocks?facilityId=` (deja în OpenAPI, acum aruncă 500). Adaugă `DELETE /admin/facility-blocks/{id}` (anulare blocare; sloturile se eliberează automat prin view-ul `v_occupied_slots`).
- Validări: facilitatea există și e activă; `endsAt > startsAt`; aliniere la oră fixă; **fără suprapunere** cu blocări existente pe aceeași facilitate (409 Conflict) — opțional poate doar avertiza, dar recomandat 409.
- Se scrie `audit_log` (`action=facility_block.create/delete`, `entity=facility_block`, `actor_id` = adminul curent, `details` JSON cu intervalul și motivul).
- UI: tab „Blocări” în admin — formular (facilitate, interval start/end, motiv) + listă blocări active/viitoare cu buton de ștergere.

### 4.2 KAN-92 — CRUD facilități (leagă epicul KAN-21 și KAN-72/73/74)
- OpenAPI nou (tag `Admin`): `POST /admin/facilities`, `GET /admin/facilities?includeInactive=true`, `GET /admin/facilities/{id}`, `PATCH /admin/facilities/{id}`, `DELETE /admin/facilities/{id}` (ștergere **logică**: `is_active=false`; doar dacă nu există rezervări active viitoare, altfel 409 cu mesaj explicit), `PUT /admin/facilities/{id}/hours` (program săptămânal: 7 intrări weekday/open/close, cu aceleași CHECK-uri ca în schemă).
- Reguli: `name` unic; `pricePerHour >= 0`; `gameMultiplier > 0`; la dezactivare, view-urile exclud automat facilitatea din listările publice (`WHERE is_active = TRUE` există deja). Toate acțiunile → `audit_log`.
- UI: tab „Facilități” — tabel cu facilități (nume, preț/oră, multiplicator joc, activ/inactiv), buton „Adaugă sală nouă”, formular creare/editare (nume, descriere, preț, multiplicator, program pe zile), buton dezactivează. La modificare preț/nume, listările clienților se actualizează automat (KAN-74) pentru că totul e citit live din DB.

---

## 5. Admin — management utilizatori / studenți (core-ul cererii)

### 5.1 KAN-93 — Listă + detaliu
- `GET /admin/users?q=&status=&verified=&role=&page=&size=` → paginat (stil `BookingPage`), căutare după email/nume (LIKE, case-insensitive), filtre după `status_code`, `status_verified`, `role`. Răspuns `AdminUser`: id, email, fullName, phone, role, statusCode, statusLabel, statusVerified, isActive, createdAt, lastLoginAt, număr rezervări. **Hint util**: câmp `suggestedStatus` calculat din domeniul emailului (ex. `@student.usv.ro` → `student`) — doar sugeratie vizuală, NU verificare automată.
- `GET /admin/users/{id}` → detaliu + ultimele rezervări ale userului (pentru context când admin aprobă/verifică).

### 5.2 KAN-94 — Acțiuni pe conturi (toate protejate `/admin/**`, toate scriu `audit_log`)
- `POST /admin/users` — **adaugă un student nou**: body {email, fullName, phone?, password?, statusCode?, statusVerified?}. Dacă nu se dă parolă, se generează una temporară **returnată o singură dată** în răspuns (flux fără dependență de email, care încă nu e integrat — vezi TODO-ul din `AuthService.forgotPassword`). Email unic (409 dacă există). Implicit `role=user`, `status_verified=false` dacă nu se specifică.
- `PATCH /admin/users/{id}` — **editare cont**: fullName, phone, `statusCode`, `statusVerified`, `isActive`. Nu permite schimbarea emailului (e identitatea JWT) — dacă e nevoie, se face prin creare cont nou + dezactivare vechi.
- `POST /admin/users/{id}/verify` — **confirmarea că un cont aparține unui student real**: body {statusCode: student|cadru|extern}; setează `status_verified=true`, `status_code`, plus `status_verified_at`/`status_verified_by` (coloane noi sugerate). De la acest moment userul primește reducerea (§2.1). `POST /admin/users/{id}/unverify` — inversează (reducerea dispare la următoarea rezervare; rezervările existente păstrează reducerea aplicată la creare).
- `POST /admin/users/{id}/reset-password` — **parolă uitată, rezolvat de admin**: setează parolă temporară returnată o singură dată în răspuns + `password_changed_at=now()` (invalidează toate token-urile vechi, §2.4) + `audit_log`. Alternativ generează token de reset (`password_reset_tokens`) pe care adminul îl transmite userului.
- `POST /admin/users/{id}/deactivate` și `POST /admin/users/{id}/reactivate` — `is_active=false/true`. Contul dezactivat: login refuzat (deja), iar token-urile existente sunt respinse de filter (deja, §0). Nu se permite dezactivarea unui admin (vezi §6).
- Guard: un admin nu își poate modifica propriul cont prin aceste endpoint-uri (403) pentru a evita lockout accidental.

### 5.3 KAN-94 — UI
- Tab „Utilizatori” în admin: bară de căutare, filtre (Toți / Studenți / Cadru / Extern / Verificați / Neverificați / Inactivi), tabel paginat cu badge-uri (rol, statut + verificat/neverificat, activ/inactiv), click pe rând → panou detaliu cu: date cont, butoane **„Verifică ca student”** (cu select de statut), „Schimbă statut”, „Resetează parola” (modale cu confirmare + afișare one-time a parolei temporare), „Dezactivează/Reactivează”, „Editează date” (nume, telefon), istoric rezervări. Buton „Adaugă student” cu formular de creare.

---

## 6. KAN-95 — Cum adăugăm admini noi

- **Status quo**: un singur admin din env la seed (`AdminSeeder`). Propunere:
  - `GET /admin/admins` — listă conturi cu `role=admin`.
  - `POST /admin/users/{id}/promote` — setează `role=admin` (doar admin poate; efect imediat la următorul request, pentru că rolul se citește din DB, §0).
  - `POST /admin/users/{id}/demote` — setează `role=user`, cu două protecții: (a) nu te poți retrograda pe tine însuți, (b) trebuie să rămână cel puțin un admin activ (altfel 409).
  - Toate → `audit_log`.
- Seeder rămâne doar pentru **primul admin** la instalare (cu parolă obligatoriu din env în prod, §2.3); după aceea adminii se gestionează din UI.
- UI: tab „Admini” — listă admini + în detaliul unui user (tab Utilizatori) butoane „Promovează ca admin” / „Retrage drepturi admin” cu confirmare.

---

## 7. Admin — dashboard, calendar, setări (KAN-96, KAN-97)

### 7.1 KAN-96 — Statistici (tab „Prezentare generală”, păstrează KPI-urile existente)
- `GET /admin/stats` → `AdminStats`: total utilizatori, utilizatori verificați, studenți neverificați (coada de verificare), cereri în așteptare, rezervări azi, rezervări active viitoare, încasări azi / luna curentă (din `payments.status='reusita'`), neplătite, ocupare per facilitate (ore ocupate vs ore program într-o perioadă, din `v_occupied_slots` + `facility_hours`) — listă pentru mini-grafice.
- UI: carduri KPI existente + încă câteva (utilizatori, în așteptare, încasări) + tabel/mini-chart ocupare per facilitate.

### 7.2 KAN-96 — Calendar admin pentru toate activitățile planificate
- `GET /admin/calendar?facilityId=&from=&to=` → pe zile, sloturi orare, fiecare cu status (`disponibil|rezervare|blocat|inchis`) + pentru rezervări: `bookingId`, numele clientului, status rezervare; pentru blocări: motivul. Se bazează pe `v_occupied_slots` + join `bookings`/`users` + `facility_blocks` (sau view nou `v_admin_calendar` în migrare).
- `GET /admin/bookings/{id}` (nou) — detaliu complet rezervare + date client (admin vede și userul, spre deosebire de `GET /bookings/{id}` care e doar al proprietarului).
- `POST /admin/bookings/{id}/cancel` (nou) — admin anulează orice rezervare activă (`in_asteptare`/`aprobata`) cu motiv; sloturile se eliberează (trigger existent), userul primește notificare (`NotificationType.ANULARE`), `audit_log`.
- UI: tab „Calendar” — selector de facilitate + săptămână/zi (navigare săptămână), grilă orară colorată (rezervări aprobate/în așteptare/anulate, blocări, închis), click pe slot ocupat → modal cu detalii rezervare + acțiuni (aprobă/respinge dacă e în așteptare, anulează, vezi clientul).

### 7.3 Tab „Cereri” — păstrează comportamentul actual (listă + approve/reject + filtre plată), eventual adaugă filtru după status și link către detaliul clientului.

### 7.4 KAN-97 — Setări globale
- `PATCH /admin/settings` — doar cheile whitelist: `cancellation_hours`, `arrival_minutes`, `booking_horizon_days`, `currency` (validări: întregi ≥0, currency 3 litere). `GET /app/settings` rămâne public. `audit_log` la fiecare modificare.
- UI: tab „Setări” — formular cu cele 4 setări + explicații.

### 7.5 KAN-97 — Termeni și condiții
- `GET /admin/terms` (istoric versiuni), `POST /admin/terms` {body} — publică versiune nouă: inserare cu `is_current=true` și update al vechiului (sau un singur INSERT după ce se setează `is_current=false` pe vechiul rând; constrângerea `ux_terms_single_current` permite un singur current). Rezervările noi cer noua versiune (`termsVersionId`), cele existente păstrează versiunea acceptată.
- UI: în tab „Setări” sau dedicat — editor text + buton „Publică versiune nouă” + listă versiuni.

### 7.6 KAN-97 — Echipamente (CRUD admin)
- `GET /admin/equipment?includeInactive=true`, `POST /admin/equipment` {name, price, stock?}, `PATCH /admin/equipment/{id}`, `DELETE /admin/equipment/{id}` (logic: `is_active=false`). Stoc null = nelimitat. `audit_log`.
- UI: cardul existent din dashboard devine tabel editabil (adaugă/editează/dezactivează).

### 7.7 KAN-98 — Audit log
- Toate acțiunile admin de mai sus scriu în `audit_log` (există deja: actor_id, action, entity, entity_id, details JSON, created_at).
- `GET /admin/audit-log?actorId=&entity=&page=&size=` → UI tab „Audit” cu tabel filtrat, doar pentru admin.

---

## 8. KAN-99 — Verificări de securitate (de rulat și de inclus în commit-ul de test)

Deja OK (confirmat în cod, păstrează comportamentul + adaugă teste):
1. User normal nu poate apela `/admin/**` → 403 `application/problem+json` (test cu token de user).
2. User nelogat pe `/admin/**` → 401.
3. `PATCH /users/me` nu poate schimba `role`/`statusCode`/`statusVerified` (test).
4. `register` nu poate crea admin (test: body cu `role=admin` ignorat).
5. Endpoint-urile de notificări/plăți verifică ownership (test: user A nu poate citi/șterge/modifica resursa lui B → 403/404).
6. Dezactivarea unui cont invalidează accesul imediat (filter-ul verifică `is_active` din DB).

De remediat (vezi §2) și testat:
7. Student neverificat primește reducere 0 (§2.1) — test de regresie.
8. Token emis înainte de schimbarea parolei e respins (§2.4) — test.
9. Fără `JWT_SECRET` în prod aplicația nu pornește (§2.2).
10. Ultimul admin nu poate fi retrogradat/dezactivat (§6).

CI (`.github/workflows/ci.yaml`) trebuie să rămână verde la fiecare commit: backend `mvn clean package` cu MySQL 8.4 real (schema din `db/schema.sql`), frontend `npm run generate:api` + `lint` + `typecheck` + `build`, apoi job de integrare docker. Teste noi: unit pentru servicii (există deja `src/test/java/.../service/*Test.java` — același stil), plus teste de securitate pentru §8.

---

## 9. Structura frontend propusă (toate rutele sub `AdminRoute` existent)

- `App.tsx`: rute imbricate `/admin` → layout `pages/admin/AdminLayout.tsx` (tab-uri laterale) cu rute: `/admin/overview`, `/admin/requests`, `/admin/calendar`, `/admin/facilities`, `/admin/blocks`, `/admin/users`, `/admin/users/:id`, `/admin/admins`, `/admin/equipment`, `/admin/settings`, `/admin/audit`. `AdminDashboard.tsx` existent devine fie redirect către `/admin/overview`, fie layout-ul.
- Pagini noi în `frontend/src/pages/admin/`; tipurile vin din `schema.d.ts` regenerat. Stil: aceleași clase Tailwind dark (`bg-[#162235]`, border `slate-700/60`, butoane `rounded-xl` etc.) ca în `AdminDashboard.tsx`.
- `Navbar.tsx`: butoane noi în dropdown-ul de notificări (§3).

---

## 10. Definiție de done (release-ready)

- [ ] Toate cele 12 commit-uri (KAN-88 … KAN-99) pe `feature/admin-panel-v2` sub epicul KAN-87, CI verde pe fiecare.
- [ ] KAN-88 + KAN-89 rezolvate + testele de securitate din KAN-99 trecute.
- [ ] Admin poate, doar din UI: vede statistici + calendar cu toate activitățile, aprobă/respinge/anulează rezervări, blochează/deblochează facilități, creează/editează/dezactivează facilități și echipamente, caută useri, verifică un cont ca student (devine eligibil de reduceri), editează date cont, resetează parola unui user, dezactivează/reactivează conturi, promovează/retrage admini, modifică setările globale, publică termeni noi, citește audit log.
- [ ] User normal: 401/403 pe `/admin/**`; reducere 0 până la verificare; notificările îi aparțin (ownership) și le poate șterge din istoric.
- [ ] `docs/openapi.yaml` versionat la 1.5.0, `db/schema.sql` + `db/migration_admin_v2.sql` aplicate, README/ENV documentate (`JWT_SECRET`, `APP_ADMIN_EMAIL`, `APP_ADMIN_PASSWORD`).
