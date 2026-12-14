package com.fitness.userservice.repository;

import com.fitness.userservice.model.User;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;

/**
 * {@link JpaSpecificationExecutor} adds {@code findAll(Specification, Pageable)}, which runs a
 * query assembled at runtime from {@link UserSpecifications} - the admin search, where any
 * combination of filters may be present.
 */
public interface UserRepository extends JpaRepository<User, String>, JpaSpecificationExecutor<User> {

    /**
     * Loads the user <em>and</em> their measurements in one SQL statement (a LEFT JOIN).
     *
     * <p>Without the entity graph, reading {@code user.getMeasurements()} after
     * {@code findById} issues a second query; for a list of N users it would issue N more -
     * the "N+1 selects" problem. The graph overrides the LAZY mapping for this one query only.
     */
    @EntityGraph(attributePaths = "measurements")
    Optional<User> findWithMeasurementsById(String id);

    /** The login lookup. Backed by the unique constraint on email, so it is an index seek. */
    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);
}
