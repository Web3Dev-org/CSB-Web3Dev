// Test E2E: autentificare cu date corecte și cu parolă greșită (corespunde TC-4 și TC-5)
describe('Autentificare', () => {
  it('autentifică un student cu date corecte', () => {
    cy.visit('/login')
    cy.contains('Autentificare în aplicație').should('be.visible')

    cy.login()

    cy.url().should('include', '/facilitati')
    cy.contains('Facilități').should('be.visible')
    cy.contains('Rezervările mele').should('be.visible')
    cy.contains('Cont').should('be.visible')
  })

  it('afișează eroare la parolă greșită', () => {
    cy.login('parola-gresita-123')

    cy.contains('Email sau parolă incorectă.').should('be.visible')
    cy.url().should('include', '/login')
  })
})
