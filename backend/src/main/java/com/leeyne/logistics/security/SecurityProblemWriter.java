package com.leeyne.logistics.security;


import com.leeyne.logistics.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

@Component
public class SecurityProblemWriter {
    private final MessageSource messageSource;
    private final ObjectMapper objectMapper;

    public SecurityProblemWriter(MessageSource messageSource, ObjectMapper objectMapper) {
        this.messageSource = messageSource;
        this.objectMapper = objectMapper;
    }

    public void write(HttpServletRequest request, HttpServletResponse response, HttpStatus status, ErrorCode code) throws IOException {
        Locale locale = request.getHeader("Accept-Language") == null ? Locale.SIMPLIFIED_CHINESE : request.getLocale();

        String message = messageSource.getMessage(code.name(), null, locale);

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, message);

        problem.setProperty("errorCode", code.name());

        // 设置真实HTTP状态、JSON类型和编码，再写入响应
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());

        objectMapper.writeValue(response.getOutputStream(), problem);
    }
}
