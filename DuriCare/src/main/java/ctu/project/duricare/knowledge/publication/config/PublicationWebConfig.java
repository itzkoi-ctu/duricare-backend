package ctu.project.duricare.knowledge.publication.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import ctu.project.duricare.knowledge.publication.controller.PublicationController;

/**
 * Security filter authorizes first; disabled module rejects before body/path/query binding.
 */
@Configuration
@RequiredArgsConstructor
public class PublicationWebConfig implements WebMvcConfigurer {
    private final PublicationConfig config;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                if (handler instanceof HandlerMethod method
                        && PublicationController.class.isAssignableFrom(method.getBeanType())) {
                    config.requireApi();
                }
                return true;
            }
        }).addPathPatterns("/api/admin/knowledge/**");
    }
}
