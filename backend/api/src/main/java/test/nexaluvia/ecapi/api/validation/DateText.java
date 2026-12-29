package test.nexaluvia.ecapi.api.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target({ElementType.FIELD, ElementType.METHOD, ElementType.PARAMETER, ElementType.TYPE_USE, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = DateTextValidator.class)
public @interface DateText {
    boolean dateTime() default false;
    String message() default "V0013";
    Class<?>[] groups() default {};
    Class<? extends Payload>[] payload() default {};
}
