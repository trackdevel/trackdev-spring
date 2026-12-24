package org.trackdev.api.repository;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.trackdev.api.entity.PersonalAccessToken;
import org.trackdev.api.entity.User;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;

public interface PersonalAccessTokenRepository extends BaseRepositoryUUID<PersonalAccessToken> {

    Optional<PersonalAccessToken> findByTokenHashAndRevokedFalse(String tokenHash);

    List<PersonalAccessToken> findByUserAndRevokedFalseOrderByCreatedAtDesc(User user);

    List<PersonalAccessToken> findByUserOrderByCreatedAtDesc(User user);

    void deleteByUser(User user);

    @Modifying
    @Query("UPDATE PersonalAccessToken t SET t.revoked = true WHERE t.user.id = :userId AND t.revoked = false")
    int revokeAllByUserId(@Param("userId") String userId);

    /** Writes only this column, so a request in progress cannot undo a revocation made meanwhile. */
    @Modifying
    @Query("UPDATE PersonalAccessToken t SET t.lastUsedAt = :lastUsedAt WHERE t.id = :id")
    void updateLastUsedAt(@Param("id") String id, @Param("lastUsedAt") ZonedDateTime lastUsedAt);
}
