import { execFileSync } from 'node:child_process'
import { defineConfig } from 'cypress'

// Containerul MySQL din docker-compose.dev.yaml
const DB_CONTAINER = 'mysql_db_dev'

// Conturile create de testele de înregistrare:
//  - cypress-test-<timestamp>@student.usv.ro (formatul curent)
//  - test<timestamp de 13 cifre>@student.usv.ro (formatul vechi, rămas din rulări anterioare)
const TEST_ACCOUNTS_REGEX = '^(cypress-test-[0-9]+|test[0-9]{13})@student[.]usv[.]ro$'

/**
 * Șterge din baza de date conturile create de teste.
 * Parola și numele bazei sunt citite din variabilele de mediu ale containerului,
 * deci nu apar în cod. O eroare aici doar se afișează, nu pică rularea testelor.
 */
function deleteTestAccounts() {
  const sql =
    `DELETE FROM users WHERE email REGEXP '${TEST_ACCOUNTS_REGEX}'; SELECT ROW_COUNT();`
  try {
    const deleted = execFileSync(
      'docker',
      [
        'exec', DB_CONTAINER, 'sh', '-c',
        `mysql -uroot -p"$MYSQL_ROOT_PASSWORD" -N "$MYSQL_DATABASE" -e "${sql}" 2>/dev/null`,
      ],
      { encoding: 'utf-8' },
    ).trim()
    console.log(`[cleanup] Conturi de test șterse: ${deleted}`)
  } catch (error) {
    console.warn(`[cleanup] Conturile de test NU au fost șterse: ${error.message}`)
  }
}

export default defineConfig({
  e2e: {
    baseUrl: 'http://localhost:5173',
    // Valori publice -> citite în teste cu Cypress.expose()
    expose: {
      studentEmail: 'test@gmail.com',
    },
    // Valori secrete -> citite în teste cu cy.env()
    env: {
      studentPassword: 'tester12',
    },
    video: false,
    setupNodeEvents(on) {
      // Rulează o singură dată, după ce s-au terminat toate testele (npx cypress run)
      on('after:run', deleteTestAccounts)
    },
  },
})
