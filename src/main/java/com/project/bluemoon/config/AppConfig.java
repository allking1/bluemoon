package com.project.bluemoon.config;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.ProblemDetail;

import java.net.URI;

@Configuration
public class AppConfig {

    @JsonIgnoreProperties(value = {"type"})
    public abstract static class ProblemDetailMixin {
        @JsonIgnore
        public abstract URI getType();
    }

    @Bean
    public ObjectMapper objectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.addMixIn(ProblemDetail.class, ProblemDetailMixin.class);
        return mapper;
    }
}
