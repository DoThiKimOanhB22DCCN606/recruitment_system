package com.rms.interview.exception;

import java.time.Instant;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(ApiException.class)
    ResponseEntity<Map<String, Object>> handleApi(ApiException exception) {
        return response(exception.status(), exception.code(), exception.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException exception) {
        String field = exception.getBindingResult().getFieldErrors().stream()
                .findFirst().map(error -> error.getField()).orElse("");
        String message = switch (field.replaceFirst("\\[.*$", "")) {
            case "applicationId" -> "Vui lòng chọn hồ sơ ứng tuyển.";
            case "interviewType" -> "Vui lòng chọn vòng phỏng vấn.";
            case "durationMinutes" -> "Thời lượng phỏng vấn phải từ 15 đến 480 phút.";
            case "slotIndex" -> "Vui lòng chọn một khung giờ có trong danh sách.";
            case "timeSlots" -> "Vui lòng nhập đủ ngày, giờ bắt đầu và giờ kết thúc cho từng khung. Chỉ được đề xuất tối đa 10 khung giờ.";
            case "interviewerIds", "interviewerEmails" -> "Vui lòng kiểm tra danh sách người phỏng vấn. Chỉ được chọn tối đa 10 người.";
            case "meetingUrl" -> "Đường dẫn phòng họp tối đa 500 ký tự.";
            case "location", "locationOrUrl" -> "Địa điểm hoặc liên kết phỏng vấn tối đa 500 ký tự.";
            case "notes" -> "Ghi chú tối đa 2.000 ký tự.";
            case "score" -> "Điểm đánh giá phải từ 1 đến 5.";
            case "feedback" -> "Vui lòng nhập nhận xét trong giới hạn 2.000 ký tự.";
            case "recommendation" -> "Vui lòng chọn kết luận phỏng vấn.";
            default -> "Thông tin gửi lên chưa hợp lệ. Vui lòng kiểm tra lại.";
        };
        return response(HttpStatus.BAD_REQUEST, "ERR_VALIDATION_FAILED", message);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<Map<String, Object>> handleIllegalArgument(IllegalArgumentException exception) {
        return response(HttpStatus.BAD_REQUEST, "ERR_VALIDATION_FAILED", "Thông tin gửi lên chưa hợp lệ. Vui lòng kiểm tra lại.");
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, Object>> handleInvalidBody(HttpMessageNotReadableException exception) {
        return response(HttpStatus.BAD_REQUEST, "ERR_VALIDATION_FAILED",
                "Dữ liệu phỏng vấn sai định dạng. Vui lòng kiểm tra lại ngày, giờ hoặc lựa chọn trong biểu mẫu.");
    }

    private ResponseEntity<Map<String, Object>> response(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status).body(Map.of(
                "code", code,
                "message", message,
                "timestamp", Instant.now().toString()));
    }

    public static final class ApiException extends RuntimeException {
        private final HttpStatus status;
        private final String code;

        public ApiException(HttpStatus status, String code, String message) {
            super(message);
            this.status = status;
            this.code = code;
        }

        public HttpStatus status() {
            return status;
        }

        public String code() {
            return code;
        }
    }
}
