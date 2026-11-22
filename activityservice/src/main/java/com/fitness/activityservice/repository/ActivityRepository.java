package com.fitness.activityservice.repository;

import com.fitness.activityservice.model.Activity;
import com.fitness.activityservice.model.ActivityType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface ActivityRepository extends JpaRepository<Activity, String> {

    Page<Activity> findByUserIdOrderByStartTimeDesc(String userId, Pageable pageable);

    Optional<Activity> findByIdAndUserId(String id, String userId);

    List<Activity> findByUserIdAndStartTimeBetweenOrderByStartTimeDesc(
            String userId, LocalDateTime from, LocalDateTime to);

    /*
     * SUM() widens to Long on every supported dialect, so these are declared as
     * Long and narrowed in the service. Declaring them Integer relies on Spring
     * Data's numeric coercion and blows up on MySQL, which returns DECIMAL.
     */
    @Query("SELECT COALESCE(SUM(a.caloriesBurned), 0) FROM Activity a WHERE a.userId = :userId")
    Long sumCaloriesBurned(@Param("userId") String userId);

    @Query("SELECT COALESCE(SUM(a.duration), 0) FROM Activity a WHERE a.userId = :userId")
    Long sumDurationMinutes(@Param("userId") String userId);

    @Query("SELECT COUNT(a) FROM Activity a WHERE a.userId = :userId")
    Long countByUser(@Param("userId") String userId);

    @Query("SELECT COALESCE(SUM(a.caloriesBurned), 0) FROM Activity a "
            + "WHERE a.userId = :userId AND a.startTime >= :from AND a.startTime < :to")
    Long sumCaloriesBurnedBetween(@Param("userId") String userId,
                                  @Param("from") LocalDateTime from,
                                  @Param("to") LocalDateTime to);

    @Query("SELECT COALESCE(SUM(a.stepsCount), 0) FROM Activity a "
            + "WHERE a.userId = :userId AND a.startTime >= :from AND a.startTime < :to")
    Long sumStepsBetween(@Param("userId") String userId,
                         @Param("from") LocalDateTime from,
                         @Param("to") LocalDateTime to);

    /**
     * Distinct calendar days on which the user trained, newest first. The streak
     * is computed in the service by walking this list — doing it in SQL would
     * need dialect-specific window functions.
     */
    @Query("SELECT DISTINCT CAST(a.startTime AS date) FROM Activity a "
            + "WHERE a.userId = :userId ORDER BY CAST(a.startTime AS date) DESC")
    List<LocalDate> findDistinctTrainingDays(@Param("userId") String userId);

    @Query("SELECT a.type, COUNT(a), COALESCE(SUM(a.caloriesBurned), 0), COALESCE(SUM(a.duration), 0) "
            + "FROM Activity a WHERE a.userId = :userId GROUP BY a.type ORDER BY COUNT(a) DESC")
    List<Object[]> aggregateByType(@Param("userId") String userId);

    boolean existsByUserIdAndTypeAndStartTime(String userId, ActivityType type, LocalDateTime startTime);
}
