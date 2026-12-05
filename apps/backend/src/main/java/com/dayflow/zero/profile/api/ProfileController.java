package com.dayflow.zero.profile.api;

import com.dayflow.zero.profile.application.ProfileService;
import com.dayflow.zero.profile.domain.LocalProfile;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.time.Instant;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/profile")
public class ProfileController {

    public record ProfileResponse(
            String id,
            String displayName,
            String email,
            boolean hasAvatar,
            String avatarMimeType,
            String preferredLanguage,
            String timezone,
            Instant createdAt,
            Instant updatedAt
    ) {
        static ProfileResponse from(LocalProfile p) {
            return new ProfileResponse(
                    p.id(),
                    p.displayName(),
                    p.email(),
                    p.hasAvatar(),
                    p.avatarMimeType(),
                    p.preferredLanguage(),
                    p.timezone(),
                    p.createdAt(),
                    p.updatedAt()
            );
        }
    }

    private final ProfileService profileService;

    public ProfileController(ProfileService profileService) {
        this.profileService = profileService;
    }

    @GetMapping
    public ProfileResponse getProfile() {
        return ProfileResponse.from(profileService.getOrCreateProfile());
    }

    @PatchMapping
    public ProfileResponse patchProfile(@RequestBody JsonNode body) {
        String displayName = body.has("displayName") && !body.get("displayName").isNull()
                ? body.get("displayName").asText()
                : null;
        boolean emailProvided = body.has("email");
        String email = emailProvided && !body.get("email").isNull()
                ? body.get("email").asText()
                : null;
        String preferredLanguage = body.has("preferredLanguage") && !body.get("preferredLanguage").isNull()
                ? body.get("preferredLanguage").asText()
                : null;
        String timezone = body.has("timezone") && !body.get("timezone").isNull()
                ? body.get("timezone").asText()
                : null;

        LocalProfile updated = profileService.updateProfile(
                new ProfileService.ProfileUpdateCommand(
                        displayName,
                        emailProvided,
                        email,
                        preferredLanguage,
                        timezone));
        return ProfileResponse.from(updated);
    }

    @PostMapping(value = "/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ProfileResponse uploadAvatar(@RequestParam("file") MultipartFile file) throws IOException {
        LocalProfile updated = profileService.uploadAvatar(file.getBytes(), file.getContentType());
        return ProfileResponse.from(updated);
    }

    @GetMapping("/avatar")
    public ResponseEntity<byte[]> getAvatar() {
        var payload = profileService.getAvatar();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(payload.mimeType()))
                .cacheControl(CacheControl.noStore())
                .body(payload.bytes());
    }

    @DeleteMapping("/avatar")
    public ProfileResponse removeAvatar() {
        return ProfileResponse.from(profileService.removeAvatar());
    }
}
