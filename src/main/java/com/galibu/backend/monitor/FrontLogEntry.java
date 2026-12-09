package com.galibu.backend.monitor;

import jakarta.validation.constraints.Size;
import java.util.Map;

/** Entrada que envían las apps Android al endpoint público /api/front-logs. */
public record FrontLogEntry(
    Long at,
    @Size(max = 16) String level,
    @Size(max = 30) String app,
    @Size(max = 80) String tag,
    @Size(max = 4000) String message,
    @Size(max = 128) String requestId,
    @Size(max = 80) String userId,
    @Size(max = 30) String role,
    @Size(max = 120) String device,
    @Size(max = 40) String version,
    @Size(max = 120) String screen,
    @Size(max = 120) String event,
    @Size(max = 20) Map<String, Object> metadata
) {
}
