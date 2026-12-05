package com.davidramos1010.sistema_dental.dto;

import jakarta.validation.constraints.NotBlank;

public record GoogleLoginRequest(
        @NotBlank(message = "El token de Google es obligatorio")
        String credential
) {
}