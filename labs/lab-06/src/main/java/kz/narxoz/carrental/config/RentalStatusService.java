package kz.narxoz.carrental.config;

import java.util.UUID;
import kz.narxoz.carrental.domain.DownstreamRejected;
import kz.narxoz.carrental.domain.DownstreamUnavailable;
import kz.narxoz.carrental.domain.InvalidTransition;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class RentalStatusService {

    private static final Logger log = LoggerFactory.getLogger(RentalStatusService.class);

    private final RentalJdbc rentals;
    private final Rule rules;
    private final NotificationPort notifications;
    private final TransactionTemplate tx;

    public RentalStatusService(RentalJdbc rentals, Rule rules, NotificationPort notifications,
                               PlatformTransactionManager transactionManager) {
        this.rentals = rentals;
        this.rules = rules;
        this.notifications = notifications;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public RentalStatus move(String businessKey, RentalStatus to) {
        Rental moved = tx.execute(status -> {
            Rental current = rentals.findByBusinessKey(businessKey)
                    .orElseThrow(() -> new RentalNotFound(businessKey));
            return change(current, to);
        });
        notifyAfterCommit(moved);
        return moved.status();
    }

    @PreAuthorize("hasRole('MANAGER')")
    public Rental approve(UUID id, String actor) {
        Rental approved = tx.execute(status -> {
            Rental current = rentals.findById(id).orElseThrow(() -> new RentalNotFound(id.toString()));
            return change(current, RentalStatus.APPROVED);
        });
        log.info("rental request {} approved by {}", id, actor);
        notifyAfterCommit(approved);
        return approved;
    }

    private Rental change(Rental current, RentalStatus to) {
        rules.check(current.status(), to);
        int updated = rentals.updateStatusIfCurrent(current.id(), current.status(), to);
        if (updated != 1) {
            throw new InvalidTransition("rental request changed while moving it to " + to);
        }
        return new Rental(current.id(), current.businessKey(), to, current.title());
    }

    private void notifyAfterCommit(Rental moved) {
        try {
            notifications.statusChanged(moved.id(), moved.status());
        } catch (DownstreamUnavailable | DownstreamRejected ex) {
            log.warn("notifier failed, rental {} stays {}: {}", moved.id(), moved.status(), ex.getMessage());
        }
    }
}
