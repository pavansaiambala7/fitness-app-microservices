package com.fitness.common.error;

import java.util.Map;

/** The addressed resource does not exist, or exists but belongs to someone else. */
public final class ResourceNotFoundException extends FitnessException {

    private final String resource;
    private final Object id;

    public ResourceNotFoundException(String resource, Object id) {
        super(ErrorCode.RESOURCE_NOT_FOUND, resource + " not found: " + id);
        this.resource = resource;
        this.id = id;
    }

    @Override
    public Map<String, Object> properties() {
        return Map.of("resource", resource, "id", String.valueOf(id));
    }
}
