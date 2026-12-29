package test.nexaluvia.ecapi.core.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;
import test.nexaluvia.ecapi.core.constant.MailTemplateCode;

@Entity
@Table(schema = "ec", name = "mail_queue")
@SQLRestriction("deleted_at IS NULL")
public class MailQueue extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "mail_id")
    private Long mailId;

    @Column(name = "template_code", length = 10, nullable = false, updatable = false)
    private String templateCode;

    @Column(name = "to_address", length = 254, nullable = false, updatable = false)
    private String toAddress;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "params", columnDefinition = "jsonb", nullable = false)
    private String params;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status_code", length = 2, nullable = false)
    private String statusCode = "10";

    @Column(name = "retry_count", nullable = false)
    private int retryCount;

    @Column(name = "sent_at")
    private Instant sentAt;

    protected MailQueue() {}

    public MailQueue(MailTemplateCode template, String toAddress, String params) {
        this.templateCode = template.name();
        this.toAddress = toAddress;
        this.params = params;
    }

    public Long getMailId() {
        return mailId;
    }
}
