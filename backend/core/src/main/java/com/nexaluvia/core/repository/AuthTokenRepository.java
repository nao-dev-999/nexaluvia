package com.nexaluvia.core.repository;

import com.nexaluvia.core.entity.AuthToken;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface AuthTokenRepository extends Repository<AuthToken, Long> {
    Optional<AuthToken> findByTokenHashAndPurposeCode(String hash, String purpose);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from AuthToken t where t.tokenHash = :hash and t.purposeCode = :purpose")
    Optional<AuthToken> findForUpdate(@Param("hash") String hash, @Param("purpose") String purpose);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from AuthToken t where t.memberId = :id and t.purposeCode = :purpose and t.usedAt is null order by t.tokenId")
    List<AuthToken> findUnusedMemberForUpdate(@Param("id") long id, @Param("purpose") String purpose);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from AuthToken t where t.adminId = :id and t.purposeCode = :purpose and t.usedAt is null order by t.tokenId")
    List<AuthToken> findUnusedAdminForUpdate(@Param("id") long id, @Param("purpose") String purpose);

    AuthToken saveAndFlush(AuthToken token);
    void flush();
}
