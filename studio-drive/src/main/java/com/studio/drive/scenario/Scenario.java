package com.studio.drive.scenario;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.studio.drive.DriveError;
import com.studio.drive.DriveException;

/**
 * A versioned, data-only test: typed parameters, domain setup, ordered steps and cleanup.
 *
 * <p>There are no expressions, loops or conditionals. A step value is either a literal or a
 * reference to a declared parameter.
 */
public record Scenario(
        String name,
        String description,
        String requiredMode,
        String requiredClock,
        Map<String, ParamDecl> params,
        List<Step> setup,
        List<Step> steps,
        List<Step> cleanup,
        String sha256
) {
    public Scenario {
        params = Map.copyOf(params);
        setup = List.copyOf(setup);
        steps = List.copyOf(steps);
        cleanup = List.copyOf(cleanup);
    }

    /** The only scenario format version this build reads. */
    public static final int VERSION = 1;

    /** Validates supplied parameter values and fills in defaults. */
    public Map<String, Object> resolveParams(Map<String, ?> supplied) {
        Map<String, ?> given = supplied == null ? Map.of() : supplied;
        for (String name : given.keySet()) {
            if (!params.containsKey(name)) {
                throw new DriveException(DriveError.INVALID_PARAMETER,
                        "Scenario '" + this.name + "' declares no parameter '" + name + "'",
                        Map.of("parameter", name, "declared", List.copyOf(params.keySet())));
            }
        }
        Map<String, Object> resolved = new LinkedHashMap<>();
        for (ParamDecl decl : params.values()) {
            resolved.put(decl.name(), decl.resolve(given.get(decl.name())));
        }
        return resolved;
    }
}
