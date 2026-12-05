package ctu.project.duricare.platform.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import org.springframework.context.annotation.Configuration;

@Configuration
@OpenAPIDefinition(info = @Info(title = "DuriCare API", version = "v1", description = "API for durian farm, sensor, alert, and care-log management"))
public class OpenApiConfig {
}
