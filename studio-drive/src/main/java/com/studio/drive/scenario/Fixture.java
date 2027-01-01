package com.studio.drive.scenario;

import java.util.List;

/**
 * A named set of domain setup operations and nothing else: no steps and no assertions.
 *
 * <p>Scenarios and interactive clients load the same fixture file, so a client can start from
 * known state without seeing the scenario it is meant to discover.
 */
public record Fixture(String name, String description, List<Step> ops, String sha256) {
}
