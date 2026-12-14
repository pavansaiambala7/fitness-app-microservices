package com.fitness.userservice.repository;

import com.fitness.userservice.model.BodyMeasurement;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface BodyMeasurementRepository extends JpaRepository<BodyMeasurement, Long> {

    /**
     * A derived query: Spring Data parses the method name. {@code User_Id} navigates the
     * {@code user} association to its {@code id}; the underscore marks the property boundary.
     */
    Page<BodyMeasurement> findByUser_IdOrderByMeasuredAtDesc(String userId, Pageable pageable);

    Optional<BodyMeasurement> findFirstByUser_IdOrderByMeasuredAtDesc(String userId);

    /**
     * Measurement counts for a whole page of users in one grouped query. Calling
     * {@code count()} once per user would be the N+1 problem in another form.
     *
     * <p>Returns a JPQL <em>constructor expression</em> straight into a record: no entity is
     * loaded, only the two columns needed.
     */
    @Query("""
            select new com.fitness.userservice.repository.UserMeasurementCount(m.user.id, count(m))
            from BodyMeasurement m
            where m.user.id in :userIds
            group by m.user.id
            """)
    List<UserMeasurementCount> countByUserIds(@Param("userIds") Collection<String> userIds);
}
