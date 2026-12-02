package com.example.fashion.config;

import com.example.fashion.auth.AuthInterceptor;
import com.example.fashion.common.IdempotencyInterceptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Web 层配置：拦截器挂载、静态图片映射、CORS 白名单（显式来源，禁止通配符 + 凭证）。
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private static final Logger log = LoggerFactory.getLogger(WebConfig.class);

    private final AuthInterceptor authInterceptor;
    private final IdempotencyInterceptor idempotencyInterceptor;
    private final AppProperties props;

    public WebConfig(AuthInterceptor authInterceptor, IdempotencyInterceptor idempotencyInterceptor,
                     AppProperties props) {
        this.authInterceptor = authInterceptor;
        this.idempotencyInterceptor = idempotencyInterceptor;
        this.props = props;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor)
                .addPathPatterns("/api/**")
                .excludePathPatterns("/api/health", "/api/ready");
        // 幂等拦截器必须排在认证拦截器之后：需要 UserContext 才能算作用域
        registry.addInterceptor(idempotencyInterceptor)
                .addPathPatterns("/api/**")
                .excludePathPatterns("/api/health", "/api/ready");
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        Path dir = Paths.get(props.getUploadDir()).toAbsolutePath().normalize();
        String location = "file:" + dir.toString().replace("\\", "/") + "/";
        log.info("upload_dir_mapped uri=/upload/** location={}", location);
        registry.addResourceHandler("/upload/**")
                .addResourceLocations(location)
                .setCachePeriod(3600);
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        String[] origins = props.getCors().getAllowedOrigins().toArray(new String[0]);
        if (origins.length == 0) {
            return;
        }
        registry.addMapping("/api/**")
                .allowedOrigins(origins)
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                // 从通配符收敛为实际需要的头，杜绝跨站自定义头注入
                .allowedHeaders("Content-Type", "Authorization", "X-Request-Id", "Idempotency-Key", "Accept", "Origin")
                .exposedHeaders("X-Request-Id", "Retry-After")
                .allowCredentials(true)
                .maxAge(3600);
    }
}
