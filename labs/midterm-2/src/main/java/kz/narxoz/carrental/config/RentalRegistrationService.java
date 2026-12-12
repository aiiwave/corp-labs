package kz.narxoz.carrental.config;

import java.util.UUID;
import kz.narxoz.carrental.domain.DuplicateRental;
import kz.narxoz.carrental.domain.RentalId;
import kz.narxoz.carrental.domain.RentalStatus;
import kz.narxoz.carrental.persistence.RentalJdbc;
import kz.narxoz.carrental.persistence.RentalJpa;
import kz.narxoz.carrental.persistence.UserJdbc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RentalRegistrationService {

    private final RentalJpa rentals;
    private final RentalJdbc keys;
    private final UserJdbc users;

    public RentalRegistrationService(RentalJpa rentals, RentalJdbc keys, UserJdbc users) {
        this.rentals = rentals;
        this.keys = keys;
        this.users = users;
    }

    /**
     * A customer or staff member files a request. A blank business key gets the next RR-number.
     * The same key twice is a DuplicateRental (409): the UNIQUE constraint decides, not an if.
     */
    @Transactional
    public String registerFor(RentalId id, String businessKey, String title, String username) {
        requireText(title, "title");
        String key = businessKey == null || businessKey.isBlank() ? keys.nextBusinessKey() : businessKey.trim();
        UUID customer = users.findIdByUsername(username).orElse(null);
        try {
            rentals.insert(id.toUuid(), key, RentalStatus.REQUESTED.name(), title.trim(), customer);
        } catch (DataIntegrityViolationException ex) {
            throw new DuplicateRental(key);
        }
        return key;
    }

    @Transactional
    public void register(RentalId id, String businessKey, String title) {
        requireText(businessKey, "businessKey");
        requireText(title, "title");
        try {
            rentals.insert(id.toUuid(), businessKey, RentalStatus.REQUESTED.name(), title);
        } catch (DataIntegrityViolationException ex) {
            throw new DuplicateRental(businessKey);
        }
    }

    @Transactional
    public void insertTwice(String businessKey) {
        requireText(businessKey, "businessKey");
        rentals.insert(UUID.randomUUID(), businessKey, RentalStatus.REQUESTED.name(), "Toyota Camry, 3 days");
        try {
            rentals.insert(UUID.randomUUID(), businessKey, RentalStatus.REQUESTED.name(), "Toyota Camry again");
        } catch (DataIntegrityViolationException ex) {
            throw new DuplicateRental(businessKey);
        }
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be null or blank");
        }
    }
}
