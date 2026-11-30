package com.project.bluemoon.config;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.ProblemDetail;

import java.net.URI;
import java.util.Map;

@Configuration
public class AppConfig {

    /**
     * Mixin cho Jackson 2 khi SecurityConfig tự serialize ProblemDetail:
     * ẩn field {@code type} mặc định và trải phẳng {@code properties} (code, errorCode, timestamp) ra cấp gốc JSON.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(value = {"type"})
    public abstract static class ProblemDetailMixin {
        @JsonIgnore
        public abstract URI getType();

        @JsonAnyGetter
        public abstract Map<String, Object> getProperties();
    }

    @Bean
    public ObjectMapper objectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        mapper.addMixIn(ProblemDetail.class, ProblemDetailMixin.class);
        return mapper;
    }
}
