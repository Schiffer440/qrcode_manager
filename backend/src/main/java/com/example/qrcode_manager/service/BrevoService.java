package com.example.qrcode_manager.service;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

@Service
public class BrevoService {

    private final RestClient restClient;

    public BrevoService(RestClient brevoRestClient) {
        this.restClient = brevoRestClient;
    }

    public String sendTemplate(
            String recipient,
            long templateId,
            Map<String, Object> params
    ) {

        Map<String, Object> body = Map.of(
                "to", List.of(
                        Map.of("email", recipient)
                ),
                "templateId", templateId,
                "params", params
        );

        Map<?, ?> response = restClient.post()
                .uri("/smtp/email")
                .body(body)
                .retrieve()
                .body(Map.class);

        return response != null
                ? (String) response.get("messageId")
                : null;
    }
}
