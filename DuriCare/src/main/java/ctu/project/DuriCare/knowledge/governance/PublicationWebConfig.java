package ctu.project.DuriCare.knowledge.governance;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.*;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.method.HandlerMethod;
import jakarta.servlet.http.*;

/**
 * Security filter authorizes first; disabled module rejects before body/path/query binding.
 */
@Configuration
@lombok.RequiredArgsConstructor
public class PublicationWebConfig implements WebMvcConfigurer {
    private final PublicationConfig config;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                if (handler instanceof HandlerMethod method && PublicationController.class.isAssignableFrom(method.getBeanType()))
                    config.requireApi();
                return true;
            }
        }).addPathPatterns("/api/admin/knowledge/**");
    }
}
