package com.leeyne.logistics.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.context.MessageSource;

import java.util.Locale;
import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private final MessageSource messageSource;

    public GlobalExceptionHandler(MessageSource messageSource) {
        this.messageSource = messageSource;
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ProblemDetail> handleBusinessException(BusinessException ex, Locale locale) {

        ErrorCode errorCode = ex.getCode();

        HttpStatus status = switch (errorCode) {
            case INVALID_ARGUMENT,
                 WAREHOUSE_ID_INVALID,
                 PAGE_NUMBER_INVALID,
                 PAGE_SIZE_INVALID,
                 USER_ID_INVALID,
                 USER_WAREHOUSE_INVALID,
                 VEHICLE_ID_INVALID,
                 STORE_ID_INVALID,
                 STORE_RECEIVE_WINDOW_INVALID,
                 STORE_SERVICE_DURATION_EXCEEDS_WINDOW,
                 PASSWORD_OLD_INCORRECT,
                 PASSWORD_CONFIRM_MISMATCH,
                 PASSWORD_UNCHANGED,
                 PASSWORD_TOO_LONG,
                 TASK_RECEIVE_WINDOW_INVALID,
                 TASK_SERVICE_DURATION_INVALID,
                 TASK_ID_INVALID,
                 TASK_IMPORT_FILE_INVALID,
                 PLANNING_DUPLICATE_TASK,
                 PLANNING_DUPLICATE_VEHICLE,
                 PLANNING_DUPLICATE_DRIVER,
                 PLANNING_RETURN_TIME_INVALID,
                 PLANNING_TASK_WAREHOUSE_MISMATCH,
                 PLANNING_TASK_DATE_MISMATCH,
                 PLANNING_DEPARTURE_TIME_INVALID
                    -> HttpStatus.BAD_REQUEST;    // 400

            case WAREHOUSE_NOT_FOUND,
                 USER_NOT_FOUND,
                 VEHICLE_NOT_FOUND,
                 STORE_NOT_FOUND,
                 TASK_NOT_FOUND,
                 PLANNING_JOB_NOT_FOUND,
                 DISPATCH_BATCH_NOT_FOUND
                    -> HttpStatus.NOT_FOUND;   // 404

            case WAREHOUSE_LOCATION_DUPLICATE,
                 DATA_VERSION_CONFLICT,
                 USER_IDENTITY_CONFLICT,
                 WAREHOUSE_ADMIN_REQUIRED,
                 VEHICLE_PLATE_DUPLICATE,
                 STORE_LOCATION_DUPLICATE,
                 STORE_HAS_UNASSIGNED_TASKS,
                 WAREHOUSE_DISABLED,
                 STORE_DISABLED,
                 TASK_EXTERNAL_NO_DUPLICATE,
                 TASK_NOT_EDITABLE,
                 TASK_CANNOT_MARK_READY,
                 TASK_CANNOT_CANCEL,
                 TASK_CANNOT_DELETE,
                 PLANNING_TASK_NOT_READY,
                 PLANNING_VEHICLE_UNAVAILABLE,
                 PLANNING_DRIVER_UNAVAILABLE,
                 PLANNING_REQUEST_KEY_CONFLICT,
                 PLANNING_RESULT_NOT_READY,
                 PLANNING_NO_ROUTES_TO_ADOPT,
                 PLANNING_RESOURCE_TIME_CONFLICT,
                 PLANNING_RESULT_INVALID,
                 PLANNING_BATCH_NUMBER_CONFLICT
                    -> HttpStatus.CONFLICT;    // 409

            case AUTHENTICATION_REQUIRED, LOGIN_FAILED -> HttpStatus.UNAUTHORIZED;      // 401

            case ACCESS_DENIED, CSRF_INVALID -> HttpStatus.FORBIDDEN;

            case PLANNING_ROAD_DATA_UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
        };

        String message = messageSource.getMessage(errorCode.name(), null, locale);

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, message);
        problem.setProperty("errorCode", errorCode.name());

        return  ResponseEntity.status(status).body(problem);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleValidation(MethodArgumentNotValidException e, Locale locale) {

        Map<String, String> errors = new LinkedHashMap<>();

        e.getBindingResult().getFieldErrors().forEach(
                err -> errors.putIfAbsent(
                        err.getField(),
                        err.getDefaultMessage() == null ? "参数不合法" : err.getDefaultMessage()
                ));

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST,
                messageSource.getMessage("validation.failed", null, locale)
        );

        problem.setProperty("errorCode", ErrorCode.INVALID_ARGUMENT.name());
        problem.setProperty("errors", errors);

        return ResponseEntity.badRequest().body(problem);
    }
}