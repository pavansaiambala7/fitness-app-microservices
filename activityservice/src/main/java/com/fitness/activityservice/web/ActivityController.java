package com.fitness.activityservice.web;

import com.fitness.activityservice.csv.ActivityCsvService;
import com.fitness.activityservice.dto.ActivityFilter;
import com.fitness.activityservice.dto.ActivityRequest;
import com.fitness.activityservice.dto.Responses.ActivityResponse;
import com.fitness.activityservice.dto.Responses.ActivityStats;
import com.fitness.activityservice.dto.Responses.ExerciseResponse;
import com.fitness.activityservice.dto.Responses.ImportReport;
import com.fitness.activityservice.service.ActivityQueryService;
import com.fitness.activityservice.service.ActivityService;
import com.fitness.activityservice.service.ActivityStatsService;
import com.fitness.activityservice.validation.OnCreate;
import com.fitness.activityservice.validation.OnUpdate;
import com.fitness.common.error.BusinessRuleException;
import com.fitness.common.web.CurrentUser;
import com.fitness.common.web.ETags;
import com.fitness.common.web.PageResponse;
import com.fitness.common.web.UserContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.io.IOException;
import java.net.URI;
import java.util.List;

/**
 * Every endpoint is scoped to the authenticated caller, whose id comes from the validated
 * JWT via {@link CurrentUser} - never from a header the client could set.
 *
 * <p>Literal paths ({@code /stats}, {@code /export}) are declared alongside {@code /{id}};
 * Spring MVC ranks a literal match above a template match, so {@code /stats} is never
 * mistaken for an activity id.
 */
@RestController
@RequestMapping("/api/activities")
public class ActivityController {

    private static final MediaType TEXT_CSV = new MediaType("text", "csv");

    private final ActivityService commands;
    private final ActivityQueryService queries;
    private final ActivityStatsService stats;
    private final ActivityCsvService csv;

    public ActivityController(ActivityService commands, ActivityQueryService queries, ActivityStatsService stats,
                              ActivityCsvService csv) {
        this.commands = commands;
        this.queries = queries;
        this.stats = stats;
        this.csv = csv;
    }

    /** {@code @Validated(OnCreate.class)} selects the validation group: type and duration are mandatory. */
    @PostMapping
    public ResponseEntity<ActivityResponse> track(@CurrentUser UserContext user,
                                                  @Validated(OnCreate.class) @RequestBody ActivityRequest request) {
        ActivityResponse created = commands.track(user.userId(), request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).eTag(ETags.of(created.version())).body(created);
    }

    @GetMapping
    public PageResponse<ActivityResponse> list(
            @CurrentUser UserContext user,
            @Valid ActivityFilter filter,
            @RequestParam(defaultValue = "0") @Min(value = 0, message = "page must not be negative") int page,
            @RequestParam(defaultValue = "20") @Min(value = 1, message = "size must be at least 1")
            @Max(value = 100, message = "size must be at most 100") int size) {
        return queries.list(user.userId(), filter, page, size);
    }

    /** Polled by the dashboard; the ETag filter turns an unchanged result into a bodiless 304. */
    @GetMapping("/stats")
    public ActivityStats liveStats(@CurrentUser UserContext user) {
        return stats.liveStats(user.userId());
    }

    @GetMapping("/exercises")
    public List<ExerciseResponse> exercises() {
        return queries.exerciseCatalogue();
    }

    /**
     * Streams a CSV download. Returning {@link StreamingResponseBody} releases the request
     * thread at once; Spring MVC runs the lambda on its async executor and writes straight to
     * the response, so the file is never assembled in memory. The user id is read here, on the
     * request thread, because the lambda runs later on another thread.
     */
    @GetMapping(value = "/export", produces = "text/csv")
    public ResponseEntity<StreamingResponseBody> export(@CurrentUser UserContext user) {
        String userId = user.userId();
        StreamingResponseBody body = out -> csv.export(userId, out);
        return ResponseEntity.ok()
                .contentType(TEXT_CSV)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("activities.csv").build().toString())
                .body(body);
    }

    /** {@code multipart/form-data} upload with a part named {@code file}. */
    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImportReport importCsv(@CurrentUser UserContext user, @RequestPart("file") MultipartFile file)
            throws IOException {
        if (file.isEmpty()) {
            throw new BusinessRuleException("The uploaded file is empty");
        }
        return csv.importCsv(user.userId(), file.getInputStream());
    }

    @GetMapping("/{id}")
    public ResponseEntity<ActivityResponse> get(@CurrentUser UserContext user, @PathVariable String id) {
        ActivityResponse activity = queries.get(user.userId(), id);
        return ResponseEntity.ok().eTag(ETags.of(activity.version())).body(activity);
    }

    /** Partial update: {@code OnUpdate} makes type and duration optional. */
    @PutMapping("/{id}")
    public ResponseEntity<ActivityResponse> update(@CurrentUser UserContext user, @PathVariable String id,
                                                   @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
                                                   @Validated(OnUpdate.class) @RequestBody ActivityRequest request) {
        ActivityResponse updated = commands.update(user.userId(), id, request, ifMatch);
        return ResponseEntity.ok().eTag(ETags.of(updated.version())).body(updated);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@CurrentUser UserContext user, @PathVariable String id) {
        commands.delete(user.userId(), id);
        return ResponseEntity.noContent().build();
    }
}
