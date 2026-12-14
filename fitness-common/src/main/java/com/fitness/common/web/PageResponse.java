package com.fitness.common.web;

import org.springframework.data.domain.Page;

import java.util.List;
import java.util.function.Function;

/**
 * A page of results with a stable JSON shape.
 *
 * <p>Returning Spring Data's {@code PageImpl} directly serialises its internal structure
 * (pageable, sort, flags...), which Spring Data itself warns is not a stable contract. This
 * record is the contract instead. It is generic: {@code PageResponse<ActivityResponse>},
 * {@code PageResponse<UserSummary>} and so on share one implementation.
 */
public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    public PageResponse {
        content = List.copyOf(content);
    }

    public static <T> PageResponse<T> from(Page<T> page) {
        return new PageResponse<>(page.getContent(), page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages());
    }

    /** Maps the content while keeping the paging numbers - {@code page.map(mapper::toResponse)}. */
    public <R> PageResponse<R> map(Function<? super T, ? extends R> mapper) {
        List<R> mapped = content.stream().<R>map(mapper).toList();
        return new PageResponse<>(mapped, page, size, totalElements, totalPages);
    }
}
