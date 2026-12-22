package ur.here.memory.controller.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;
import ur.here.memory.domain.dto.MemoryListResult;
import ur.here.memory.domain.dto.MemoryResult;

/**
 * GET /api/memories 응답.
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class MemoryListResponse {

    private final boolean enabled;
    private final boolean available;
    private final List<Memory> memories;

    public static MemoryListResponse from(MemoryListResult memoryList) {
        List<Memory> memories = memoryList.getMemories().stream().map(Memory::from).toList();
        return new MemoryListResponse(memoryList.isEnabled(), memoryList.isAvailable(), memories);
    }

    @Getter
    @EqualsAndHashCode
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public static final class Memory {

        private final UUID id;
        private final String status;
        private final Instant createdAt;
        private final Instant updatedAt;
        private final String summary;

        private static Memory from(MemoryResult memory) {
            String status = memory.getStatus().name().toLowerCase();
            return new Memory(memory.getId(), status, memory.getCreatedAt(), memory.getUpdatedAt(), memory.getSummary());
        }
    }
}
