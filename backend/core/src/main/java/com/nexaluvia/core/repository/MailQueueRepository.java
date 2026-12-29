package com.nexaluvia.core.repository;

import org.springframework.data.repository.Repository;
import com.nexaluvia.core.entity.MailQueue;

/** COM0004 only registers records; BT0014 will own retrieval and delivery updates. */
public interface MailQueueRepository extends Repository<MailQueue, Long> {
    MailQueue saveAndFlush(MailQueue mail);
}
