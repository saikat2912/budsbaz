package com.budsbaz.auth;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.budsbaz.auth.AuthService.SignInResult;
import com.budsbaz.compliance.Consent;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Phone sign-in endpoints (screens S-03 and S-04). */
@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

    private final AuthService auth;

    AuthController(AuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/otp/request")
    @ResponseStatus(HttpStatus.ACCEPTED)
    OtpRequestResponse requestOtp(@Valid @RequestBody OtpRequest request) {
        return new OtpRequestResponse(auth.requestOtp(request.phone(), request.deviceId()));
    }

    @PostMapping("/otp/verify")
    TokenResponse verify(@Valid @RequestBody VerifyRequest request) {
        List<Consent> consents = request.consents() == null ? List.of()
                : request.consents().stream()
                        .map(c -> new Consent(c.type(), c.documentVersion(), c.language()))
                        .toList();
        return TokenResponse.from(auth.verify(request.phone(), request.code(), request.providerToken(),
                request.deviceId(), request.platform(), consents));
    }

    @PostMapping("/token/refresh")
    TokenResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return TokenResponse.from(auth.refresh(request.refreshToken()));
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody RefreshRequest request) {
        auth.logout(UUID.fromString(jwt.getSubject()), request.refreshToken());
    }

    record OtpRequest(@NotBlank String phone, @NotBlank @Size(max = 100) String deviceId) {
    }

    record OtpRequestResponse(boolean serverSendsCode) {
    }

    record ConsentDto(@NotBlank String type, @NotBlank String documentVersion, @NotBlank String language) {
    }

    record VerifyRequest(String phone,
                         String code,
                         String providerToken,
                         @NotBlank @Size(max = 100) String deviceId,
                         @Size(max = 20) String platform,
                         List<@Valid ConsentDto> consents) {
    }

    record RefreshRequest(@NotBlank String refreshToken) {
    }

    record TokenResponse(String tokenType, String accessToken, long expiresIn, String refreshToken,
                         long refreshExpiresIn, UUID userId, boolean newUser) {

        static TokenResponse from(SignInResult result) {
            return new TokenResponse("Bearer", result.tokens().accessToken(), result.tokens().accessExpiresInSeconds(),
                    result.tokens().refreshToken(), result.tokens().refreshExpiresInSeconds(),
                    result.userId(), result.newUser());
        }
    }
}
