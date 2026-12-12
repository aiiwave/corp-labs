package kz.narxoz.carrental.config;

import kz.narxoz.carrental.domain.Role;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Prod: the first ADMIN comes from the environment (CSS_ADMIN_PASSWORD). No password is in the code or the image. */
@Component
@Profile("prod")
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final UserService users;
    private final String password;

    public AdminBootstrap(UserService users, @Value("${app.bootstrap.admin-password:}") String password) {
        this.users = users;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (password.isBlank()) {
            log.info("CSS_ADMIN_PASSWORD is not set: no admin is created");
            return;
        }
        if (!users.hasRole(Role.ADMIN)) {
            users.seed("admin", "admin@carrental.local", password, "Administrator", Role.ADMIN);
        }
    }
}
