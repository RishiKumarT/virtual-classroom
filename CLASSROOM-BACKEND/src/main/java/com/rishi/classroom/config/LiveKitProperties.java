package com.rishi.classroom.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
@Component
@Validated
@ConfigurationProperties(prefix = "livekit")
public class LiveKitProperties {

    private String url;

    private String apiUrl;
    
    @NotBlank(message = "Set LIVEKIT_API_KEY")
    private String apiKey;

    @NotBlank(message = "Set LIVEKIT_API_SECRET")
    private String apiSecret;

}