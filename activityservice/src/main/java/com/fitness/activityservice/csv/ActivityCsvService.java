package com.fitness.activityservice.csv;

import com.fitness.activityservice.client.UserProfile;
import com.fitness.activityservice.client.UserProfileClient;
import com.fitness.activityservice.dto.ActivityRequest;
import com.fitness.activityservice.dto.Responses.ImportReport;
import com.fitness.activityservice.dto.Responses.ImportReport.RowError;
import com.fitness.activityservice.model.Activity;
import com.fitness.activityservice.model.ActivityType;
import com.fitness.activityservice.repository.ActivityKey;
import com.fitness.activityservice.repository.ActivityRepository;
import com.fitness.activityservice.service.SessionMetricsCalculator;
import com.fitness.activityservice.validation.OnCreate;
import com.fitness.common.error.BusinessRuleException;
import com.fitness.common.logging.LogExecutionTime;
import jakarta.persistence.EntityManager;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * CSV export and import - the Java I/O part of the service.
 *
 * <h2>Export: constant memory</h2>
 * Rows are streamed from MySQL ({@link ActivityRepository#streamAllByUserId}), written through
 * a {@link BufferedWriter} and detached from the persistence context one by one. A user with
 * fifty thousand sessions costs the same heap as one with fifty: nothing is collected into a
 * list, and the first bytes reach the client before the last row has been read. Exercise sets
 * are deliberately not exported: reading the lazy collection per row would add one query per
 * session to the stream (N+1).
 *
 * <h2>Import: validate everything, then write in batches</h2>
 * Each row is converted into the same {@link ActivityRequest} the JSON API accepts and checked
 * with the same Bean Validation rules - here called programmatically through
 * {@link Validator}, since there is no {@code @Valid} to trigger it. Bad rows are reported
 * with their line number instead of failing the whole file. Valid rows are inserted with
 * {@code saveAll}; with UUID ids and {@code hibernate.jdbc.batch_size} set, Hibernate sends
 * them as JDBC batches rather than one round trip per row.
 */
@Service
@LogExecutionTime(thresholdMillis = 2000)
public class ActivityCsvService {

    private static final Logger log = LoggerFactory.getLogger(ActivityCsvService.class);

    public static final int MAX_ROWS = 5_000;
    static final List<String> EXPORT_HEADER = List.of("id", "type", "startTime", "durationMinutes",
            "caloriesBurned", "calorieMethod", "intensity", "averageHeartRate", "distanceKm", "stepsCount");
    private static final Set<String> REQUIRED_COLUMNS = Set.of("type", "starttime", "durationminutes");

    private final ActivityRepository activities;
    private final UserProfileClient profiles;
    private final SessionMetricsCalculator metrics;
    private final Validator validator;
    private final EntityManager entityManager;
    private final TransactionTemplate writeTransaction;
    private final TransactionTemplate readTransaction;

    public ActivityCsvService(ActivityRepository activities, UserProfileClient profiles,
                              SessionMetricsCalculator metrics, Validator validator, EntityManager entityManager,
                              PlatformTransactionManager transactionManager) {
        this.activities = activities;
        this.profiles = profiles;
        this.metrics = metrics;
        this.validator = validator;
        this.entityManager = entityManager;
        this.writeTransaction = new TransactionTemplate(transactionManager);
        this.readTransaction = new TransactionTemplate(transactionManager);
        this.readTransaction.setReadOnly(true);
    }

    // ------------------------------------------------------------------ export

    /**
     * Writes every session of the user to {@code out}. The stream must be consumed inside a
     * transaction - the database cursor lives only as long as it - and closed, which
     * try-with-resources guarantees even when the client disconnects halfway.
     *
     * <p>{@code out} belongs to the servlet container, so it is flushed but not closed here:
     * you close only what you opened.
     */
    public void export(String userId, OutputStream out) {
        readTransaction.executeWithoutResult(status -> {
            Writer writer = new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));
            try (Stream<Activity> rows = activities.streamAllByUserId(userId)) {
                writer.write(String.join(",", EXPORT_HEADER));
                writer.write("\r\n"); // RFC 4180 line ending
                rows.forEach(activity -> {
                    writeRow(writer, activity);
                    entityManager.detach(activity); // keep the persistence context from growing
                });
                writer.flush();
            } catch (IOException e) {
                throw new UncheckedIOException("CSV export failed for user " + userId, e);
            }
        });
    }

    private static void writeRow(Writer writer, Activity a) {
        try {
            writer.write(Csv.line(a.getId(), a.getType(), a.getStartTime(), a.getDurationMinutes(),
                    a.getCaloriesBurned(), a.getCalorieMethod(), a.getIntensity(), a.getAverageHeartRate(),
                    a.getDistanceKm(), a.getStepsCount()));
            writer.write("\r\n");
        } catch (IOException e) {
            // Lambdas cannot throw checked exceptions; wrap, and unwrap in the caller if needed.
            throw new UncheckedIOException(e);
        }
    }

    // ------------------------------------------------------------------ import

    public ImportReport importCsv(String userId, InputStream input) throws IOException {
        UserProfile profile = profiles.findOrUnknown(userId); // once per file, outside the transaction
        List<Activity> candidates = new ArrayList<>();
        List<RowError> rejected = new ArrayList<>();

        // try-with-resources closes the reader and, through it, the upload's input stream.
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String headerLine = reader.readLine();
            if (headerLine == null) {
                throw new BusinessRuleException("The file is empty");
            }
            Map<String, Integer> columns = indexColumns(stripBom(headerLine));

            String line;
            int lineNumber = 1;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                if (line.isBlank()) {
                    continue;
                }
                if (candidates.size() + rejected.size() >= MAX_ROWS) {
                    rejected.add(new RowError(lineNumber, "Row limit of " + MAX_ROWS + " reached; rest of file ignored"));
                    break;
                }
                parseRow(userId, line, lineNumber, columns, profile, candidates, rejected);
            }
        }

        int skipped = removeDuplicates(userId, candidates);
        writeTransaction.executeWithoutResult(status -> activities.saveAll(candidates));
        log.info("Imported {} sessions for {} ({} duplicates skipped, {} rows rejected)",
                candidates.size(), userId, skipped, rejected.size());
        return new ImportReport(candidates.size(), skipped, rejected);
    }

    private void parseRow(String userId, String line, int lineNumber, Map<String, Integer> columns,
                          UserProfile profile, List<Activity> candidates, List<RowError> rejected) {
        try {
            List<String> fields = Csv.parse(line);
            ActivityRequest request = new ActivityRequest(
                    ActivityType.valueOf(required(fields, columns, "type").toUpperCase(Locale.ROOT)),
                    Integer.valueOf(required(fields, columns, "durationminutes")),
                    integer(fields, columns, "caloriesburned"),
                    integer(fields, columns, "stepscount"),
                    integer(fields, columns, "averageheartrate"),
                    decimal(fields, columns, "distancekm"),
                    LocalDateTime.parse(required(fields, columns, "starttime")),
                    null,
                    null);

            // The same constraints as POST /api/activities, run explicitly.
            Set<ConstraintViolation<ActivityRequest>> violations = validator.validate(request, OnCreate.class);
            if (!violations.isEmpty()) {
                rejected.add(new RowError(lineNumber, violations.stream()
                        .map(v -> v.getPropertyPath() + ": " + v.getMessage())
                        .sorted()
                        .collect(Collectors.joining("; "))));
                return;
            }

            Activity activity = new Activity(userId, request.type(), request.duration(), request.startTime());
            activity.setStepsCount(request.stepsCount());
            activity.setAverageHeartRate(request.averageHeartRate());
            activity.setDistanceKm(request.distanceKm());
            metrics.apply(activity, request.caloriesBurned(), profile);
            candidates.add(activity);
        } catch (IllegalArgumentException | DateTimeParseException e) {
            // NumberFormatException is an IllegalArgumentException, as is an unknown enum name.
            rejected.add(new RowError(lineNumber, describe(e)));
        }
    }

    /**
     * Drops rows already stored, and repeats within the file, with a single query for the
     * file's date range - not one existence check per row.
     */
    private int removeDuplicates(String userId, List<Activity> candidates) {
        if (candidates.isEmpty()) {
            return 0;
        }
        LocalDateTime from = candidates.stream().map(Activity::getStartTime).min(Comparator.naturalOrder()).orElseThrow();
        LocalDateTime to = candidates.stream().map(Activity::getStartTime).max(Comparator.naturalOrder()).orElseThrow();
        Set<ActivityKey> seen = new HashSet<>(readTransaction.execute(status -> activities.findKeysBetween(userId, from, to)));

        int before = candidates.size();
        // Set.add is false when the key was already present: in the DB or earlier in the file.
        candidates.removeIf(activity -> !seen.add(new ActivityKey(activity.getType(), activity.getStartTime())));
        return before - candidates.size();
    }

    private static Map<String, Integer> indexColumns(String header) {
        List<String> names = Csv.parse(header);
        Map<String, Integer> index = new HashMap<>();
        for (int i = 0; i < names.size(); i++) {
            index.putIfAbsent(names.get(i).toLowerCase(Locale.ROOT), i);
        }
        Set<String> missing = new HashSet<>(REQUIRED_COLUMNS);
        missing.removeAll(index.keySet());
        if (!missing.isEmpty()) {
            throw new BusinessRuleException("Missing required column(s): " + missing.stream().sorted().toList()
                    + ". Expected at least type, startTime, durationMinutes.");
        }
        return index;
    }

    /** Excel prefixes UTF-8 files with a byte-order mark, which would corrupt the first column name. */
    private static String stripBom(String line) {
        return !line.isEmpty() && line.charAt(0) == '﻿' ? line.substring(1) : line;
    }

    private static String required(List<String> fields, Map<String, Integer> columns, String name) {
        String value = cell(fields, columns, name);
        if (value == null) {
            throw new IllegalArgumentException(name + " is required");
        }
        return value;
    }

    private static Integer integer(List<String> fields, Map<String, Integer> columns, String name) {
        String value = cell(fields, columns, name);
        return value == null ? null : Integer.valueOf(value);
    }

    private static Double decimal(List<String> fields, Map<String, Integer> columns, String name) {
        String value = cell(fields, columns, name);
        return value == null ? null : Double.valueOf(value);
    }

    private static String cell(List<String> fields, Map<String, Integer> columns, String name) {
        Integer index = columns.get(name);
        if (index == null || index >= fields.size() || fields.get(index).isBlank()) {
            return null;
        }
        return fields.get(index);
    }

    private static String describe(RuntimeException e) {
        return switch (e) {
            case NumberFormatException nfe -> "Not a number: " + nfe.getMessage();
            case DateTimeParseException dtpe -> "startTime must look like 2026-03-15T07:30:00";
            default -> e.getMessage();
        };
    }
}
