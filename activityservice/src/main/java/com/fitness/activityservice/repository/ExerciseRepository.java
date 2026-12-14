package com.fitness.activityservice.repository;

import com.fitness.activityservice.model.Exercise;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Transactional(readOnly = true)
public interface ExerciseRepository extends JpaRepository<Exercise, Long> {

    List<Exercise> findAll(Sort sort);
}
