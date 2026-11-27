package kz.narxoz.carrental.domain;

public interface NotificationPort {
    void statusChanged(RentalStatus newStatus);
}
