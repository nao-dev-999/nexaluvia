package test.nexaluvia.ecapi.core.component;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class PersonalInformationMaskTest {
    @Test
    void hidesEmailLocalPartIncludingSingleCharacterAndPlusTag() {
        assertEquals("h***@nexaluvia.test", PersonalInformationMask.email("hello@nexaluvia.test"));
        assertEquals("h***@nexaluvia.test", PersonalInformationMask.email("h@nexaluvia.test"));
        assertEquals("h***@nexaluvia.test", PersonalInformationMask.email("hello+tag@nexaluvia.test"));
    }

    @Test
    void suppressesMalformedOrUnsupportedValuesRatherThanReturningInput() {
        for (String value : new String[]{"", "not-email", "a@b@c.test", "a@b.test\nprivate",
                "a@b.test private", "a@-b.test", "a..b@c.test", "あ@example.test", "a".repeat(65) + "@b.test"}) {
            assertEquals("***", PersonalInformationMask.email(value));
        }
        assertNull(PersonalInformationMask.email(null));
    }

    @Test
    void otherPersonalInformationIsEntirelyRedacted() {
        assertEquals("***", PersonalInformationMask.redact("fixture name"));
        assertEquals("***", PersonalInformationMask.redact("09000000000"));
        assertEquals("***", PersonalInformationMask.redact(""));
        assertNull(PersonalInformationMask.redact(null));
    }
}
