package gravit.code.global.exception.handler;

import gravit.code.global.exception.domain.ErrorCode;
import gravit.code.global.exception.domain.ErrorResponse;
import gravit.code.global.exception.domain.RestApiException;
import gravit.code.user.exception.AccountSoftDeletedException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import lombok.extern.log4j.Log4j2;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.View;

import java.util.ArrayList;
import java.util.List;

import static gravit.code.global.exception.domain.CustomErrorCode.DATABASE_EXCEPTION;
import static gravit.code.global.exception.domain.CustomErrorCode.INTERNAL_SERVER_ERROR;
import static gravit.code.global.exception.domain.CustomErrorCode.INVALID_PARAMS;
import static org.springframework.http.HttpStatus.LOCKED;

@Log4j2
@RestControllerAdvice
public class GlobalExceptionHandler {

    private final View error;

    public GlobalExceptionHandler(View error) {
        this.error = error;
    }

    @ExceptionHandler(RestApiException.class)
    public ResponseEntity<ErrorResponse<String>> handleRestApiException(RestApiException e){

        ErrorCode errorCode = e.getErrorCode();

        return handleExceptionInternal(errorCode);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse<List<String>>> handleValidException(MethodArgumentNotValidException e) {
        BindingResult result = e.getBindingResult();
        List<String> errorMessages = new ArrayList<>();

        log.error("@Valid Exception occur with below parameter");
        for (FieldError error : result.getFieldErrors()) {
            String errorMessage = "[ " + error.getField() + " ]" +
                    "[ " + error.getDefaultMessage() + " ]" +
                    "[ " + error.getRejectedValue() + " ]";
            errorMessages.add(errorMessage);
        }

        return handleExceptionInternal(errorMessages);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ErrorResponse<List<String>>> handleConstraintViolationException(ConstraintViolationException e) {
        List<String> errorMessages = new ArrayList<>();

        log.error("@Validated Exception occur with below parameter");
        for (ConstraintViolation<?> violation : e.getConstraintViolations()) {
            String errorMessage = "[ " + extractLeafName(violation.getPropertyPath()) + " ]" +
                    "[ " + violation.getMessage() + " ]" +
                    "[ " + violation.getInvalidValue() + " ]";
            errorMessages.add(errorMessage);
        }

        return handleExceptionInternal(errorMessages);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse<String>> handleTypeMismatchException(MethodArgumentTypeMismatchException e) {
        ErrorCode errorCode = INVALID_PARAMS;

        log.error("MethodArgumentTypeMismatchException occur with: [ {} ][ {} ]", e.getName(), e.getValue());

        return handleExceptionInternal(errorCode);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse<String>> handleMessageNotReadableException(HttpMessageNotReadableException e) {
        ErrorCode errorCode = INVALID_PARAMS;

        log.warn("요청 본문을 읽을 수 없습니다 : {}", e.getMostSpecificCause().getClass().getSimpleName());

        return handleExceptionInternal(errorCode);
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<ErrorResponse<String>> handleDatabaseException(DataAccessException e){
        ErrorCode errorCode = DATABASE_EXCEPTION;

        log.error("DataAccessException occur with: {}", e.getMessage());

        return handleExceptionInternal(errorCode);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse<String>> handleException(Exception e){

        log.error("예외 발생 :", e);
        ErrorCode errorCode = INTERNAL_SERVER_ERROR;

        return handleExceptionInternal(errorCode);
    }

    @ExceptionHandler(AccountSoftDeletedException.class)
    public ResponseEntity<ErrorResponse<String>> handleSoftDeleted(AccountSoftDeletedException ex) {
        String errorCode = "USER_423";
        String message = ex.getProviderId();
        ErrorResponse<String> errorResponse = ErrorResponse.of(errorCode, message);
        HttpStatus status = LOCKED;
        return ResponseEntity.status(status).body(errorResponse);
    }

    private String extractLeafName(Path propertyPath) {
        String leafName = null;
        for (Path.Node node : propertyPath) {
            leafName = node.getName();
        }
        return leafName;
    }

    private ResponseEntity<ErrorResponse<String>> handleExceptionInternal(ErrorCode errorCode) {
        return ResponseEntity.status(errorCode.getHttpStatus())
                .body(makeErrorResponse(errorCode));
    }

    private ResponseEntity<ErrorResponse<List<String>>> handleExceptionInternal(List<String> message) {
        return ResponseEntity.status(INVALID_PARAMS.getHttpStatus())
                .body(makeErrorResponse(message));
    }

    private ErrorResponse<String> makeErrorResponse(ErrorCode errorCode){
        return ErrorResponse.of(errorCode.getCode(), errorCode.getMessage());
    }

    private ErrorResponse<List<String>> makeErrorResponse(List<String> message){
        return ErrorResponse.of(INVALID_PARAMS.getCode(), message);
    }
}
