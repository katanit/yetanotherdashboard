package com.example.qadashboard.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Basic auth on everything when DASHBOARD_PASSWORD is set; wide open when it isn't (local use and demo).
 * /actuator/health is always open so Docker and load balancers can probe it.
 */
@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http, AppProperties props) throws Exception {
        // A JSON API used by its own same-origin UI with basic auth; there is no cookie session to forge.
        http.csrf(AbstractHttpConfigurer::disable);
        if (props.dashboard().password().isBlank()) {
            http.authorizeHttpRequests(a -> a.anyRequest().permitAll());
        } else {
            http.authorizeHttpRequests(a -> a
                            .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                            .anyRequest().authenticated())
                    .httpBasic(Customizer.withDefaults());
        }
        return http.build();
    }

    @Bean
    UserDetailsService users(AppProperties props) {
        if (props.dashboard().password().isBlank()) return new InMemoryUserDetailsManager();
        var encoder = PasswordEncoderFactories.createDelegatingPasswordEncoder();
        return new InMemoryUserDetailsManager(User.withUsername(props.dashboard().user())
                .password(encoder.encode(props.dashboard().password()))
                .roles("USER").build());
    }
}
