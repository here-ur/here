package ur.here.common.request;

import jakarta.servlet.http.HttpServletRequest;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;

/**
 * 요청 본문(JSON) 읽기. API마다 정한 크기와 시간을 넘으면 끝까지 읽지 않고 거절한다.
 * 크기는 Content-Length를 믿지 않고 읽으면서 센다. 한 번의 읽기가 멈춰 있는 시간은 server.tomcat.connection-timeout이 끊는다.
 */
@Component
@RequiredArgsConstructor
public class JsonBodyReader {

    /** 따로 정하지 않은 API의 크기와 시간 */
    public static final int SMALL_BODY_BYTES = 1024;
    public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(5);

    private static final Pattern JSON_CONTENT_TYPE = Pattern.compile("application/json(\\s*;.*)?", Pattern.CASE_INSENSITIVE);
    private static final int CHUNK_BYTES = 8192;

    private final JsonMapper jsonMapper;

    /** 작은 본문(1KB, 5초)을 읽는다 */
    public JsonNode readSmall(HttpServletRequest request) {
        return read(request, SMALL_BODY_BYTES, DEFAULT_TIMEOUT);
    }

    /** 본문을 maxBytes까지, timeout 안에 읽는다 */
    public JsonNode read(HttpServletRequest request, int maxBytes, Duration timeout) {
        String contentType = request.getContentType();
        if (contentType == null || !JSON_CONTENT_TYPE.matcher(contentType).matches()) {
            throw new BusinessException(ErrorCode.JSON_REQUIRED);
        }
        try {
            byte[] body = readBytes(request.getInputStream(), maxBytes, timeout);
            return parse(body);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.BODY_TIMEOUT, e);
        }
    }

    static byte[] readBytes(InputStream input, int maxBytes, Duration timeout) {
        long startedAt = System.nanoTime();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        byte[] chunk = new byte[CHUNK_BYTES];
        try {
            int read = input.read(chunk);
            while (read != -1) {
                body.write(chunk, 0, read);
                if (body.size() > maxBytes) {
                    throw new BusinessException(ErrorCode.BODY_TOO_LARGE);
                }
                long elapsedNanos = System.nanoTime() - startedAt;
                if (elapsedNanos > timeout.toNanos()) {
                    throw new BusinessException(ErrorCode.BODY_TIMEOUT);
                }
                read = input.read(chunk);
            }
            return body.toByteArray();
        } catch (IOException e) {
            // 본문이 오다 멈췄거나 앱이 연결을 끊었다
            throw new BusinessException(ErrorCode.BODY_TIMEOUT, e);
        }
    }

    private JsonNode parse(byte[] body) {
        try {
            // 깨진 글자를 다른 글자로 바꾸지 않고 거절한다
            String json = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(body)).toString();
            JsonNode node = jsonMapper.readTree(json);
            if (node.isMissingNode()) {
                throw new BusinessException(ErrorCode.INVALID_BODY);
            }
            return node;
        } catch (CharacterCodingException | JacksonException e) {
            throw new BusinessException(ErrorCode.INVALID_BODY, e);
        }
    }
}
