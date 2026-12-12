package kz.narxoz.carrental.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "rental_request")
public class RentalEntity {

    @Id
    private UUID id;

    @Column(name = "business_key", nullable = false, unique = true)
    private String businessKey;

    @Column(nullable = false)
    private String status;

    @Column(nullable = false)
    private String title;

    @Column(name = "created_at", insertable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "customer_id")
    private UUID customerId;

    protected RentalEntity() {
    }

    public RentalEntity(UUID id, String businessKey, String status, String title) {
        this(id, businessKey, status, title, null);
    }

    public RentalEntity(UUID id, String businessKey, String status, String title, UUID customerId) {
        this.id = id;
        this.businessKey = businessKey;
        this.status = status;
        this.title = title;
        this.customerId = customerId;
    }

    public UUID getId() {
        return id;
    }

    public String getBusinessKey() {
        return businessKey;
    }

    public String getStatus() {
        return status;
    }

    public String getTitle() {
        return title;
    }
}
