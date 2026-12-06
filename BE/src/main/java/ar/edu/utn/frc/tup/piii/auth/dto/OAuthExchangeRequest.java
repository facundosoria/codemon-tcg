package ar.edu.utn.frc.tup.piii.auth.dto;

import jakarta.validation.constraints.NotBlank;

public record OAuthExchangeRequest(
        @NotBlank
        String code
) {}
