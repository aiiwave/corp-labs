package kz.narxoz.carrental.persistence;

import kz.narxoz.carrental.domain.AppUser;

/** The user plus the stored BCrypt hash. Only the login path sees this. */
public record UserCredentials(AppUser user, String passwordHash) {

    @Override
    public String toString() {
        return "UserCredentials[username=" + user.username() + "]";
    }
}
