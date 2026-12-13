// Test E2E: de la lista de facilități la calendarul de rezervare (corespunde TC-8, TC-9, TC-10)
describe('Rezervare facilitate', () => {
  beforeEach(() => {
    cy.login()
    cy.url().should('include', '/facilitati')
  })

  it('deschide rezervarea pentru Sala de fitness și afișează calendarul pe 7 zile', () => {
    cy.contains('Sala de fitness')
      .parents()
      .filter(':has(button:contains("Rezervă"))')
      .first()
      .within(() => {
        cy.contains('RON').should('exist')
        cy.contains('button', 'Rezervă').click()
      })

    cy.url().should('match', /\/rezervare\/\d+/)
    cy.contains('Calendar următoarele 7 zile').should('be.visible')
  })
})
