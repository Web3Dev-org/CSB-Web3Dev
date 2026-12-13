// Test E2E: înregistrare (corespunde TC-1 și TC-2)
describe('Înregistrare', () => {
  it('creează un cont nou cu date valide', () => {
    const email = `cypress-test-${Date.now()}@student.usv.ro` // email unic la fiecare rulare

    cy.visit('/signup')
    cy.get('input[type="text"]').first().type('Student Test Cypress') // Nume complet
    cy.get('input[type="email"]').type(email)
    cy.get('input[type="password"]').eq(0).type('Parola123!')
    cy.get('input[type="password"]').eq(1).type('Parola123!')
    cy.contains('button', 'Înregistrare').click()

    cy.url().should('include', '/facilitati')
  })

  it('nu creează contul dacă parolele nu se potrivesc', () => {
    cy.visit('/signup')
    cy.get('input[type="text"]').first().type('Student Test Cypress')
    cy.get('input[type="email"]').type(`cypress-test-${Date.now()}@student.usv.ro`)
    cy.get('input[type="password"]').eq(0).type('Parola123!')
    cy.get('input[type="password"]').eq(1).type('AltaParola456!')
    cy.contains('button', 'Înregistrare').click()

    cy.contains('Parolele introduse nu se potrivesc.').should('be.visible')
    cy.url().should('include', '/signup')
  })
})
