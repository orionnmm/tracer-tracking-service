package com.tracer.tracking_service.dto;

import lombok.Builder;
import lombok.Getter;

import java.util.UUID;

@Getter
@Builder
public class UserContactDto {
    private final UUID userId;
    private final String fullName;
    private final String email;
    private final String phone;
    private final String photoUrl;
    private final String employeeCode;
    private final String licenseNumber;
}
