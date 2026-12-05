package com.workmitra.auth.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

public record CurrentAccountResponse(String id, String fullName, String email, String phone, String role,
        String accountStatus, @JsonInclude(JsonInclude.Include.NON_NULL) WorkerProfile workerProfile) {

    public record WorkerProfile(String city, String area, String verificationStatus) {}
}
