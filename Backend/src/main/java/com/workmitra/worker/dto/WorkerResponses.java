package com.workmitra.worker.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.util.List;

public final class WorkerResponses {
    private WorkerResponses() {}

    public record Category(String categoryId, String name, String slug) {}

    public record Skill(String skillId, String name, Category category) {}

    public record Page<T>(List<T> items, Pagination pagination) {}

    public record Pagination(int page, int pageSize, long totalItems, long totalPages) {}

    public record PublicWorker(String workerId, String fullName, String bio, int experienceYears,
            BigDecimal rateAmount, String rateUnit, String currencyCode, String city, String area,
            String verificationStatus, List<Skill> skills,
            @JsonInclude(JsonInclude.Include.ALWAYS) BigDecimal rating) {}

    public record OwnerProfile(String workerId, String userId, String fullName, String bio, int experienceYears,
            BigDecimal rateAmount, String rateUnit, String currencyCode, String city, String area,
            BigDecimal latitude, BigDecimal longitude, BigDecimal serviceRadiusKm, String verificationStatus,
            List<String> skillIds, List<String> inactiveSkillIds) {}
}
