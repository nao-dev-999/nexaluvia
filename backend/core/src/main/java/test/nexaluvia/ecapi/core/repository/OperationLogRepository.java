package test.nexaluvia.ecapi.core.repository;

import org.springframework.data.repository.Repository;
import test.nexaluvia.ecapi.core.entity.OperationLog;

/** Append-only application interface; no update, delete or personal-information query methods. */
public interface OperationLogRepository extends Repository<OperationLog, Long> {
    OperationLog saveAndFlush(OperationLog log);
}
