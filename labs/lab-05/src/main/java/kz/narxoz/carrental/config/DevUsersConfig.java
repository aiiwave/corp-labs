package kz.narxoz.carrental.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;

/** Dev-only users for the laptop. Prod does not ship them. Passwords are stored as BCrypt hashes. */
@Configuration
@Profile("dev")
public class DevUsersConfig {

    @Bean
    public UserDetailsService devUsers(PasswordEncoder encoder) {
        UserDetails agent = User.withUsername("agent")
                .password(encoder.encode("agent-dev"))
                .roles(SecurityConfig.JUNIOR)
                .build();
        UserDetails manager = User.withUsername("manager")
                .password(encoder.encode("manager-dev"))
                .roles(SecurityConfig.SENIOR)
                .build();
        return new InMemoryUserDetailsManager(agent, manager);
    }
}
