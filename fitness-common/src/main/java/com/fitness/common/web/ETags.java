package com.fitness.common.web;

import com.fitness.common.error.PreconditionFailedException;

/**
 * Converts between a JPA {@code @Version} and an HTTP entity tag.
 *
 * <p>The pattern: {@code GET} returns {@code ETag: "3"}; the client sends it back as
 * {@code If-Match: "3"} on {@code PUT}; if the row has moved on to version 4 in between, the
 * update is refused with 412 instead of silently overwriting someone else's change.
 */
public final class ETags {

    private ETags() {
    }

    public static String of(long version) {
        return "\"" + version + "\"";
    }

    /**
     * Throws {@link PreconditionFailedException} unless {@code ifMatch} is absent, {@code *},
     * or names {@code currentVersion}. An absent header means the client opted out of the
     * check (last write wins); that keeps simple clients working.
     *
     * <p>The version is a {@code Long}, not a {@code long}: JPA versions are wrapper types and
     * are null before the first flush. With a primitive parameter, passing a null version would
     * auto-unbox at the call site and throw {@code NullPointerException} even when the client
     * sent no {@code If-Match} at all. A null version is treated as 0, the first version.
     */
    public static void checkIfMatch(String ifMatch, Long currentVersion, String resource) {
        if (ifMatch == null || ifMatch.isBlank() || "*".equals(ifMatch.trim())) {
            return;
        }
        long current = currentVersion != null ? currentVersion : 0L;
        for (String candidate : ifMatch.split(",")) {
            String tag = candidate.trim();
            if (tag.startsWith("W/")) {
                tag = tag.substring(2);
            }
            if (tag.equals(of(current))) {
                return;
            }
        }
        throw new PreconditionFailedException(resource, current);
    }
}
