package kz.narxoz.carrental.domain;

import java.time.OffsetDateTime;
import java.util.UUID;

/** A rental request together with the username of the customer (null for old rows). */
public record RentalView(UUID id, String businessKey, RentalStatus status, String title,
                         String customer, OffsetDateTime createdAt) {
}
