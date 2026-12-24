package ur.here.common.request;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;
import lombok.RequiredArgsConstructor;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

/** @RequestBody로 받는 본문의 크기와 시간을 제한한다(스프링에는 JSON 본문 크기 제한이 없다) */
@RestControllerAdvice
public class RequestBodyLimitAdvice extends RequestBodyAdviceAdapter {

    static final int MAX_BODY_BYTES = 16 * 1024;

    @Override
    public boolean supports(MethodParameter parameter, Type targetType,
            Class<? extends HttpMessageConverter<?>> converterType) {
        return true;
    }

    @Override
    public HttpInputMessage beforeBodyRead(HttpInputMessage message, MethodParameter parameter, Type targetType,
            Class<? extends HttpMessageConverter<?>> converterType) throws IOException {
        byte[] body = JsonBodyReader.readBytes(message.getBody(), MAX_BODY_BYTES, JsonBodyReader.DEFAULT_TIMEOUT);
        return new LimitedBody(message.getHeaders(), body);
    }

    @RequiredArgsConstructor
    private static final class LimitedBody implements HttpInputMessage {

        private final HttpHeaders headers;
        private final byte[] body;

        @Override
        public InputStream getBody() {
            return new ByteArrayInputStream(body);
        }

        @Override
        public HttpHeaders getHeaders() {
            return headers;
        }
    }
}
