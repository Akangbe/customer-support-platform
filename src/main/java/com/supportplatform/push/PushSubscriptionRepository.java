package com.supportplatform.push;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Transactional
public interface PushSubscriptionRepository extends JpaRepository<PushSubscription, UUID> {

    @Transactional(readOnly = true)
    @Query("""
            SELECT s FROM PushSubscription s
            WHERE s.tenantId = :tenantId AND s.userId IN :userIds AND s.disabledAt IS NULL
            ORDER BY s.createdAt DESC
            """)
    List<PushSubscription> findActive(@Param("tenantId") UUID tenantId, @Param("userIds") Collection<UUID> userIds);

    /** Still this person's device, so a sign-out between two tries stops the second. */
    @Transactional(readOnly = true)
    Optional<PushSubscription> findByIdAndUserIdAndDisabledAtIsNull(UUID id, UUID userId);

    @Transactional(readOnly = true)
    Optional<PushSubscription> findByEndpoint(String endpoint);

    /** One statement, so two tabs subscribing at once cannot collide. Moves the device to whoever is signed in now. */
    @Modifying(clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            INSERT INTO push_subscription (tenant_id, user_id, endpoint, p256dh, auth, user_agent)
            VALUES (:tenantId, :userId, :endpoint, :p256dh, :auth, :userAgent)
            ON CONFLICT (endpoint) DO UPDATE SET
                tenant_id = EXCLUDED.tenant_id, user_id = EXCLUDED.user_id, p256dh = EXCLUDED.p256dh,
                auth = EXCLUDED.auth, user_agent = EXCLUDED.user_agent, disabled_at = NULL,
                created_at = CASE WHEN push_subscription.user_id = EXCLUDED.user_id
                                  THEN push_subscription.created_at ELSE now() END,
                last_used_at = CASE WHEN push_subscription.user_id = EXCLUDED.user_id
                                    THEN push_subscription.last_used_at END
            """)
    void upsert(@Param("tenantId") UUID tenantId, @Param("userId") UUID userId, @Param("endpoint") String endpoint,
                @Param("p256dh") String p256dh, @Param("auth") String auth, @Param("userAgent") String userAgent);

    /** Keeps the newest {@code keep} working devices and drops the rest, including dead ones. */
    @Modifying(clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            DELETE FROM push_subscription WHERE user_id = :userId AND id NOT IN (
                SELECT id FROM push_subscription WHERE user_id = :userId AND disabled_at IS NULL
                ORDER BY coalesce(last_used_at, created_at) DESC LIMIT :keep)
            """)
    void prune(@Param("userId") UUID userId, @Param("keep") int keep);

    @Modifying(clearAutomatically = true)
    @Query("DELETE FROM PushSubscription s WHERE s.tenantId = :tenantId AND s.userId = :userId AND s.id = :id")
    int deleteOwn(@Param("tenantId") UUID tenantId, @Param("userId") UUID userId, @Param("id") UUID id);

    @Modifying(clearAutomatically = true)
    @Query("DELETE FROM PushSubscription s WHERE s.tenantId = :tenantId AND s.userId = :userId AND s.endpoint = :endpoint")
    int deleteOwnByEndpoint(@Param("tenantId") UUID tenantId, @Param("userId") UUID userId, @Param("endpoint") String endpoint);

    @Modifying(clearAutomatically = true)
    @Query("DELETE FROM PushSubscription s WHERE s.userId = :userId")
    int deleteAllOf(@Param("userId") UUID userId);

    @Modifying(clearAutomatically = true)
    @Query(nativeQuery = true, value = "UPDATE push_subscription SET last_used_at = now() WHERE id = :id")
    void markUsed(@Param("id") UUID id);

    /** Only if the endpoint is unchanged, so a late answer about an old subscription cannot turn off a new one. */
    @Modifying(clearAutomatically = true)
    @Query(nativeQuery = true, value = "UPDATE push_subscription SET disabled_at = now() WHERE id = :id AND p256dh = :p256dh")
    void disable(@Param("id") UUID id, @Param("p256dh") String p256dh);
}
