package ur.here.common.request;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

/**
 * @RequestBody로 받는 본문의 크기와 시간을 RequestBodyRule대로 제한한다(스프링에는 JSON 본문 크기 제한이 없다).
 * 크기는 Content-Length를 믿지 않고 읽으면서 센다. 한 번의 읽기가 멈춰 있는 시간은 server.tomcat.connection-timeout이 끊는다.
 */
@RestControllerAdvice
class RequestBodyLimitAdvice extends RequestBodyAdviceAdapter {

    private static final int CHUNK_BYTES = 8192;

    @Override
    public boolean supports(MethodParameter parameter, Type targetType,
            Class<? extends HttpMessageConverter<?>> converterType) {
        return true;
    }

    @Override
    public HttpInputMessage beforeBodyRead(HttpInputMessage message, MethodParameter parameter, Type targetType,
            Class<? extends HttpMessageConverter<?>> converterType) {
        RequestBodyRule rule = RequestBodyFailure.ruleOf(parameter);
        byte[] body = readBytes(message, rule);
        return new LimitedBody(message.getHeaders(), body);
    }

    /** 꼭 있어야 하는 본문이 비어 있으면 깨진 본문과 같이 답한다(헬스 체크처럼 본문이 없어도 되는 주소는 그대로 둔다) */
    @Override
    public Object handleEmptyBody(Object body, HttpInputMessage message, MethodParameter parameter, Type targetType,
            Class<? extends HttpMessageConverter<?>> converterType) {
        RequestBody requestBody = parameter.getParameterAnnotation(RequestBody.class);
        if (requestBody == null || !requestBody.required()) {
            return body;
        }
        RequestBodyRule rule = RequestBodyFailure.ruleOf(parameter);
        throw RequestBodyFailure.of(rule, rule.unreadable(), null);
    }

    private static byte[] readBytes(HttpInputMessage message, RequestBodyRule rule) {
        Duration timeout = Duration.ofSeconds(rule.timeoutSeconds());
        long startedAt = System.nanoTime();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        byte[] chunk = new byte[CHUNK_BYTES];
        try {
            InputStream input = message.getBody();
            int read = input.read(chunk);
            while (read != -1) {
                body.write(chunk, 0, read);
                if (body.size() > rule.maxBytes()) {
                    throw RequestBodyFailure.of(rule, rule.tooLarge(), null);
                }
                long elapsedNanos = System.nanoTime() - startedAt;
                if (elapsedNanos > timeout.toNanos()) {
                    throw RequestBodyFailure.of(rule, rule.timeout(), null);
                }
                read = input.read(chunk);
            }
            return body.toByteArray();
        } catch (IOException e) {
            // 본문이 오다 멈췄거나 앱이 연결을 끊었다
            throw RequestBodyFailure.of(rule, rule.timeout(), e);
        }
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
