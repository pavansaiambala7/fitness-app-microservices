package com.fitness.activityservice.repository;

import com.fitness.activityservice.model.Activity;
import com.fitness.activityservice.model.ActivityType;
import jakarta.persistence.QueryHint;
import org.hibernate.jpa.HibernateHints;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * {@code @Transactional(readOnly = true)} on the interface: Spring Data only applies its
 * default transaction settings to the CRUD methods it inherits, not to query methods
 * declared here. Making it explicit means every query - including the ones the stats
 * service runs in parallel on pool threads - has a read-only transaction of its own.
 */
@Transactional(readOnly = true)
public interface ActivityRepository extends JpaRepository<Activity, String>, JpaSpecificationExecutor<Activity> {

    /** One activity with its sets and their exercises, in a single statement. */
    @EntityGraph(attributePaths = {"sets", "sets.exercise"})
    Optional<Activity> findByIdAndUserId(String id, String userId);

    /**
     * Second half of the paged listing. Fetch-joining a collection while paginating makes
     * Hibernate fetch every row and paginate in memory (warning HHH90003004), because the join
     * multiplies rows and SQL LIMIT would cut a session's sets in half. So the listing pages
     * plain activities first, then loads the sets of just that page's ids here.
     */
    @Query("""
            select distinct a from Activity a
            left join fetch a.sets s
            left join fetch s.exercise
            where a.id in :ids
            """)
    List<Activity> findAllWithSetsByIdIn(@Param("ids") Collection<String> ids);

    boolean existsByUserIdAndTypeAndStartTime(String userId, ActivityType type, LocalDateTime startTime);

    /** Existing (type, start) keys in a window, so the CSV import can skip duplicates with one query. */
    @Query("""
            select new com.fitness.activityservice.repository.ActivityKey(a.type, a.startTime)
            from Activity a
            where a.userId = :userId and a.startTime between :from and :to
            """)
    List<ActivityKey> findKeysBetween(@Param("userId") String userId,
                                      @Param("from") LocalDateTime from,
                                      @Param("to") LocalDateTime to);

    /**
     * All headline numbers in one pass over the user's rows. Conditional aggregation
     * ({@code SUM(CASE WHEN ...)}) replaces what used to be six separate queries.
     */
    @Query("""
            select new com.fitness.activityservice.repository.StatsTotals(
                count(a),
                coalesce(sum(a.caloriesBurned), 0),
                coalesce(sum(a.durationMinutes), 0),
                coalesce(sum(case when a.startTime >= :todayStart then a.caloriesBurned else 0 end), 0),
                coalesce(sum(case when a.startTime >= :weekStart then a.caloriesBurned else 0 end), 0),
                coalesce(sum(case when a.startTime >= :todayStart then coalesce(a.stepsCount, 0) else 0 end), 0))
            from Activity a
            where a.userId = :userId
            """)
    StatsTotals totals(@Param("userId") String userId,
                       @Param("todayStart") LocalDateTime todayStart,
                       @Param("weekStart") LocalDateTime weekStart);

    @Query("""
            select new com.fitness.activityservice.repository.TypeBreakdownRow(
                a.type, count(a), coalesce(sum(a.caloriesBurned), 0), coalesce(sum(a.durationMinutes), 0))
            from Activity a
            where a.userId = :userId
            group by a.type
            order by count(a) desc
            """)
    List<TypeBreakdownRow> breakdownByType(@Param("userId") String userId);

    @Query("""
            select new com.fitness.activityservice.repository.DailyCalories(
                cast(a.startTime as LocalDate), coalesce(sum(a.caloriesBurned), 0))
            from Activity a
            where a.userId = :userId and a.startTime >= :from and a.startTime < :to
            group by cast(a.startTime as LocalDate)
            """)
    List<DailyCalories> dailyCalories(@Param("userId") String userId,
                                      @Param("from") LocalDateTime from,
                                      @Param("to") LocalDateTime to);

    @Query("select distinct cast(a.startTime as LocalDate) from Activity a where a.userId = :userId")
    List<LocalDate> findDistinctTrainingDays(@Param("userId") String userId);

    /**
     * Streams rows for the CSV export instead of loading them into a list.
     *
     * <p>MySQL's driver buffers a whole result set in memory unless the fetch size is
     * {@code Integer.MIN_VALUE}, its signal for row-by-row streaming. The read-only hint stops
     * Hibernate keeping a snapshot of each entity for dirty checking. The caller must consume
     * the stream inside a transaction and close it.
     */
    @QueryHints({
            @QueryHint(name = HibernateHints.HINT_FETCH_SIZE, value = "" + Integer.MIN_VALUE),
            @QueryHint(name = HibernateHints.HINT_READ_ONLY, value = "true")
    })
    @Query("select a from Activity a where a.userId = :userId order by a.startTime desc")
    Stream<Activity> streamAllByUserId(@Param("userId") String userId);
}
