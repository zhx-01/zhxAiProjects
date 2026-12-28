package com.example.itdesk;

import java.util.EnumSet;
import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record TicketDraft(
        @NotBlank @Size(max = 80) String title,
        @NotNull Category category,
        @NotBlank @Size(max = 1200) String description,
        @NotNull @Size(max = 120) String device,
        @NotNull @Size(max = 240) String impact,
        @NotNull @Size(max = 160) String networkEnvironment,
        @NotNull @Size(max = 240) String errorMessage,
        @NotNull List<@NotNull MissingField> missingFields) {

    boolean hasConsistentMissingFields() {
        var expected = EnumSet.noneOf(MissingField.class);
        if (device.isBlank()) {
            expected.add(MissingField.DEVICE);
        }
        if (impact.isBlank()) {
            expected.add(MissingField.IMPACT);
        }
        if (networkEnvironment.isBlank()) {
            expected.add(MissingField.NETWORK_ENVIRONMENT);
        }
        if (errorMessage.isBlank()) {
            expected.add(MissingField.ERROR_MESSAGE);
        }
        return missingFields.size() == expected.size() && missingFields.containsAll(expected);
    }

    public enum Category {
        NETWORK, ACCOUNT, DEVICE, OTHER
    }

    public enum MissingField {
        DEVICE, IMPACT, NETWORK_ENVIRONMENT, ERROR_MESSAGE
    }
}
