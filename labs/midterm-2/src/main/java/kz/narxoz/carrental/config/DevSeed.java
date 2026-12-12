package kz.narxoz.carrental.config;

import kz.narxoz.carrental.domain.Role;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Dev only: one demo account per role, created once. They are rows in app_user, with BCrypt hashes. */
@Component
@Profile("dev")
public class DevSeed implements ApplicationRunner {

    private final UserService users;

    public DevSeed(UserService users) {
        this.users = users;
    }

    @Override
    public void run(ApplicationArguments args) {
        users.seed("admin", "admin@carrental.local", "admin-dev", "Alice Admin", Role.ADMIN);
        users.seed("manager", "manager@carrental.local", "manager-dev", "Mark Manager", Role.MANAGER);
        users.seed("user", "user@carrental.local", "user-dev", "Ulan Customer", Role.USER);
    }
}
