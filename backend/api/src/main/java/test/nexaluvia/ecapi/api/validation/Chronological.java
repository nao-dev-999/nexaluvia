package test.nexaluvia.ecapi.api.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Cross-field comparison; invalid individual dates are left to DateText. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = ChronologicalValidator.class)
public @interface Chronological {
    String start();
    String end();
    boolean dateTime() default true;
    String message() default "V0008";
    Class<?>[] groups() default {};
    Class<? extends Payload>[] payload() default {};
}
