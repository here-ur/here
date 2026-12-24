package ur.here.common.request;

import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/** 앱이 보낸 글자를 UUID로 바꾼다. UUID.fromString은 "1-1-1-1-1" 같은 짧은 글자도 받아서 형식을 먼저 확인한다 */
public final class UuidText {

    private static final Pattern FORMAT = Pattern.compile("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}");

    private UuidText() {
    }

    public static Optional<UUID> find(String text) {
        if (text == null || !FORMAT.matcher(text).matches()) {
            return Optional.empty();
        }
        return Optional.of(UUID.fromString(text));
    }
}
