package com.usv.app.controller;

import jakarta.validation.executable.ExecutableValidator;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Regresie HV000151: metodele din AdminController nu trebuie să redefinească
 * constrângerile de parametri (@Valid/@Min) deja prezente pe interfața generată
 * AdminApi — altfel Hibernate Validator aruncă ConstraintDeclarationException la
 * primul request către orice endpoint admin.
 */
@SpringBootTest
class AdminControllerValidationTest {

    @Autowired
    private AdminController adminController;

    @Test
    void controllerMethodConstraintsAreNotRedefined() {
        ExecutableValidator executableValidator =
                Validation.buildDefaultValidatorFactory().getValidator().forExecutables();

        for (Method method : AdminController.class.getDeclaredMethods()) {
            Object[] nullArgs = new Object[method.getParameterCount()];
            assertThatCode(() -> executableValidator.validateParameters(
                    adminController, method, nullArgs))
                    .as("metoda %s nu trebuie să redefinească constrângerile din AdminApi", method.getName())
                    .doesNotThrowAnyException();
        }
    }
}
