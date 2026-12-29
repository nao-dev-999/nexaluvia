package test.nexaluvia.ecapi.core.component;

import static org.junit.jupiter.api.Assertions.*;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;

class AuditTargetTest {
    @Test
    void targetsUseOnlyTypedIdentifiersAndSearchConditionNames() {
        assertEquals("2701050000001237", AuditTarget.order("2701050000001237").value());
        assertEquals("conditions=memberId,email,fullName;count=0",
                AuditTarget.memberSearch(Set.of(AuditTarget.MemberCondition.FULL_NAME,
                        AuditTarget.MemberCondition.MEMBER_ID, AuditTarget.MemberCondition.EMAIL), 0).value());
        assertEquals("7:停止", AuditTarget.adminChange(7, AuditTarget.AdminChange.DISABLE).value());
        assertEquals("SKU-001", AuditTarget.code("SKU-001").value());
        assertThrows(IllegalArgumentException.class, () -> AuditTarget.id(0));
        assertThrows(IllegalArgumentException.class, () -> AuditTarget.order("fixture-value"));
        assertThrows(IllegalArgumentException.class, () -> AuditTarget.code("a".repeat(21)));
        assertThrows(IllegalArgumentException.class, () -> AuditTarget.code("fixture\nvalue"));
        assertThrows(IllegalArgumentException.class, () -> AuditTarget.memberSearch(Set.of(), -1));
    }

    @Test
    void sessionInfoUsesFixedEventAndDoesNotAcceptOtherBusinessEvents() {
        var logger = (Logger) LoggerFactory.getLogger(BusinessAppLog.LOGGER);
        var logs = new ListAppender<ILoggingEvent>();
        logs.start();
        logger.addAppender(logs);
        try {
            BusinessAppLog.completedSessionEvent(getClass(), BusinessAppLog.Event.LOGIN, AuditTarget.id(7));
            assertEquals(1, logs.list.size());
            var json = JsonMapper.builder().build().readTree(logs.list.getFirst().getFormattedMessage());
            assertEquals("INFO", json.get("level").asText());
            assertEquals("ログインした", json.get("message").asText());
            assertEquals("7", json.get("target").asText());
            assertThrows(IllegalArgumentException.class,
                    () -> BusinessAppLog.completedSessionEvent(getClass(), BusinessAppLog.Event.ORDER_STATE,
                            AuditTarget.order("2701050000001237")));
            assertThrows(IllegalStateException.class,
                    () -> BusinessAppLog.afterCommit(getClass(), BusinessAppLog.Event.PRODUCT_CHANGE, AuditTarget.id(7)));
            assertEquals(1, logs.list.size());
        } finally {
            logger.detachAppender(logs);
            logs.stop();
        }
    }
}
