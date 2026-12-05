package com.crickbro.config;

import com.crickbro.domain.MatchEngine;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class DomainConfig {

    @Bean
    public MatchEngine matchEngine() {
        return new MatchEngine();
    }
}
