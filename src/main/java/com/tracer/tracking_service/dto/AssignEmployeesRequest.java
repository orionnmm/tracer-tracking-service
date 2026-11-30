package com.tracer.tracking_service.dto;

import jakarta.validation.constraints.NotEmpty;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class AssignEmployeesRequest {

    @NotEmpty(message = "employeeIds must not be empty")
    private List<UUID> employeeIds;
}
