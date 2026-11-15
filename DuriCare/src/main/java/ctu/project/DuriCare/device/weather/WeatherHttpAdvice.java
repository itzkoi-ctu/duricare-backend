package ctu.project.DuriCare.device.weather;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestControllerAdvice(assignableTypes={WeatherController.class,WeatherAdminController.class})
public class WeatherHttpAdvice {
    @ExceptionHandler(WeatherFailure.class) ResponseEntity<Map<String,Object>> failure(WeatherFailure f){return ResponseEntity.status(f.status()).body(Map.of("error","weather_error","code",f.code(),"message",f.code(),"fieldErrors",List.of()));}
    @ExceptionHandler({org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,org.springframework.web.bind.MissingServletRequestParameterException.class,org.springframework.web.bind.MissingRequestHeaderException.class}) ResponseEntity<Map<String,Object>> invalid(Exception invalid){return failure(WeatherFailure.invalid("invalid_range"));}
    @ExceptionHandler(org.springframework.dao.DataAccessException.class) ResponseEntity<Map<String,Object>> unavailable(Exception unavailable){return failure(WeatherFailure.unavailable());}
    @ExceptionHandler(org.springframework.security.core.AuthenticationException.class) ResponseEntity<Map<String,String>> unauthenticated(Exception denied){return ResponseEntity.status(401).body(Map.of("error","unauthorized"));}
}
