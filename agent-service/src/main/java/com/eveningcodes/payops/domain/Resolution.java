package com.eveningcodes.payops.domain;

import java.util.List;

/** Output of the Resolver agent. */
public record Resolution(ResolutionAction action, List<String> steps, String customerMessage, double confidence) {

    public Resolution {
        steps = steps == null ? List.of() : List.copyOf(steps);
    }
}
