package com.nexaluvia.core.service;

import java.time.Instant;
import java.util.Objects;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.nexaluvia.core.component.OperationAuditContext;
import com.nexaluvia.core.constant.MailTemplateCode;
import com.nexaluvia.core.entity.MailQueue;
import com.nexaluvia.core.repository.MailQueueRepository;
import tools.jackson.databind.node.ObjectNode;

/** COM0004: queue a mail in the calling business transaction, without external communication. */
public class MailQueueService {

    private final MailQueueRepository repository;

    public MailQueueService(MailQueueRepository repository) {
        this.repository = Objects.requireNonNull(repository);
    }

    /**
     * The trusted caller supplies its validated recipient, template parameters, actor and common time.
     * A JSON snapshot is stored without logging the recipient or parameters.
     * Required template values are checked by the delivery batch, not here.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public long enqueue(MailTemplateCode template, String toAddress, ObjectNode params,
            String actor, Instant time) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException("Mail registration requires a write transaction");
        }
        Objects.requireNonNull(template, "Mail template is required");
        Objects.requireNonNull(params, "Mail parameters are required");
        Objects.requireNonNull(time, "Audit time is required");
        if (toAddress == null || toAddress.isBlank() || toAddress.length() > 254
                || toAddress.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Invalid mail recipient");
        }
        return OperationAuditContext.asActor(actor, time, () -> repository.saveAndFlush(
                new MailQueue(template, toAddress, params.toString())).getMailId());
    }
}
