package com.dayflow.zero.profile.application;

import com.dayflow.zero.common.TimeAndIdConfiguration;
import com.dayflow.zero.profile.domain.LocalProfile;
import com.dayflow.zero.profile.infrastructure.AvatarStorageAdapter;
import com.dayflow.zero.profile.infrastructure.LocalProfileRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProfileService {

    private static final Logger log = LoggerFactory.getLogger(ProfileService.class);
    public static final String DEFAULT_DISPLAY_NAME = "Local User";

    public record ProfileUpdateCommand(
            String displayName,
            boolean emailProvided,
            String email,
            String preferredLanguage,
            String timezone
    ) {}

    private final LocalProfileRepository repository;
    private final AvatarStorageAdapter avatarStorage;
    private final Clock clock;

    public ProfileService(
            LocalProfileRepository repository,
            AvatarStorageAdapter avatarStorage,
            Clock clock) {
        this.repository = repository;
        this.avatarStorage = avatarStorage;
        this.clock = clock;
    }

    @Transactional
    public LocalProfile getOrCreateProfile() {
        return repository.findSingleton().orElseGet(this::createDefaultProfile);
    }

    @Transactional
    public LocalProfile updateProfile(ProfileUpdateCommand command) {
        LocalProfile current = getOrCreateProfile();
        Instant now = clock.instant();

        String nextDisplayName = command.displayName() != null ? command.displayName() : current.displayName();
        String nextEmail = command.emailProvided() ? command.email() : current.email();
        String nextLanguage = command.preferredLanguage() != null
                ? command.preferredLanguage()
                : current.preferredLanguage();
        String nextTimezone = command.timezone() != null ? command.timezone() : current.timezone();

        LocalProfile updated = new LocalProfile(
                current.id(),
                nextDisplayName,
                nextEmail,
                current.avatarFilename(),
                current.avatarMimeType(),
                nextLanguage,
                nextTimezone,
                current.createdAt(),
                now
        );
        repository.update(updated);
        log.info("Updated local profile (id={})", updated.id());
        return updated;
    }

    /**
     * Stores the avatar file outside the database transaction, then updates SQLite atomically.
     */
    public LocalProfile uploadAvatar(byte[] bytes, String contentType) {
        AvatarStorageAdapter.StoredAvatar stored = avatarStorage.store(bytes, contentType);
        String previousFilename = null;
        try {
            LocalProfile current = getOrCreateProfile();
            previousFilename = current.avatarFilename();
            LocalProfile updated = updateAvatarMetadata(current, stored.filename(), stored.mimeType());
            if (previousFilename != null && !previousFilename.equals(stored.filename())) {
                avatarStorage.deleteQuietly(previousFilename);
            }
            return updated;
        } catch (RuntimeException ex) {
            avatarStorage.deleteQuietly(stored.filename());
            throw ex;
        }
    }

    public record AvatarContent(byte[] bytes, String mimeType) {}

    public AvatarContent getAvatar() {
        LocalProfile current = getOrCreateProfile();
        AvatarStorageAdapter.AvatarPayload payload =
                avatarStorage.load(current.avatarFilename(), current.avatarMimeType());
        return new AvatarContent(payload.bytes(), payload.mimeType());
    }

    public LocalProfile removeAvatar() {
        LocalProfile current = getOrCreateProfile();
        String previousFilename = current.avatarFilename();
        LocalProfile updated = updateAvatarMetadata(current, null, null);
        if (previousFilename != null) {
            avatarStorage.deleteQuietly(previousFilename);
        }
        return updated;
    }

    @Transactional
    protected LocalProfile updateAvatarMetadata(LocalProfile current, String filename, String mimeType) {
        LocalProfile updated = new LocalProfile(
                current.id(),
                current.displayName(),
                current.email(),
                filename,
                mimeType,
                current.preferredLanguage(),
                current.timezone(),
                current.createdAt(),
                clock.instant()
        );
        repository.update(updated);
        return updated;
    }

    private LocalProfile createDefaultProfile() {
        Instant now = clock.instant();
        String defaultZone = resolveSafeSystemTimezone();
        LocalProfile profile = new LocalProfile(
                TimeAndIdConfiguration.newEntityId(),
                DEFAULT_DISPLAY_NAME,
                null,
                null,
                null,
                "en",
                defaultZone,
                now,
                now
        );
        repository.insert(profile);
        log.info("Initialized default local profile (id={})", profile.id());
        return profile;
    }

    private static String resolveSafeSystemTimezone() {
        String systemZone = ZoneId.systemDefault().getId();
        return LocalProfile.isValidIanaTimezone(systemZone) ? systemZone : "UTC";
    }
}
