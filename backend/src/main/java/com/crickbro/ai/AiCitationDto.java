package com.crickbro.ai;

public record AiCitationDto(
        String dataSource,
        String entityType,
        String entityName,
        Integer sampleSize,
        String coverageNote
) {
}
