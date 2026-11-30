package com.tracer.tracking_service.client;

import com.tracer.tracking_service.dto.UserContactDto;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Hydrates driver and employee contact cards ({@code fullName}, {@code phone}, {@code email}, {@code photoUrl})
 * from {@code user-service} using an OAuth2 {@code client_credentials} token.
 */
@Slf4j
@Component
public class UserContactClient {

    private final RestClient restClient;
    private final OAuth2AuthorizedClientManager authorizedClientManager;
    private final String clientRegistrationId;

    public UserContactClient(
            RestClient.Builder restClientBuilder,
            OAuth2AuthorizedClientManager authorizedClientManager,
            @Value("${tracer.tracking.user-service.base-url:http://localhost:8081/user-service}") String baseUrl,
            @Value("${tracer.tracking.oauth2.client-registration-id:tracking-service}") String clientRegistrationId
    ) {
        this.restClient = restClientBuilder.baseUrl(baseUrl).build();
        this.authorizedClientManager = authorizedClientManager;
        this.clientRegistrationId = clientRegistrationId;
    }

    public Map<UUID, UserContactDto> fetchContactsByIds(Collection<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        List<UUID> distinctIds = userIds.stream().distinct().toList();
        try {
            String token = obtainAccessToken();
            List<UserContactDto> results = restClient.post()
                    .uri("/users/batch")
                    .headers(h -> h.setBearerAuth(token))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("userIds", distinctIds))
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {
                    });
            if (results == null) {
                return Map.of();
            }
            Map<UUID, UserContactDto> map = new LinkedHashMap<>();
            for (UserContactDto dto : results) {
                if (dto.getUserId() != null) {
                    map.put(dto.getUserId(), dto);
                }
            }
            return map;
        } catch (Exception ex) {
            log.warn("Could not hydrate user contacts from user-service (count={}): {}",
                    distinctIds.size(), ex.getMessage());
            return Map.of();
        }
    }

    private String obtainAccessToken() {
        OAuth2AuthorizeRequest request = OAuth2AuthorizeRequest
                .withClientRegistrationId(clientRegistrationId)
                .principal("tracking-service")
                .build();
        OAuth2AuthorizedClient client = authorizedClientManager.authorize(request);
        if (client == null || client.getAccessToken() == null) {
            throw new IllegalStateException(
                    "Unable to obtain client_credentials token for: " + clientRegistrationId);
        }
        return client.getAccessToken().getTokenValue();
    }
}
