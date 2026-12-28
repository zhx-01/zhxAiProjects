package com.example.itdesk.rag.dto;

import jakarta.validation.constraints.*;

public record ChatRequest(@NotBlank @Size(max = 500) String question, @NotNull @Pattern(regexp = "vpn") String category) {}
