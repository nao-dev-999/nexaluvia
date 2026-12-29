package test.nexaluvia.ecapi.core.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.SQLRestriction;

@Entity
@Table(schema = "ec", name = "operation_logs")
@SQLRestriction("deleted_at IS NULL")
public class OperationLog extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "operation_log_id")
    private Long operationLogId;

    @Column(name = "admin_id", nullable = false, updatable = false)
    private long adminId;

    @Column(name = "operation", length = 60, nullable = false, updatable = false)
    private String operation;

    @Column(name = "target", length = 120, nullable = false, updatable = false)
    private String target;

    @Column(name = "ip_address", length = 45, nullable = false, updatable = false)
    private String ipAddress;

    @Column(name = "operated_at", nullable = false, updatable = false)
    private Instant operatedAt;

    protected OperationLog() {}

    public OperationLog(long adminId, String operation, String target, String ipAddress, Instant operatedAt) {
        this.adminId = adminId;
        this.operation = operation;
        this.target = target;
        this.ipAddress = ipAddress;
        this.operatedAt = operatedAt;
    }
}
