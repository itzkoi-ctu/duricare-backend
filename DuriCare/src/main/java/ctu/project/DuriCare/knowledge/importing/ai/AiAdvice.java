package ctu.project.DuriCare.knowledge.importing.ai;

import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import org.springframework.core.annotation.Order;
import java.util.*;

@RestControllerAdvice(assignableTypes=AiController.class)
@Order(org.springframework.core.Ordered.HIGHEST_PRECEDENCE)
public final class AiAdvice {
    @ExceptionHandler(Exception.class) ResponseEntity<Object> error(Exception e){
        if(e instanceof ctu.project.DuriCare.auth.ForbiddenException||e instanceof org.springframework.security.access.AccessDeniedException)return ResponseEntity.status(403).header("Cache-Control","no-store").body(Map.of("error","forbidden"));
        int status=e instanceof AiFailure f?f.status():500;String code=e instanceof AiFailure f?f.code():"internal_error";
        var response=ResponseEntity.status(status).header("Cache-Control","no-store");if(status==429)response.header("Retry-After","5");
        return response.body(AiSuggestionService.obj("error","knowledge_import_ai_error","code",code,"message","Không thể thực hiện gợi ý AI. Vui lòng kiểm tra trạng thái yêu cầu.","fieldErrors",List.of()));
    }
}
