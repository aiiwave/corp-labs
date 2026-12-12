package kz.narxoz.carrental.domain;

/** USER is a customer. MANAGER is staff. ADMIN only watches. */
public enum Role {
    USER,
    MANAGER,
    ADMIN;

    public boolean isStaff() {
        return this != USER;
    }
}
