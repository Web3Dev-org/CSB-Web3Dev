// Comandă reutilizabilă: autentificare prin interfață.
// cy.login()               -> folosește emailul și parola din cypress.config.js
// cy.login('altaParola')   -> folosește emailul din config și parola dată
Cypress.Commands.add('login', (password) => {
  const email = Cypress.expose('studentEmail')

  const completeazaFormular = (parola) => {
    cy.visit('/login')
    cy.get('input[type="email"]').clear().type(email)
    cy.get('input[type="password"]').clear().type(parola, { log: false })
    cy.contains('button', 'Autentificare').click()
  }

  if (password) {
    completeazaFormular(password)
  } else {
    cy.env(['studentPassword']).then(({ studentPassword }) => {
      completeazaFormular(studentPassword)
    })
  }
})
