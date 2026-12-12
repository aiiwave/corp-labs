package kz.narxoz.carrental.handler;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.util.UUID;
import kz.narxoz.carrental.domain.Rental;
import kz.narxoz.carrental.domain.RentalView;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record RentalResponse(
        UUID id,
        String businessKey,
        @Schema(example = "REQUESTED") String status,
        String title,
        @Schema(description = "Username of the customer who filed it") String customer,
        OffsetDateTime createdAt) {

    public static RentalResponse from(Rental rental) {
        return new RentalResponse(rental.id(), rental.businessKey(), rental.status().name(), rental.title(),
                null, null);
    }

    public static RentalResponse from(RentalView view) {
        return new RentalResponse(view.id(), view.businessKey(), view.status().name(), view.title(),
                view.customer(), view.createdAt());
    }
}
