package com.crickbro.ai;

public record AiCitationDto(
        String dataSource,
        String entityType,
        String entityName,
        Integer sampleSize,
        String coverageNote,
        String modelSource,
        String modelVersion,
        String confidenceNote
) {
    public AiCitationDto(
            String dataSource,
            String entityType,
            String entityName,
            Integer sampleSize,
            String coverageNote
    ) {
        this(dataSource, entityType, entityName, sampleSize, coverageNote, null, null, null);
    }
}
