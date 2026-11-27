package kz.narxoz.carrental.handler;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "agent")
        @NotBlank(message = "must not be blank")
        String username,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "agent-dev")
        @NotBlank(message = "must not be blank")
        String password) {

    /** A password must never reach a log line, even by accident. */
    @Override
    public String toString() {
        return "LoginRequest[username=" + username + ", password=***]";
    }
}
