package test.nexaluvia.ecapi.api.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;

public final class ChronologicalValidator implements ConstraintValidator<Chronological, Object> {
    private Chronological rule;

    @Override
    public void initialize(Chronological annotation) {
        rule = annotation;
    }

    @Override
    public boolean isValid(Object value, ConstraintValidatorContext context) {
        if (value == null) return true;
        String start = read(value, rule.start());
        String end = read(value, rule.end());
        if (start == null || end == null) return true;
        try {
            boolean valid = rule.dateTime()
                    ? OffsetDateTime.parse(end).isAfter(OffsetDateTime.parse(start))
                    : LocalDate.parse(end).isAfter(LocalDate.parse(start));
            if (!valid) {
                context.disableDefaultConstraintViolation();
                context.buildConstraintViolationWithTemplate(rule.message())
                        .addPropertyNode(rule.end()).addConstraintViolation();
            }
            return valid;
        } catch (DateTimeParseException ex) {
            return true;
        }
    }

    private static String read(Object dto, String field) {
        try {
            return (String) dto.getClass().getMethod(field).invoke(dto);
        } catch (ReflectiveOperationException | ClassCastException ex) {
            throw new IllegalStateException("Invalid chronological DTO configuration", ex);
        }
    }
}
