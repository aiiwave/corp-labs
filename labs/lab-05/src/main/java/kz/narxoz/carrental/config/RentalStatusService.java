package kz.narxoz.carrental.config;

import java.util.UUID;
import kz.narxoz.carrental.domain.NotificationPort;
import kz.narxoz.carrental.domain.Rental;
import kz.narxoz.carrental.domain.RentalNotFound;
import kz.narxoz.carrental.domain.RentalStatus;
import kz.narxoz.carrental.domain.Rule;
import kz.narxoz.carrental.persistence.RentalJdbc;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RentalStatusService {

    private static final Logger log = LoggerFactory.getLogger(RentalStatusService.class);

    private final RentalJdbc rentals;
    private final Rule rules;
    private final NotificationPort notifications;

    public RentalStatusService(RentalJdbc rentals, Rule rules, NotificationPort notifications) {
        this.rentals = rentals;
        this.rules = rules;
        this.notifications = notifications;
    }

    @Transactional
    public RentalStatus move(String businessKey, RentalStatus to) {
        RentalStatus from = rentals.findStatus(businessKey)
                .orElseThrow(() -> new RentalNotFound(businessKey));
        rules.check(from, to);
        rentals.updateStatus(businessKey, to);
        notifications.statusChanged(to);
        return to;
    }

    /** The locked status change: REQUESTED to APPROVED. Same role as the URL rule. */
    @PreAuthorize("hasRole('MANAGER')")
    @Transactional
    public Rental approve(UUID id, String actor) {
        Rental current = rentals.findById(id).orElseThrow(() -> new RentalNotFound(id.toString()));
        rules.check(current.status(), RentalStatus.APPROVED);
        rentals.updateStatusById(id, RentalStatus.APPROVED);
        notifications.statusChanged(RentalStatus.APPROVED);
        log.info("rental request {} approved by {}", id, actor);
        return new Rental(current.id(), current.businessKey(), RentalStatus.APPROVED, current.title());
    }
}
