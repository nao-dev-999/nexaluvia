package test.nexaluvia.ecapi.api.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;

public final class DateTextValidator implements ConstraintValidator<DateText, String> {
    private boolean dateTime;

    @Override
    public void initialize(DateText annotation) {
        dateTime = annotation.dateTime();
    }

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null) return true;
        try {
            if (dateTime) {
                OffsetDateTime.parse(value);
            } else {
                if (!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) return false;
                LocalDate.parse(value);
            }
            return true;
        } catch (DateTimeParseException ex) {
            return false;
        }
    }
}
