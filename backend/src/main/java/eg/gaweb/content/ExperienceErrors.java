package eg.gaweb.content;

import java.util.*;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice(assignableTypes={Topics.class,Questions.class,Curriculum.class})
class ExperienceErrors {
    @ExceptionHandler(org.springframework.dao.DataAccessException.class)
    ResponseEntity<Problem> storage() {
        return ResponseEntity.internalServerError().body(new Problem("STORAGE_ERROR",List.of()));
    }

    record Problem(String code,List<String> fields) {}

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Problem> status(ResponseStatusException ex) {
        String code=switch(ex.getStatusCode().value()) {
            case 403 -> "ACCESS_DENIED";
            case 404 -> "NOT_FOUND";
            case 409 -> "VERSION_CONFLICT";
            default -> "INVALID_QUESTION";
        };
        if (ex.getReason()!=null && ex.getReason().matches("[A-Z_]{1,60}")) code=ex.getReason();
        return ResponseEntity.status(ex.getStatusCode()).body(new Problem(code,List.of()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Problem> fields(MethodArgumentNotValidException ex) {
        return ResponseEntity.badRequest().body(new Problem("VALIDATION_FAILED",
            ex.getFieldErrors().stream().map(e->e.getField()).distinct().toList()));
    }

    @ExceptionHandler({org.springframework.http.converter.HttpMessageNotReadableException.class,
        org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,
        org.springframework.web.method.annotation.HandlerMethodValidationException.class,
        jakarta.validation.ConstraintViolationException.class,
        org.springframework.web.bind.MissingServletRequestParameterException.class})
    ResponseEntity<Problem> invalid() {
        return ResponseEntity.badRequest().body(new Problem("INVALID_REQUEST",List.of()));
    }
}
