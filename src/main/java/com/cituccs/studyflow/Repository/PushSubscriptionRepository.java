package com.cituccs.studyflow.Repository;

import com.cituccs.studyflow.Entity.PushSubscription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PushSubscriptionRepository extends JpaRepository<PushSubscription, Integer> {

    List<PushSubscription> findByUserID(int userID);

    List<PushSubscription> findByUserIDOrderByUpdatedAtDesc(int userID);

    List<PushSubscription> findByUserIDInOrderByUpdatedAtDesc(Collection<Integer> userIDs);

    Optional<PushSubscription> findByEndpointHash(String endpointHash);

    Optional<PushSubscription> findByUserIDAndEndpointHash(int userID, String endpointHash);

    boolean existsByEndpointHash(String endpointHash);

    @Transactional
    long deleteByUserIDAndEndpointHash(int userID, String endpointHash);

    default Optional<PushSubscription> findByEndpoint(String endpoint) {
        if (endpoint == null || endpoint.isBlank()) {
            return Optional.empty();
        }
        return findByEndpointHash(PushSubscription.hashEndpoint(endpoint));
    }
}
