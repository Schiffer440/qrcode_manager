package com.example.qrcode_manager.dto;

import java.time.OffsetDateTime;
import java.util.Map;

public record ApiError(OffsetDateTime timestamp, int status, String error, String message, Map<String, String> validationErrors) {}
