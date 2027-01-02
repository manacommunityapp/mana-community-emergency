package com.manacommunity.emergency;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.scheduling.annotation.EnableScheduling;
import com.manacommunity.common.util.SecurityErrorWriter;

@SpringBootApplication
@EnableScheduling
@ComponentScan(basePackages = {
    "com.manacommunity.emergency",
    "com.manacommunity.common.security"
})
@EntityScan(basePackages = {
    "com.manacommunity.emergency.model",
    "com.manacommunity.emergency.legacy.entity",
    "com.manacommunity.common.model",
    "com.manacommunity.common.user.model"
})
@EnableJpaRepositories(basePackages = {
    "com.manacommunity.emergency.repository",
    "com.manacommunity.emergency.legacy.repository",
    "com.manacommunity.common.repository",
    "com.manacommunity.common.user.repository"
})
public class EmergencyApplication {

    @Bean
    public SecurityErrorWriter securityErrorWriter() {
        return new SecurityErrorWriter();
    }

    public static void main(String[] args) {
        SpringApplication.run(EmergencyApplication.class, args);
    }
}
